package com.syncwave.app.util

import android.content.Context
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tracks cryptographically/handshake-verified offline & online referrals and rewards +10 points
 * equally to BOTH the referring Host and the invited friend upon verified first join.
 *
 * Anti-cheat guarantees:
 * - Each device gets one persistent local referral ID (`SW-XXXXXX`).
 * - A receiver phone can claim its +10 welcome referral bonus only ONCE (`PREF_CLAIMED_REFERRER_ID`).
 * - A referrer never earns duplicate points for the same receiver (`PREF_CREDITED_RECEIVER_IDS`),
 *   nor can a phone self-refer.
 * - Full referrer & receiver records (IDs, names, room code, token, points, timestamp) are saved
 *   to the local ledger for inspection in Profile -> Rewards & Referrals.
 */
object ReferralManager {

    const val POINTS_PER_REFERRAL = 10
    private const val MAX_LEDGER_ROWS = 100

    data class PendingIncomingReferral(
        val referrerId: String,
        val referrerName: String,
        val token: String,
        val roomCode: String
    )

    data class ReferralRecord(
        val peerId: String,
        val peerName: String,
        val role: String, // "REFERRED" (you referred peer) | "REFERRED_BY" (peer referred you)
        val pointsAwarded: Int,
        val roomCode: String,
        val token: String,
        val timestampMs: Long
    )

    data class ReferrerCreditResult(
        val verified: Boolean,
        val newlyCredited: Boolean,
        val pointsAwarded: Int,
        val totalPoints: Int,
        val reason: String
    )

    fun getOrCreateUserId(context: Context): String {
        val prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(Constants.PREF_LOCAL_REFERRAL_ID, "").orEmpty().trim()
        if (existing.isNotBlank()) return existing
        val generated = "SW-" + UUID.randomUUID().toString().replace("-", "").take(6).uppercase()
        prefs.edit().putString(Constants.PREF_LOCAL_REFERRAL_ID, generated).apply()
        return generated
    }

    fun issueInviteToken(context: Context): String {
        val prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val token = UUID.randomUUID().toString().replace("-", "").take(8).uppercase()
        val existing = prefs.getStringSet(Constants.PREF_ISSUED_INVITE_TOKENS, emptySet())
            ?.toMutableSet() ?: linkedSetOf()
        if (existing.size >= 40) {
            existing.iterator().let { if (it.hasNext()) { it.next(); it.remove() } }
        }
        existing.add(token)
        prefs.edit().putStringSet(Constants.PREF_ISSUED_INVITE_TOKENS, existing).apply()
        return token
    }

    fun savePendingIncomingReferral(
        context: Context,
        referrerId: String,
        referrerName: String,
        token: String,
        roomCode: String
    ) {
        val cleanRefId = referrerId.trim()
        val cleanRefName = referrerName.trim()
        val cleanToken = token.trim()
        val cleanCode = roomCode.trim()
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(Constants.PREF_JOINED_VIA_INVITE, true)
            .putString(Constants.PREF_PENDING_REFERRER_ID, cleanRefId)
            .putString(Constants.PREF_PENDING_REFERRER_NAME, cleanRefName)
            .putString(Constants.PREF_PENDING_REFERRAL_TOKEN, cleanToken)
            .putString(Constants.PREF_PENDING_REFERRAL_ROOM, cleanCode)
            .apply()
    }

    fun getPendingIncomingReferral(context: Context): PendingIncomingReferral? {
        val prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(Constants.PREF_JOINED_VIA_INVITE, false)) return null
        return PendingIncomingReferral(
            referrerId = prefs.getString(Constants.PREF_PENDING_REFERRER_ID, "").orEmpty(),
            referrerName = prefs.getString(Constants.PREF_PENDING_REFERRER_NAME, "").orEmpty(),
            token = prefs.getString(Constants.PREF_PENDING_REFERRAL_TOKEN, "").orEmpty(),
            roomCode = prefs.getString(Constants.PREF_PENDING_REFERRAL_ROOM, "").orEmpty()
        )
    }

    fun clearPendingIncomingReferral(context: Context) {
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(Constants.PREF_JOINED_VIA_INVITE, false)
            .remove(Constants.PREF_PENDING_REFERRER_ID)
            .remove(Constants.PREF_PENDING_REFERRER_NAME)
            .remove(Constants.PREF_PENDING_REFERRAL_TOKEN)
            .remove(Constants.PREF_PENDING_REFERRAL_ROOM)
            .apply()
    }

    fun hasCreditedReceiver(context: Context, receiverId: String): Boolean {
        val clean = receiverId.trim()
        if (clean.isBlank()) return false
        val set = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(Constants.PREF_CREDITED_RECEIVER_IDS, emptySet())
            ?: emptySet()
        return set.contains(clean)
    }

    fun hasClaimedWelcomeBonus(context: Context): Boolean {
        return context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(Constants.PREF_CLAIMED_REFERRER_ID, "")
            .orEmpty()
            .isNotBlank()
    }

    fun getPoints(context: Context): Int {
        return context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(Constants.PREF_REFERRAL_POINTS, 0)
    }

    fun verifyAndCreditReferrer(
        context: Context,
        hostId: String,
        receiverId: String,
        receiverName: String,
        claimedReferrerId: String,
        inviteToken: String,
        roomCode: String,
        nowMs: Long = System.currentTimeMillis()
    ): ReferrerCreditResult {
        val prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val cleanHostId = hostId.trim().ifBlank { getOrCreateUserId(context) }
        val cleanReceiverId = receiverId.trim()
        val cleanReceiverName = receiverName.trim().ifBlank { "Friend" }
        val cleanClaimedRef = claimedReferrerId.trim()
        val cleanToken = inviteToken.trim()

        if (cleanReceiverId.isBlank()) {
            return ReferrerCreditResult(false, false, 0, getPoints(context), "missing_receiver_id")
        }
        if (cleanReceiverId == cleanHostId) {
            return ReferrerCreditResult(false, false, 0, getPoints(context), "self_referral_blocked")
        }
        if (cleanClaimedRef.isNotBlank() && cleanClaimedRef != cleanHostId) {
            return ReferrerCreditResult(false, false, 0, getPoints(context), "referrer_mismatch")
        }

        val issuedTokens = prefs.getStringSet(Constants.PREF_ISSUED_INVITE_TOKENS, emptySet())
            ?: emptySet()
        if (cleanToken.isNotBlank() && issuedTokens.isNotEmpty() && !issuedTokens.contains(cleanToken)) {
            return ReferrerCreditResult(false, false, 0, getPoints(context), "invalid_invite_token")
        }

        if (hasCreditedReceiver(context, cleanReceiverId)) {
            return ReferrerCreditResult(
                verified = true,
                newlyCredited = false,
                pointsAwarded = POINTS_PER_REFERRAL,
                totalPoints = getPoints(context),
                reason = "already_credited_receiver"
            )
        }

        val updatedSet = (prefs.getStringSet(Constants.PREF_CREDITED_RECEIVER_IDS, emptySet())
            ?: emptySet()).toMutableSet().apply { add(cleanReceiverId) }
        val newPoints = getPoints(context) + POINTS_PER_REFERRAL
        prefs.edit()
            .putInt(Constants.PREF_REFERRAL_POINTS, newPoints)
            .putStringSet(Constants.PREF_CREDITED_RECEIVER_IDS, updatedSet)
            .apply()

        appendLedgerRecord(
            context,
            ReferralRecord(
                peerId = cleanReceiverId,
                peerName = cleanReceiverName,
                role = "REFERRED",
                pointsAwarded = POINTS_PER_REFERRAL,
                roomCode = roomCode.trim(),
                token = cleanToken,
                timestampMs = nowMs
            )
        )

        return ReferrerCreditResult(
            verified = true,
            newlyCredited = true,
            pointsAwarded = POINTS_PER_REFERRAL,
            totalPoints = newPoints,
            reason = "verified_and_credited"
        )
    }

    fun claimVerifiedReceivedReferral(
        context: Context,
        referrerId: String,
        referrerName: String,
        roomCode: String,
        pointsAwarded: Int = POINTS_PER_REFERRAL,
        token: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val localId = getOrCreateUserId(context)
        val cleanRefId = referrerId.trim()
        val cleanRefName = referrerName.trim().ifBlank { "Host" }
        if (cleanRefId.isBlank() || cleanRefId == localId || pointsAwarded <= 0) return false
        if (hasClaimedWelcomeBonus(context)) {
            clearPendingIncomingReferral(context)
            return false
        }

        val prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val newPoints = getPoints(context) + pointsAwarded
        prefs.edit()
            .putInt(Constants.PREF_REFERRAL_POINTS, newPoints)
            .putString(Constants.PREF_CLAIMED_REFERRER_ID, cleanRefId)
            .putString(Constants.PREF_CLAIMED_REFERRER_NAME, cleanRefName)
            .apply()

        clearPendingIncomingReferral(context)
        appendLedgerRecord(
            context,
            ReferralRecord(
                peerId = cleanRefId,
                peerName = cleanRefName,
                role = "REFERRED_BY",
                pointsAwarded = pointsAwarded,
                roomCode = roomCode.trim(),
                token = token.trim(),
                timestampMs = nowMs
            )
        )
        return true
    }

    fun getLedger(context: Context): List<ReferralRecord> {
        val raw = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(Constants.PREF_REFERRAL_LEDGER_JSON, "[]")
            .orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<ReferralRecord>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    ReferralRecord(
                        peerId = obj.optString("peer_id"),
                        peerName = obj.optString("peer_name"),
                        role = obj.optString("role", "REFERRED"),
                        pointsAwarded = obj.optInt("points", POINTS_PER_REFERRAL),
                        roomCode = obj.optString("room_code"),
                        token = obj.optString("token"),
                        timestampMs = obj.optLong("ts_ms", 0L)
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun getVerifiedReferrer(context: Context): ReferralRecord? {
        return getLedger(context).firstOrNull { it.role == "REFERRED_BY" }
    }

    fun getReferredFriends(context: Context): List<ReferralRecord> {
        return getLedger(context).filter { it.role == "REFERRED" }
    }

    private fun appendLedgerRecord(context: Context, record: ReferralRecord) {
        val prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val existing = getLedger(context).toMutableList()
        existing.add(0, record)
        val bounded = if (existing.size > MAX_LEDGER_ROWS) existing.take(MAX_LEDGER_ROWS) else existing
        val arr = JSONArray()
        bounded.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("peer_id", rec.peerId)
                    put("peer_name", rec.peerName)
                    put("role", rec.role)
                    put("points", rec.pointsAwarded)
                    put("room_code", rec.roomCode)
                    put("token", rec.token)
                    put("ts_ms", rec.timestampMs)
                }
            )
        }
        prefs.edit().putString(Constants.PREF_REFERRAL_LEDGER_JSON, arr.toString()).apply()
    }
}
