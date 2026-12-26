package com.syncwave.app.mesh

import android.os.Handler
import android.os.Looper
import com.syncwave.app.util.Constants

interface AnchorFailoverStrategy {
    fun onAnchorDisconnected()
}

// PARKED-01: Default v2.3.0 stops session cleanly on Anchor exit; auto-election parked for v2.4+
class StopSessionOnAnchorExit(private val onStopAll: () -> Unit) : AnchorFailoverStrategy {
    override fun onAnchorDisconnected() {
        onStopAll()
    }
}

data class PendingDjRequest(
    val requesterId: String,
    val deviceName: String,
    val mode: String,
    val createdAtMs: Long
)

class DjTokenManager(
    private val injectedHandler: Handler? = null
) {
    private val mainHandler: Handler? by lazy {
        injectedHandler ?: runCatching { Handler(Looper.getMainLooper()) }.getOrNull()
    }
    companion object {
        const val ANCHOR_ID = "ANCHOR"
    }

    var requireHostApproval: Boolean = true
    var activeDjId: String = ANCHOR_ID
        private set
    var activeStreamId: Int = 1
        private set

    private var pendingRequest: PendingDjRequest? = null
    private var timeoutRunnable: Runnable? = null

    interface Listener {
        fun onPendingApprovalPrompt(request: PendingDjRequest)
        fun onPendingApprovalCleared() {}
        fun onDjDecision(requesterId: String, approved: Boolean, reason: String)
        fun onActiveDjChanged(newDjId: String, newStreamId: Int)
    }

    fun handleDjRequest(
        requesterId: String,
        deviceName: String,
        mode: String,
        listener: Listener
    ) {
        if (!requireHostApproval) {
            grantDjToken(requesterId, listener)
            return
        }
        cancelPendingTimeout()
        val req = PendingDjRequest(requesterId, deviceName, mode, System.currentTimeMillis())
        pendingRequest = req
        listener.onPendingApprovalPrompt(req)

        val timeout = Runnable {
            if (pendingRequest?.requesterId == requesterId) {
                pendingRequest = null
                listener.onPendingApprovalCleared()
                listener.onDjDecision(requesterId, approved = false, reason = "TIMEOUT")
            }
        }
        timeoutRunnable = timeout
        mainHandler?.postDelayed(timeout, Constants.DJ_REQUEST_TIMEOUT_MS)
    }

    fun decidePendingRequest(approved: Boolean, listener: Listener) {
        val req = pendingRequest ?: return
        pendingRequest = null
        cancelPendingTimeout()
        listener.onPendingApprovalCleared()
        if (approved) {
            grantDjToken(req.requesterId, listener)
        } else {
            listener.onDjDecision(req.requesterId, approved = false, reason = "DECLINED")
        }
    }

    fun reclaimDjByAnchor(listener: Listener) {
        pendingRequest = null
        cancelPendingTimeout()
        listener.onPendingApprovalCleared()
        activeDjId = ANCHOR_ID
        activeStreamId += 1
        listener.onActiveDjChanged(ANCHOR_ID, activeStreamId)
    }

    fun allocateNextStreamId(minExclusive: Int = activeStreamId): Int {
        activeStreamId = maxOf(activeStreamId, minExclusive) + 1
        return activeStreamId
    }

    fun syncObservedStream(streamId: Int, djId: String? = null) {
        if (streamId > activeStreamId) {
            activeStreamId = streamId
        }
        if (!djId.isNullOrBlank()) {
            activeDjId = djId
        }
    }

    fun onPeerDisconnected(endpointId: String, listener: Listener) {
        if (pendingRequest?.requesterId == endpointId) {
            pendingRequest = null
            cancelPendingTimeout()
            listener.onPendingApprovalCleared()
        }
        if (activeDjId == endpointId) {
            reclaimDjByAnchor(listener)
        }
    }

    private fun grantDjToken(requesterId: String, listener: Listener) {
        activeDjId = requesterId
        activeStreamId += 1
        listener.onDjDecision(requesterId, approved = true, reason = "APPROVED")
        listener.onActiveDjChanged(requesterId, activeStreamId)
    }

    private fun cancelPendingTimeout() {
        timeoutRunnable?.let { mainHandler?.removeCallbacks(it) }
        timeoutRunnable = null
    }
}
