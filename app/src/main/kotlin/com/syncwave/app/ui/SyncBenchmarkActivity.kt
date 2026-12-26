package com.syncwave.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.syncwave.app.R
import com.syncwave.app.SyncWaveApplication
import com.syncwave.app.audio.NativeAudioBridge
import com.syncwave.app.databinding.ActivitySyncBenchmarkBinding
import com.syncwave.app.service.SyncWaveCoreService
import com.syncwave.app.sync.BenchmarkSample
import com.syncwave.app.sync.SyncBenchmarkRecorder
import com.syncwave.app.util.Constants
import java.io.File
import java.util.Locale

class SyncBenchmarkActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySyncBenchmarkBinding
    private lateinit var app: SyncWaveApplication
    private val uiHandler = Handler(Looper.getMainLooper())
    private var coreService: SyncWaveCoreService? = null
    private var serviceBound = false
    private var recorder = SyncBenchmarkRecorder(60)
    private var lastBurstProbeElapsedMs = 0L
    private var lastMarkdownReport = ""

    private val serviceConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            coreService = (service as? SyncWaveCoreService.LocalBinder)?.getService()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            coreService = null
        }
    }

    private val telemetryTicker = object : Runnable {
        override fun run() {
            val nowMs = SystemClock.elapsedRealtime()
            val sample = captureCurrentSample(nowMs)
            renderLiveMetrics(sample)

            if (recorder.isRecording) {
                if (nowMs - lastBurstProbeElapsedMs >= 2_000L) {
                    lastBurstProbeElapsedMs = nowMs
                    app.meshManager.requestClockSyncBurstNow()
                }
                val finished = recorder.recordSample(nowMs, sample)
                binding.progressBench.progress = recorder.progressPercent(nowMs)
                renderRecorderSummary(running = !finished)
                if (finished) {
                    updateRunButtons(running = false)
                    Toast.makeText(this@SyncBenchmarkActivity, "Benchmark run completed", Toast.LENGTH_SHORT).show()
                }
            }
            uiHandler.postDelayed(this, 250L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivitySyncBenchmarkBinding.inflate(layoutInflater)
        setContentView(binding.root)

        app = application as SyncWaveApplication
        serviceBound = runCatching {
            bindService(
                Intent(this, SyncWaveCoreService::class.java),
                serviceConn,
                Context.BIND_AUTO_CREATE
            )
        }.getOrDefault(false)

        binding.etBenchDevicePair.setText("${Build.MODEL} <-> Peer")
        binding.btnBenchBack.setOnClickListener { finish() }

        binding.btnBenchStart15.setOnClickListener { startBenchmarkRun(15) }
        binding.btnBenchStart60.setOnClickListener { startBenchmarkRun(60) }
        binding.btnBenchStop.setOnClickListener {
            recorder.stop()
            updateRunButtons(running = false)
            renderRecorderSummary(running = false)
        }

        binding.btnCopyMarkdown.setOnClickListener {
            if (lastMarkdownReport.isBlank()) {
                renderRecorderSummary(running = recorder.isRecording)
            }
            val textToCopy = lastMarkdownReport.ifBlank { binding.tvBenchReportOutput.text.toString() }
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SyncWave Benchmark", textToCopy))
            Toast.makeText(this, R.string.bench_copied_toast, Toast.LENGTH_SHORT).show()
        }

        binding.btnExportCsv.setOnClickListener { exportBenchmarkCsv() }
    }

    private fun startBenchmarkRun(seconds: Int) {
        recorder = SyncBenchmarkRecorder(seconds)
        val nowMs = SystemClock.elapsedRealtime()
        recorder.start(nowMs)
        lastBurstProbeElapsedMs = nowMs
        app.meshManager.requestClockSyncBurstNow()
        binding.progressBench.progress = 0
        updateRunButtons(running = true)
        renderRecorderSummary(running = true)
    }

    private fun updateRunButtons(running: Boolean) {
        binding.btnBenchStart15.isEnabled = !running
        binding.btnBenchStart60.isEnabled = !running
        binding.btnBenchStop.visibility = if (running) View.VISIBLE else View.GONE
    }

    private fun captureCurrentSample(nowMs: Long): BenchmarkSample {
        val mesh = app.meshManager
        val native = NativeAudioBridge.getSyncTelemetry()
        val peerRtt = mesh.getPeerSnapshot().map { it.syncRttMs }.filter { it > 0L }.maxOrNull()
            ?: mesh.clockSync.lastRttMs
        val localPlayer = coreService?.localPlayer
        val pssMb = Debug.getPss().toDouble() / 1024.0

        return BenchmarkSample(
            elapsedSec = recorder.elapsedSec(nowMs),
            rttMs = peerRtt,
            thetaMs = mesh.clockSync.thetaMs,
            liveErrMs = native.errMs,
            ringFillMs = native.ringFillMs,
            rxPackets = native.rxPackets,
            lostPackets = native.lostSeqPackets,
            authRejectPackets = native.authRejectPackets,
            plcFrames = native.plcFrames,
            resampleDrops = native.resampleDrops,
            resampleInserts = native.resampleInserts,
            hardSnaps = native.hardSnaps,
            localDriftMs = localPlayer?.lastLocalDriftMs ?: 0L,
            localScheduleErrMs = localPlayer?.lastScheduleErrorMs ?: 0L,
            pssMb = pssMb,
            effectiveJitterMs = mesh.activeJitterMs
        )
    }

    private fun renderLiveMetrics(s: BenchmarkSample) {
        val mesh = app.meshManager
        val code = mesh.currentTeamCode
        val peers = mesh.getPeerSnapshot()
        val role = when {
            code.isBlank() -> "Idle • No Active Room"
            mesh.isHost -> "Host • Room $code (${peers.size + 1} phones)"
            else -> "Listener • Room $code (${peers.size + 1} phones)"
        }
        val mode = when {
            mesh.activeTrackMeta != null -> "Phone Song (${mesh.activeTrackMeta?.title.orEmpty()})"
            mesh.activeLiveSourceLabel != null -> "App Sound (${mesh.activeLiveSourceLabel.orEmpty()})"
            else -> "Waiting"
        }
        binding.tvBenchSessionSummary.text = "$role • $mode"

        val native = NativeAudioBridge.getSyncTelemetry()
        val jitter = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
            .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
        val effectiveJitter = mesh.activeJitterMs
        val bufferText = if (effectiveJitter != jitter) {
            "${effectiveJitter} ms (Auto)"
        } else {
            "$jitter ms"
        }
        val rttText = if (s.rttMs > 0L) "${s.rttMs} ms" else "-- ms"
        val signalText = mesh.latestStabilitySnapshot.formatSummaryLabel()
        val codecLabel = if (native.codecMode == 3 || mesh.activeCodecOption == com.syncwave.app.model.AudioCodecOption.OPUS) {
            "Opus ${native.bitrateBps / 1000} kbps"
        } else {
            "IMA ADPCM"
        }
        val estLatencyMs = (s.rttMs / 2L) + effectiveJitter
        val grade = com.syncwave.app.sync.AcousticGrade.fromAbsSkewMs(kotlin.math.abs(s.liveErrMs))
        val silentTag = if (mesh.silentDiscoEnabled) " • Silent Disco" else ""
        binding.tvBenchClockSummary.text =
            "Sync Delay: $rttText • Smoothness Buffer: $bufferText • $signalText\nCodec: $codecLabel • Role: ${mesh.localZoneRole.label} • Est. Latency: ~${estLatencyMs} ms • Grade ${grade.letter}$silentTag"

        binding.tvLiveErrValue.text = "${s.liveErrMs} ms"
        binding.tvRingFillValue.text = "Buffer: ${s.ringFillMs} ms"

        val localAction = coreService?.localPlayer?.lastDriftAction ?: "Idle"
        binding.tvLocalDriftValue.text = "${s.localDriftMs} ms ($localAction)"
        binding.tvMemAndStartDelta.text = String.format(
            Locale.US,
            "Start Offset: %d ms • Clarity: %.1f dB SNR • Mem: %.1f MB",
            s.localScheduleErrMs,
            native.snrDb,
            s.pssMb
        )

        val extraHealth = buildString {
            if (mesh.captureBlockedCount > 0) append(" • Protected blocks: ${mesh.captureBlockedCount}")
            if (mesh.rejoinSuccessCount > 0) append(" • Auto-rejoins: ${mesh.rejoinSuccessCount}")
        }
        binding.tvResamplerDetails.text =
            "Micro-adjustments: ${s.resampleDrops + s.resampleInserts} • Resyncs: ${s.hardSnaps} • Gaps filled: ${s.plcFrames}$extraHealth"
        binding.tvUdpPacketDetails.text =
            "Audio frames received: ${s.rxPackets} • Missed: ${s.lostPackets} • Blocked: ${s.authRejectPackets}"
    }

    private fun renderRecorderSummary(running: Boolean) {
        val summary = recorder.summarize()
        val mesh = app.meshManager
        val transport = when (binding.chipGroupBenchTransport.checkedChipId) {
            R.id.chipBenchHotspot -> "Mobile Hotspot"
            R.id.chipBenchInstant -> "Instant Hotspot"
            else -> "Wi-Fi 5GHz"
        }
        val mode = when {
            mesh.activeTrackMeta != null -> "Local File"
            mesh.activeLiveSourceLabel != null -> "Live AEAD"
            else -> "Idle"
        }
        val jitter = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
            .getInt(Constants.PREF_JITTER_MS, Constants.DEFAULT_JITTER_MS)
        val pair = binding.etBenchDevicePair.text?.toString().orEmpty()
        val report = summary.toMarkdownReport(
            devicePair = pair,
            transportLabel = transport,
            audioModeLabel = mode,
            peerCount = mesh.getPeerSnapshot().size,
            jitterMs = jitter
        )
        lastMarkdownReport = report
        val prefix = if (running) {
            "RUNNING (${String.format(Locale.US, "%.1f", summary.durationSec)}s / ${recorder.targetDurationSec}s)\n"
        } else {
            ""
        }
        binding.tvBenchReportOutput.text = prefix + report
    }

    private fun exportBenchmarkCsv() {
        val samples = recorder.snapshotSamples().ifEmpty {
            listOf(captureCurrentSample(SystemClock.elapsedRealtime()))
        }
        val csv = SyncBenchmarkRecorder.buildCsv(samples)
        val dir = File(cacheDir, "benchmarks").apply { mkdirs() }
        val file = File(dir, "syncwave_bench_${System.currentTimeMillis()}.csv")
        file.writeText(csv)

        val shared = runCatching {
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_SUBJECT, "SyncWave Benchmark Telemetry")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, getString(R.string.bench_export_csv)))
            true
        }.getOrDefault(false)

        if (!shared) {
            Toast.makeText(this, "Saved CSV: ${file.name}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        uiHandler.post(telemetryTicker)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(telemetryTicker)
        super.onPause()
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(telemetryTicker)
        if (serviceBound) {
            runCatching { unbindService(serviceConn) }
            serviceBound = false
        }
        super.onDestroy()
    }
}
