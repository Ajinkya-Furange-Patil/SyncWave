package com.syncwave.app.ui.widget

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.ProgressBar
import android.widget.Toast
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.syncwave.app.R
import com.syncwave.app.mesh.ApkShareManager
import com.syncwave.app.mesh.HttpAudioSidecarServer
import com.syncwave.app.model.AudioCodecOption
import com.syncwave.app.model.DetailedOutputType
import com.syncwave.app.model.DeviceAudioProfile
import com.syncwave.app.model.SpatialZoneRole
import com.syncwave.app.sync.AcousticGrade
import com.syncwave.app.sync.CalibrationOutcome

/**
 * Own-developed TaalMesh smooth animated modal system replacing stock Android AlertDialogs.
 */
object WaveyDialogs {

    private var activeToast: Toast? = null

    fun showToast(context: Context, message: CharSequence, duration: Int = Toast.LENGTH_SHORT) {
        activeToast?.cancel()
        activeToast = Toast.makeText(context.applicationContext, message, duration).also { it.show() }
    }

    fun showToast(context: Context, messageRes: Int, duration: Int = Toast.LENGTH_SHORT) {
        showToast(context, context.getString(messageRes), duration)
    }

    data class JitterOption(val valueMs: Int, val title: String, val subtitle: String, val bgColorRes: Int)

    fun showAction(
        context: Context,
        title: String,
        message: String,
        positiveLabel: String,
        negativeLabel: String? = "Cancel",
        iconRes: Int = R.drawable.ic_wavey_mascot,
        onPositive: (() -> Unit)? = null
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_wavey_action, null)
        view.findViewById<ImageView>(R.id.ivDialogIcon).setImageResource(iconRes)
        view.findViewById<TextView>(R.id.tvDialogTitle).text = title
        view.findViewById<TextView>(R.id.tvDialogMessage).text = message

        val btnPos = view.findViewById<MaterialButton>(R.id.btnDialogPositive)
        val btnNeg = view.findViewById<MaterialButton>(R.id.btnDialogNegative)
        btnPos.text = positiveLabel
        if (negativeLabel.isNullOrBlank()) {
            btnNeg.visibility = View.GONE
        } else {
            btnNeg.text = negativeLabel
        }

        val dialog = buildCustomDialog(context, view, bottomAligned = false)
        btnPos.setOnClickListener {
            dialog.dismiss()
            onPositive?.invoke()
        }
        btnNeg.setOnClickListener { dialog.dismiss() }
        dialog.show()
        animateEntrance(view, fromBottom = false)
    }

    fun showDiagnostics(context: Context, report: String) {
        showAction(
            context = context,
            title = context.getString(R.string.diagnostics_title),
            message = report,
            positiveLabel = context.getString(R.string.copy_report),
            negativeLabel = context.getString(R.string.close_dialog)
        ) {
            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cb?.setPrimaryClip(ClipData.newPlainText("TaalMesh Diagnostics", report))
            Toast.makeText(context, R.string.diagnostics_copied, Toast.LENGTH_SHORT).show()
        }
    }

    fun showJitterSelector(
        context: Context,
        currentMs: Int,
        onSelected: (Int) -> Unit
    ) {
        val options = listOf(
            JitterOption(35, "Fast Response (~35 ms)", "Best when phones are close on strong Wi-Fi", R.color.sw_pastel_mint),
            JitterOption(50, "Balanced (~50 ms)", "Recommended for smooth everyday listening", R.color.sw_pastel_sky),
            JitterOption(80, "Extra Smooth (~80 ms)", "Best if sound cuts out on weak or busy Wi-Fi", R.color.sw_pastel_amber)
        )
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_wavey_choice, null)
        view.findViewById<TextView>(R.id.tvChoiceTitle).text = "Audio Smoothness"
        view.findViewById<TextView>(R.id.tvChoiceSub).text = "Takes effect the next time Live App Sound starts"

        val container = view.findViewById<LinearLayout>(R.id.choiceContainer)
        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        val dp = context.resources.displayMetrics.density

        options.forEach { opt ->
            val selected = opt.valueMs == currentMs
            val card = MaterialCardView(context).apply {
                radius = 18f * dp
                strokeWidth = (if (selected) 2.5f else 1f).times(dp).toInt()
                strokeColor = ContextCompat.getColor(
                    context,
                    if (selected) R.color.sw_coral_primary else R.color.sw_border_subtle
                )
                setCardBackgroundColor(ContextCompat.getColor(context, opt.bgColorRes))
                cardElevation = 0f
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8f * dp).toInt() }
                layoutParams = lp
            }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((14f * dp).toInt(), (12f * dp).toInt(), (14f * dp).toInt(), (12f * dp).toInt())
            }
            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(context).apply {
                text = opt.title
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_primary))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            textCol.addView(TextView(context).apply {
                text = opt.subtitle
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_secondary))
                textSize = 12f
            })

            val checkBadge = View(context).apply {
                val sz = (18f * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                setBackgroundResource(
                    if (selected) R.drawable.bg_avatar_ring_selected else R.drawable.bg_avatar_ring_unselected
                )
            }

            row.addView(textCol)
            row.addView(checkBadge)
            card.addView(row)
            card.setOnClickListener {
                dialog.dismiss()
                onSelected(opt.valueMs)
            }
            container.addView(card)
        }

        view.findViewById<MaterialButton>(R.id.btnChoiceClose).setOnClickListener { dialog.dismiss() }
        dialog.show()
        animateEntrance(view, fromBottom = true)
    }

    fun showDjSourceChooser(
        context: Context,
        canCaptureAppSound: Boolean,
        onPickAppSound: () -> Unit,
        onPickMusicFile: () -> Unit,
        onPickPassMic: (() -> Unit)? = null,
        onCancel: () -> Unit
    ) {
        val options = buildList {
            if (canCaptureAppSound) {
                add(
                    JitterOption(
                        1,
                        context.getString(R.string.dj_choice_app_sound),
                        context.getString(R.string.dj_choice_app_sound_sub),
                        R.color.sw_pastel_pink
                    )
                )
            }
            add(
                JitterOption(
                    2,
                    context.getString(R.string.dj_choice_music_file),
                    context.getString(R.string.dj_choice_music_file_sub),
                    R.color.sw_pastel_mint
                )
            )
            if (onPickPassMic != null) {
                add(
                    JitterOption(
                        3,
                        context.getString(R.string.dj_choice_pass_mic),
                        context.getString(R.string.dj_choice_pass_mic_sub),
                        R.color.sw_pastel_amber
                    )
                )
            }
        }
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_wavey_choice, null)
        view.findViewById<TextView>(R.id.tvChoiceTitle).text = context.getString(R.string.dj_choice_title)
        view.findViewById<TextView>(R.id.tvChoiceSub).text = context.getString(R.string.dj_choice_sub)

        val container = view.findViewById<LinearLayout>(R.id.choiceContainer)
        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        dialog.setOnCancelListener { onCancel() }
        val dp = context.resources.displayMetrics.density

        options.forEach { opt ->
            val card = MaterialCardView(context).apply {
                radius = 18f * dp
                strokeWidth = (1.5f * dp).toInt()
                strokeColor = ContextCompat.getColor(context, R.color.sw_border_subtle)
                setCardBackgroundColor(ContextCompat.getColor(context, opt.bgColorRes))
                cardElevation = 0f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10f * dp).toInt() }
            }
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((16f * dp).toInt(), (14f * dp).toInt(), (16f * dp).toInt(), (14f * dp).toInt())
            }
            col.addView(TextView(context).apply {
                text = opt.title
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_primary))
                textSize = 15.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            col.addView(TextView(context).apply {
                text = opt.subtitle
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_secondary))
                textSize = 12.5f
            })
            card.addView(col)
            card.setOnClickListener {
                dialog.dismiss()
                when (opt.valueMs) {
                    1 -> onPickAppSound()
                    2 -> onPickMusicFile()
                    else -> onPickPassMic?.invoke()
                }
            }
            container.addView(card)
        }

        view.findViewById<MaterialButton>(R.id.btnChoiceClose).setOnClickListener {
            dialog.dismiss()
            onCancel()
        }
        dialog.show()
        animateEntrance(view, fromBottom = true)
    }

    fun showAudioQualitySelector(
        context: Context,
        currentCodec: AudioCodecOption,
        currentBitrateBps: Int,
        onSelected: (AudioCodecOption, Int) -> Unit
    ) {
        data class QualityPreset(
            val codec: AudioCodecOption,
            val bitrateBps: Int,
            val title: String,
            val subtitle: String,
            val bgColorRes: Int
        )
        val presets = listOf(
            QualityPreset(AudioCodecOption.ADPCM, 384_000, "Standard (Ultra-Low CPU)", "Universal compatibility & minimal battery drain (~48 KB/s)", R.color.sw_pastel_sky),
            QualityPreset(AudioCodecOption.OPUS, 64_000, "High Quality • Opus 64 kbps", "Compact VBR bandwidth with smart packet loss concealment", R.color.sw_pastel_mint),
            QualityPreset(AudioCodecOption.OPUS, 96_000, "High Quality • Opus 96 kbps", "Crisp clarity for voice and casual music", R.color.sw_pastel_lavender),
            QualityPreset(AudioCodecOption.OPUS, 128_000, "High Quality • Opus 128 kbps", "Recommended rich stereo fidelity over Wi-Fi / Hotspot", R.color.sw_pastel_amber),
            QualityPreset(AudioCodecOption.OPUS, 160_000, "High Quality • Opus 160 kbps", "Maximum studio detail on strong local Wi-Fi", R.color.sw_pastel_pink)
        )
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_wavey_choice, null)
        view.findViewById<TextView>(R.id.tvChoiceTitle).text = context.getString(R.string.audio_quality_title)
        view.findViewById<TextView>(R.id.tvChoiceSub).text = "Choose Standard low-CPU mode or Opus HD bitrate"

        val container = view.findViewById<LinearLayout>(R.id.choiceContainer)
        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        val dp = context.resources.displayMetrics.density

        presets.forEach { preset ->
            val selected = (preset.codec == currentCodec) &&
                (preset.codec == AudioCodecOption.ADPCM || preset.bitrateBps == currentBitrateBps)
            val card = MaterialCardView(context).apply {
                radius = 18f * dp
                strokeWidth = (if (selected) 2.5f else 1f).times(dp).toInt()
                strokeColor = ContextCompat.getColor(
                    context,
                    if (selected) R.color.sw_coral_primary else R.color.sw_border_subtle
                )
                setCardBackgroundColor(ContextCompat.getColor(context, preset.bgColorRes))
                cardElevation = 0f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8f * dp).toInt() }
            }
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((14f * dp).toInt(), (11f * dp).toInt(), (14f * dp).toInt(), (11f * dp).toInt())
            }
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(context).apply {
                text = preset.title
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_primary))
                textSize = 14.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            col.addView(TextView(context).apply {
                text = preset.subtitle
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_secondary))
                textSize = 11.5f
            })
            val checkBadge = View(context).apply {
                val sz = (18f * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                setBackgroundResource(
                    if (selected) R.drawable.bg_avatar_ring_selected else R.drawable.bg_avatar_ring_unselected
                )
            }
            row.addView(col)
            row.addView(checkBadge)
            card.addView(row)
            card.setOnClickListener {
                dialog.dismiss()
                onSelected(preset.codec, preset.bitrateBps)
            }
            container.addView(card)
        }
        view.findViewById<MaterialButton>(R.id.btnChoiceClose).setOnClickListener { dialog.dismiss() }
        dialog.show()
        animateEntrance(view, fromBottom = true)
    }

    fun showSpatialRoleSelector(
        context: Context,
        currentRole: SpatialZoneRole,
        targetName: String,
        onTestStereo: ((SpatialZoneRole) -> Unit)? = null,
        onRemovePeer: (() -> Unit)? = null,
        onSelected: (SpatialZoneRole) -> Unit
    ) {
        val roleColors = mapOf(
            SpatialZoneRole.BOOST to R.color.sw_pastel_mint,
            SpatialZoneRole.LEFT to R.color.sw_pastel_sky,
            SpatialZoneRole.RIGHT to R.color.sw_pastel_pink,
            SpatialZoneRole.MONO to R.color.sw_pastel_amber
        )
        val roleSubs = mapOf(
            SpatialZoneRole.BOOST to "Standard balanced left + right output",
            SpatialZoneRole.LEFT to "Plays only Left audio channel on this phone",
            SpatialZoneRole.RIGHT to "Plays only Right audio channel on this phone",
            SpatialZoneRole.MONO to "Blends Left + Right evenly for center speakers"
        )
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_wavey_choice, null)
        view.findViewById<TextView>(R.id.tvChoiceTitle).text = "$targetName • Speaker Role"
        view.findViewById<TextView>(R.id.tvChoiceSub).text = "Turn multiple phones into a true Left / Right stereo wall"

        val container = view.findViewById<LinearLayout>(R.id.choiceContainer)
        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        val dp = context.resources.displayMetrics.density
        var latestChoice = currentRole

        SpatialZoneRole.entries.forEach { role ->
            val selected = role == currentRole
            val card = MaterialCardView(context).apply {
                radius = 18f * dp
                strokeWidth = (if (selected) 2.5f else 1f).times(dp).toInt()
                strokeColor = ContextCompat.getColor(
                    context,
                    if (selected) R.color.sw_coral_primary else R.color.sw_border_subtle
                )
                setCardBackgroundColor(ContextCompat.getColor(context, roleColors[role] ?: R.color.sw_pastel_mint))
                cardElevation = 0f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8f * dp).toInt() }
            }
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((14f * dp).toInt(), (11f * dp).toInt(), (14f * dp).toInt(), (11f * dp).toInt())
            }
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(context).apply {
                text = role.label
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_primary))
                textSize = 14.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            col.addView(TextView(context).apply {
                text = roleSubs[role]
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_secondary))
                textSize = 11.5f
            })
            val checkBadge = View(context).apply {
                val sz = (18f * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                setBackgroundResource(
                    if (selected) R.drawable.bg_avatar_ring_selected else R.drawable.bg_avatar_ring_unselected
                )
            }
            row.addView(col)
            row.addView(checkBadge)
            card.addView(row)
            card.setOnClickListener {
                latestChoice = role
                dialog.dismiss()
                onSelected(role)
            }
            container.addView(card)
        }

        if (onTestStereo != null) {
            val testBtn = MaterialButton(context).apply {
                text = context.getString(R.string.test_stereo_btn)
                isAllCaps = false
                setBackgroundColor(ContextCompat.getColor(context, R.color.sw_coral_primary))
                setTextColor(ContextCompat.getColor(context, R.color.sw_surface_white))
                cornerRadius = (20f * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6f * dp).toInt() }
                setOnClickListener { onTestStereo(latestChoice) }
            }
            container.addView(testBtn)
        }

        if (onRemovePeer != null) {
            val kickBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = context.getString(R.string.remove_peer)
                isAllCaps = false
                setTextColor(ContextCompat.getColor(context, R.color.sw_coral_dark))
                strokeColor = android.content.res.ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.sw_coral_dark)
                )
                cornerRadius = (20f * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6f * dp).toInt() }
                setOnClickListener {
                    dialog.dismiss()
                    onRemovePeer()
                }
            }
            container.addView(kickBtn)
        }

        view.findViewById<MaterialButton>(R.id.btnChoiceClose).setOnClickListener { dialog.dismiss() }
        dialog.show()
        animateEntrance(view, fromBottom = true)
    }

    fun showAcousticCalibrationDialog(
        context: Context,
        outputType: DetailedOutputType,
        initialOffsetMs: Int,
        initialFineTuneMs: Int,
        savedProfiles: List<DeviceAudioProfile>,
        onTriggerChirp: (onOutcome: (CalibrationOutcome) -> Unit) -> Unit,
        onSaveProfile: (offsetMs: Int, fineTuneMs: Int, confidence: Float) -> Unit,
        onExportJson: () -> Unit,
        onImportJson: (String) -> Int,
        onShareProfile: ((DeviceAudioProfile) -> Unit)? = null
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_wavey_choice, null)
        view.findViewById<TextView>(R.id.tvChoiceTitle).text = context.getString(R.string.device_profiles_title)
        view.findViewById<TextView>(R.id.tvChoiceSub).text =
            "${android.os.Build.MODEL} • ${outputType.label}"

        val container = view.findViewById<LinearLayout>(R.id.choiceContainer)
        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        val dp = context.resources.displayMetrics.density

        var currentOffset = initialOffsetMs.coerceIn(-200, 200)
        var currentFine = initialFineTuneMs.coerceIn(-5, 5)
        var currentConfidence = savedProfiles.firstOrNull { it.outputType == outputType }?.confidence ?: 0f

        val scope = CalibrationScopeView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (86f * dp).toInt()
            ).apply { bottomMargin = (8f * dp).toInt() }
        }
        val statusLabel = TextView(context).apply {
            val grade = AcousticGrade.fromAbsSkewMs(currentOffset.toLong())
            text = "Offset: ${currentOffset}ms • Fine-Tune: ${if (currentFine >= 0) "+$currentFine" else "$currentFine"}ms • Grade ${grade.letter}"
            setTextColor(ContextCompat.getColor(context, R.color.sw_text_primary))
            textSize = 13.5f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, (6f * dp).toInt())
        }
        val fineHeader = TextView(context).apply {
            text = "Fine-Tune (±5 ms): ${if (currentFine >= 0) "+$currentFine" else "$currentFine"} ms"
            setTextColor(ContextCompat.getColor(context, R.color.sw_text_secondary))
            textSize = 12f
        }
        val fineSeek = android.widget.SeekBar(context).apply {
            max = 10
            progress = currentFine + 5
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                    currentFine = p - 5
                    fineHeader.text = "Fine-Tune (±5 ms): ${if (currentFine >= 0) "+$currentFine" else "$currentFine"} ms"
                    val grade = AcousticGrade.fromAbsSkewMs((currentOffset + currentFine).toLong())
                    statusLabel.text = "Total Delay Adjust: ${currentOffset + currentFine}ms • Grade ${grade.letter}"
                }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: android.widget.SeekBar?) = Unit
            })
        }

        val chirpBtn = MaterialButton(context).apply {
            text = context.getString(R.string.acoustic_calibrate_btn)
            isAllCaps = false
            setBackgroundColor(ContextCompat.getColor(context, R.color.sw_coral_primary))
            setTextColor(ContextCompat.getColor(context, R.color.sw_surface_white))
            cornerRadius = (20f * dp).toInt()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8f * dp).toInt() }
        }
        chirpBtn.setOnClickListener {
            chirpBtn.isEnabled = false
            chirpBtn.text = "Listening for calibration pulse…"
            onTriggerChirp { outcome ->
                chirpBtn.isEnabled = true
                chirpBtn.text = context.getString(R.string.acoustic_calibrate_btn)
                scope.setEnvelope(outcome.waveformEnvelope)
                if (outcome.success) {
                    currentOffset = outcome.measuredOffsetMs
                    currentConfidence = outcome.confidenceRatio
                    val grade = AcousticGrade.fromAbsSkewMs((currentOffset + currentFine).toLong())
                    statusLabel.text = "${outcome.message} • Grade ${grade.letter}"
                } else {
                    statusLabel.text = outcome.message
                }
            }
        }

        val saveBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Save Profile for ${outputType.label}"
            isAllCaps = false
            cornerRadius = (20f * dp).toInt()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6f * dp).toInt() }
            setOnClickListener {
                onSaveProfile(currentOffset, currentFine, currentConfidence)
                dialog.dismiss()
            }
        }

        val utilRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6f * dp).toInt() }
        }
        val exportBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Export JSON"
            isAllCaps = false
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (4f * dp).toInt()
            }
            setOnClickListener { onExportJson() }
        }
        val importBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Import Clipboard"
            isAllCaps = false
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val raw = cb?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                val imported = onImportJson(raw)
                showToast(
                    context,
                    if (imported > 0) "Imported $imported audio profile(s)" else "Copy TaalMesh profile JSON first"
                )
            }
        }
        utilRow.addView(exportBtn)
        utilRow.addView(importBtn)

        container.addView(scope)
        container.addView(statusLabel)
        container.addView(fineHeader)
        container.addView(fineSeek)
        container.addView(chirpBtn)
        container.addView(saveBtn)
        container.addView(utilRow)

        if (onShareProfile != null) {
            val activeProfile = DeviceAudioProfile(
                deviceModel = android.os.Build.MODEL,
                outputType = outputType,
                offsetMs = currentOffset,
                fineTuneMs = currentFine,
                confidence = currentConfidence
            )
            val shareBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "Share Profile with Room Friends"
                isAllCaps = false
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6f * dp).toInt() }
                setOnClickListener {
                    onShareProfile(activeProfile)
                    showToast(context, "Shared audio timing profile with room")
                }
            }
            container.addView(shareBtn)
        }

        if (savedProfiles.isNotEmpty()) {
            val listSummary = savedProfiles.joinToString("\n") { p ->
                "• ${p.deviceModel} (${p.outputType.label}): ${p.effectiveOffsetMs} ms"
            }
            container.addView(TextView(context).apply {
                text = "Saved Device Profiles:\n$listSummary"
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_secondary))
                textSize = 11.5f
                setPadding(0, (8f * dp).toInt(), 0, 0)
            })
        }

        view.findViewById<MaterialButton>(R.id.btnChoiceClose).setOnClickListener { dialog.dismiss() }
        dialog.show()
        animateEntrance(view, fromBottom = true)
    }

    class ProfileEditorSession(
        val dialog: Dialog,
        private val previewView: ImageView,
        private val refreshRings: (String) -> Unit
    ) {
        var selectedAvatarId: String = ProfileAvatarHelper.AVATAR_CORAL
            private set

        fun selectAvatar(avatarId: String, context: Context) {
            selectedAvatarId = avatarId
            ProfileAvatarHelper.bindAvatar(context, previewView, avatarId)
            refreshRings(avatarId)
        }
    }

    fun showProfileEditor(
        context: Context,
        currentName: String,
        currentAvatarId: String,
        onPickGalleryClicked: (ProfileEditorSession) -> Unit,
        onSave: (newName: String, newAvatarId: String) -> Unit
    ): ProfileEditorSession {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_profile_editor, null)
        val preview = view.findViewById<ImageView>(R.id.ivEditorAvatarPreview)
        val grid = view.findViewById<GridLayout>(R.id.gridAvatars)
        val nameBox = view.findViewById<LinearLayout>(R.id.customNameBox)
        val etName = view.findViewById<EditText>(R.id.etCustomProfileName)
        val btnClear = view.findViewById<TextView>(R.id.btnClearName)
        val tvCount = view.findViewById<TextView>(R.id.tvNameCharCount)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancelProfile)
        val btnSave = view.findViewById<MaterialButton>(R.id.btnSaveProfile)

        etName.setText(currentName)
        etName.setSelection(currentName.length)
        tvCount.text = "${currentName.length}/24"
        btnClear.visibility = if (currentName.isEmpty()) View.GONE else View.VISIBLE

        etName.setOnFocusChangeListener { _, hasFocus ->
            nameBox.isSelected = hasFocus
            nameBox.isActivated = hasFocus
            if (hasFocus) nameBox.setBackgroundResource(R.drawable.bg_custom_input_box)
        }
        etName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val len = s?.length ?: 0
                tvCount.text = "$len/24"
                btnClear.visibility = if (len == 0) View.GONE else View.VISIBLE
            }
        })
        btnClear.setOnClickListener {
            etName.setText("")
            etName.requestFocus()
        }

        val ringViews = mutableMapOf<String, FrameLayout>()
        val refreshRings: (String) -> Unit = { activeId ->
            ringViews.forEach { (id, ring) ->
                ring.setBackgroundResource(
                    if (id == activeId) R.drawable.bg_avatar_ring_selected else R.drawable.bg_avatar_ring_unselected
                )
                ring.animate().scaleX(if (id == activeId) 1.07f else 1f)
                    .scaleY(if (id == activeId) 1.07f else 1f)
                    .setDuration(140L).start()
            }
        }

        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        val session = ProfileEditorSession(dialog, preview, refreshRings)
        session.selectAvatar(currentAvatarId, context)

        val dp = context.resources.displayMetrics.density
        val addAvatarCell: (String, String, Int, () -> Unit) -> Unit = { id, label, resId, onClick ->
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins((4f * dp).toInt(), (4f * dp).toInt(), (4f * dp).toInt(), (6f * dp).toInt())
                }
                layoutParams = lp
            }

            val ring = FrameLayout(context).apply {
                val sz = (58f * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                val pad = (4f * dp).toInt()
                setPadding(pad, pad, pad, pad)
                setBackgroundResource(
                    if (id == session.selectedAvatarId) R.drawable.bg_avatar_ring_selected else R.drawable.bg_avatar_ring_unselected
                )
            }
            val img = ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                if (id == ProfileAvatarHelper.AVATAR_GALLERY) {
                    setPadding((10f * dp).toInt(), (10f * dp).toInt(), (10f * dp).toInt(), (10f * dp).toInt())
                }
                setImageResource(resId)
            }
            ProfileAvatarHelper.applyCircularClip(img)
            ring.addView(img)
            ringViews[id] = ring

            val tv = TextView(context).apply {
                text = label
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_secondary))
                textSize = 11f
                gravity = Gravity.CENTER
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (3f * dp).toInt() }
                layoutParams = lp
            }

            col.addView(ring)
            col.addView(tv)
            col.setOnClickListener { onClick() }
            grid.addView(col)
        }

        ProfileAvatarHelper.presets.forEach { preset ->
            addAvatarCell(preset.id, preset.label, preset.drawableRes) {
                session.selectAvatar(preset.id, context)
            }
        }
        addAvatarCell(
            ProfileAvatarHelper.AVATAR_GALLERY,
            context.getString(R.string.gallery_pick_label),
            R.drawable.ic_gallery_pick
        ) {
            onPickGalleryClicked(session)
        }
        refreshRings(currentAvatarId)

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            val cleaned = etName.text.toString().trim().ifBlank {
                context.getString(R.string.default_user_name)
            }
            dialog.dismiss()
            onSave(cleaned, session.selectedAvatarId)
        }

        dialog.show()
        animateEntrance(view, fromBottom = true)
        return session
    }

    class InviteDialogHandle(
        private val dialog: Dialog,
        private val pbDownload: ProgressBar,
        private val tvDownloadStatus: TextView,
        private val cardCounter: MaterialCardView,
        private val tvCounter: TextView
    ) {
        val isShowing: Boolean
            get() = dialog.isShowing

        fun updateProgress(prog: HttpAudioSidecarServer.ApkDownloadProgress) {
            if (!dialog.isShowing) return
            pbDownload.progress = prog.percent.coerceIn(0, 100)
            tvDownloadStatus.text = when {
                prog.activeDownloads > 0 ->
                    "Sending TaalMesh (${prog.abiLabel}) • ${prog.percent}%"
                prog.qrDownloadsCompleted > 0 ->
                    "QR APK downloaded (${prog.qrDownloadsCompleted}x)! Waiting for friend to tap Open TaalMesh…"
                prog.completedDownloads > 0 ->
                    "APK sent via link! Waiting for friend to tap Open TaalMesh…"
                else ->
                    dialog.context.getString(R.string.invite_waiting_scan)
            }
        }

        fun onFriendJoinedCelebration(peerName: String, sessionCount: Int, totalCount: Int) {
            if (!dialog.isShowing) return
            tvDownloadStatus.text = dialog.context.getString(R.string.invite_celebrate_fmt, peerName)
            val pts = com.syncwave.app.util.ReferralManager.getPoints(dialog.context)
            tvCounter.text = "Points: $pts pts • " +
                dialog.context.getString(R.string.invite_counter_fmt, sessionCount, totalCount)
            cardCounter.scaleX = 0.90f
            cardCounter.scaleY = 0.90f
            cardCounter.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(420L)
                .setInterpolator(OvershootInterpolator(2.2f))
                .start()
        }

        fun dismiss() {
            if (dialog.isShowing) dialog.dismiss()
        }
    }

    fun showInviteFriendDialog(
        context: Context,
        inviteUrl: String,
        qrBitmap: Bitmap?,
        apkCandidate: ApkShareManager.ApkCandidate?,
        initialProgress: HttpAudioSidecarServer.ApkDownloadProgress?,
        sessionInviteJoins: Int,
        totalInviteJoins: Int,
        onShareLink: () -> Unit,
        onClosed: () -> Unit
    ): InviteDialogHandle {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_invite_friend, null)
        val ivQr = view.findViewById<ImageView>(R.id.ivInviteQr)
        val tvUrl = view.findViewById<TextView>(R.id.tvInviteUrl)
        val tvApkInfo = view.findViewById<TextView>(R.id.tvInviteApkInfo)
        val pbDownload = view.findViewById<ProgressBar>(R.id.pbInviteDownload)
        val tvDownloadStatus = view.findViewById<TextView>(R.id.tvInviteDownloadStatus)
        val cardCounter = view.findViewById<MaterialCardView>(R.id.cardInviteCounter)
        val tvCounter = view.findViewById<TextView>(R.id.tvInviteJoinCount)
        val btnShare = view.findViewById<MaterialButton>(R.id.btnInviteShare)
        val btnClose = view.findViewById<MaterialButton>(R.id.btnInviteClose)

        if (qrBitmap != null) {
            ivQr.setImageBitmap(qrBitmap)
        }
        tvUrl.text = "$inviteUrl  (Tap to copy)"
        tvUrl.setOnClickListener {
            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cb?.setPrimaryClip(ClipData.newPlainText("TaalMesh Invite Link", inviteUrl))
            showToast(context, R.string.invite_url_copied)
        }
        tvApkInfo.text = if (apkCandidate != null) {
            "Ready: ${apkCandidate.abiLabel} • ${apkCandidate.sizeMbLabel} • SHA-256 ${apkCandidate.shortSha256}"
        } else {
            "Offline APK missing — use GitHub fallback link"
        }
        tvCounter.text = "Points: ${com.syncwave.app.util.ReferralManager.getPoints(context)} pts • " +
            context.getString(R.string.invite_counter_fmt, sessionInviteJoins, totalInviteJoins)

        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        dialog.setOnDismissListener { onClosed() }
        val handle = InviteDialogHandle(dialog, pbDownload, tvDownloadStatus, cardCounter, tvCounter)
        if (initialProgress != null) {
            handle.updateProgress(initialProgress)
        }
        btnShare.setOnClickListener { onShareLink() }
        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
        animateEntrance(view, fromBottom = true)
        return handle
    }

    fun showBatterySetupPrompt(
        context: Context,
        title: String,
        message: String,
        onOpenSettings: () -> Unit,
        onAlreadyEnabled: () -> Unit,
        onLater: (() -> Unit)? = null
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_wavey_choice, null)
        view.findViewById<TextView>(R.id.tvChoiceTitle).text = title
        view.findViewById<TextView>(R.id.tvChoiceSub).text = message

        val container = view.findViewById<LinearLayout>(R.id.choiceContainer)
        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        val dp = context.resources.displayMetrics.density

        fun addChoice(label: String, bgRes: Int, action: () -> Unit) {
            val card = MaterialCardView(context).apply {
                radius = 18f * dp
                cardElevation = 0f
                strokeWidth = (1.5f * dp).toInt()
                strokeColor = ContextCompat.getColor(context, R.color.sw_border_subtle)
                setCardBackgroundColor(ContextCompat.getColor(context, bgRes))
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10f * dp).toInt() }
                layoutParams = lp
            }
            val tv = TextView(context).apply {
                text = label
                textSize = 14.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_primary))
                gravity = Gravity.CENTER
                setPadding((14f * dp).toInt(), (13f * dp).toInt(), (14f * dp).toInt(), (13f * dp).toInt())
            }
            card.addView(tv)
            card.setOnClickListener {
                dialog.dismiss()
                action()
            }
            container.addView(card)
        }

        addChoice("Open Settings", R.color.sw_pastel_amber) { onOpenSettings() }
        addChoice(context.getString(R.string.battery_already_enabled), R.color.sw_pastel_mint) {
            onAlreadyEnabled()
        }
        addChoice("Later", R.color.sw_cream_bg) { onLater?.invoke() }

        dialog.show()
        animateEntrance(view, fromBottom = true)
    }

    fun showPauseScopeDialog(
        context: Context,
        onPauseOnlyForMe: () -> Unit,
        onAskHostPauseAll: () -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_wavey_choice, null)
        view.findViewById<TextView>(R.id.tvChoiceTitle).text = "Pause Playback"
        view.findViewById<TextView>(R.id.tvChoiceSub).text =
            "Pause only on your phone (catches right back up on resume), or ask the Host to pause everyone."

        val container = view.findViewById<LinearLayout>(R.id.choiceContainer)
        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        val dp = context.resources.displayMetrics.density

        fun addPauseCard(title: String, sub: String, bgRes: Int, onPick: () -> Unit) {
            val card = MaterialCardView(context).apply {
                radius = 18f * dp
                cardElevation = 0f
                strokeWidth = (1.5f * dp).toInt()
                strokeColor = ContextCompat.getColor(context, R.color.sw_border_subtle)
                setCardBackgroundColor(ContextCompat.getColor(context, bgRes))
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10f * dp).toInt() }
                layoutParams = lp
            }
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                val p = (14f * dp).toInt()
                setPadding(p, (11f * dp).toInt(), p, (11f * dp).toInt())
            }
            col.addView(TextView(context).apply {
                text = title
                textSize = 14.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_primary))
            })
            col.addView(TextView(context).apply {
                text = sub
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_secondary))
            })
            card.addView(col)
            card.setOnClickListener {
                dialog.dismiss()
                onPick()
            }
            container.addView(card)
        }

        addPauseCard(
            "Pause Only for Me",
            "Mute/pause here only — tap Resume later to jump straight back in sync",
            R.color.sw_pastel_sky,
            onPauseOnlyForMe
        )
        addPauseCard(
            "Ask Host to Pause Everyone",
            "Sends a pause request to the Room Host for approval",
            R.color.sw_pastel_amber,
            onAskHostPauseAll
        )

        dialog.show()
        animateEntrance(view, fromBottom = true)
    }

    fun showAvatarCropDialog(
        context: Context,
        sourceBitmap: Bitmap,
        onSave: (Bitmap) -> Unit,
        onCancel: (() -> Unit)? = null
    ): Dialog {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_avatar_crop, null)
        val cropView = view.findViewById<AvatarCropView>(R.id.avatarCropView)
        val seekZoom = view.findViewById<android.widget.SeekBar>(R.id.sbCropZoom)
        var updatingFromView = false

        cropView.onZoomChanged = { scale ->
            val targetProgress = (((scale - AvatarCropView.MIN_ZOOM) / (AvatarCropView.MAX_ZOOM - AvatarCropView.MIN_ZOOM)) * seekZoom.max)
                .toInt()
                .coerceIn(0, seekZoom.max)
            if (seekZoom.progress != targetProgress) {
                updatingFromView = true
                seekZoom.progress = targetProgress
                updatingFromView = false
            }
        }
        cropView.setImageBitmap(sourceBitmap)

        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        var saved = false

        view.findViewById<View>(R.id.btnCropRotateLeft).setOnClickListener { cropView.rotateLeft() }
        view.findViewById<View>(R.id.btnCropRotateRight).setOnClickListener { cropView.rotateRight() }
        view.findViewById<View>(R.id.btnCropFlipH).setOnClickListener { cropView.flipHorizontal() }
        view.findViewById<View>(R.id.btnCropFlipV).setOnClickListener { cropView.flipVertical() }
        view.findViewById<View>(R.id.btnCropReset).setOnClickListener { cropView.resetTransform() }

        seekZoom.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && !updatingFromView) {
                    val ratio = progress.toFloat() / (seekBar?.max ?: 300).coerceAtLeast(1)
                    val targetZoom = AvatarCropView.MIN_ZOOM + ratio * (AvatarCropView.MAX_ZOOM - AvatarCropView.MIN_ZOOM)
                    cropView.setZoom(targetZoom, notifyListener = false)
                }
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
        })

        view.findViewById<View>(R.id.btnCropCancel).setOnClickListener {
            dialog.dismiss()
        }
        view.findViewById<View>(R.id.btnCropSave).setOnClickListener {
            val cropped = cropView.exportCroppedBitmap(512)
            if (cropped != null) {
                saved = true
                dialog.dismiss()
                onSave(cropped)
            } else {
                showToast(context, "Could not crop image")
            }
        }
        dialog.setOnDismissListener {
            if (!saved) onCancel?.invoke()
        }

        dialog.show()
        animateEntrance(view, fromBottom = true)
        return dialog
    }

    fun showAppUpdateDialog(
        context: Context,
        result: com.syncwave.app.util.AppUpdateChecker.UpdateCheckResult?,
        currentVersion: String,
        autoCheckEnabled: Boolean,
        onToggleAutoCheck: (Boolean) -> Unit,
        onCheckNow: () -> Unit,
        onDownloadUrl: (String) -> Unit,
        dismissLabel: String = context.getString(R.string.cancel)
    ): Dialog {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_wavey_choice, null)
        val hasUpdate = result?.status == com.syncwave.app.util.AppUpdateChecker.Status.UPDATE_AVAILABLE
        view.findViewById<TextView>(R.id.tvChoiceTitle).text = if (hasUpdate) {
            "Update Available (${result!!.latestVersion})"
        } else {
            "App Updates (v$currentVersion)"
        }

        val subView = view.findViewById<TextView>(R.id.tvChoiceSub)
        subView.text = when (result?.status) {
            com.syncwave.app.util.AppUpdateChecker.Status.UPDATE_AVAILABLE ->
                "Installed: v$currentVersion • Latest: ${result.latestVersion}"
            com.syncwave.app.util.AppUpdateChecker.Status.UP_TO_DATE ->
                "You are running the latest version (v$currentVersion)."
            else ->
                "Installed: v$currentVersion • Check GitHub Releases when connected to Wi-Fi or mobile data."
        }

        val container = view.findViewById<LinearLayout>(R.id.choiceContainer)
        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        val dp = context.resources.displayMetrics.density

        view.findViewById<MaterialButton>(R.id.btnChoiceClose).apply {
            text = dismissLabel
            setOnClickListener { dialog.dismiss() }
        }

        if (hasUpdate && result != null) {
            val formattedNotes = com.syncwave.app.util.AppUpdateChecker.formatReleaseNotes(result.releaseNotes)
            val notesCard = MaterialCardView(context).apply {
                radius = 16f * dp
                cardElevation = 0f
                strokeWidth = (1f * dp).toInt()
                strokeColor = ContextCompat.getColor(context, R.color.sw_border_subtle)
                setCardBackgroundColor(ContextCompat.getColor(context, R.color.sw_surface_white))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (12f * dp).toInt() }
            }
            val notesInner = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((14f * dp).toInt(), (11f * dp).toInt(), (14f * dp).toInt(), (12f * dp).toInt())
            }
            notesInner.addView(TextView(context).apply {
                text = context.getString(R.string.update_whats_new_label, result.latestVersion)
                textSize = 12.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.sw_coral_dark))
                setPadding(0, 0, 0, (4f * dp).toInt())
            })
            val notesText = TextView(context).apply {
                text = if (formattedNotes.isNotBlank()) {
                    formattedNotes
                } else {
                    "Install ${result.latestVersion} for the latest improvements and fixes."
                }
                textSize = 12.5f
                setLineSpacing(2f * dp, 1f)
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_primary))
                setLinkTextColor(ContextCompat.getColor(context, R.color.sw_coral_dark))
                movementMethod = android.text.method.LinkMovementMethod.getInstance()
            }
            val maxScrollPx = (150f * dp).toInt()
            val scrollView = object : android.widget.ScrollView(context) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    val capped = View.MeasureSpec.makeMeasureSpec(maxScrollPx, View.MeasureSpec.AT_MOST)
                    super.onMeasure(widthMeasureSpec, capped)
                }
            }.apply {
                isVerticalScrollBarEnabled = true
                addView(notesText)
            }
            notesInner.addView(scrollView)
            notesCard.addView(notesInner)
            container.addView(notesCard)
        }

        fun addButtonCard(label: String, bgRes: Int, boldColor: Int = R.color.sw_text_primary, action: () -> Unit) {
            val card = MaterialCardView(context).apply {
                radius = 18f * dp
                cardElevation = 0f
                strokeWidth = (1.5f * dp).toInt()
                strokeColor = ContextCompat.getColor(context, R.color.sw_border_subtle)
                setCardBackgroundColor(ContextCompat.getColor(context, bgRes))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10f * dp).toInt() }
            }
            card.addView(TextView(context).apply {
                text = label
                textSize = 14.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, boldColor))
                gravity = Gravity.CENTER
                setPadding((14f * dp).toInt(), (13f * dp).toInt(), (14f * dp).toInt(), (13f * dp).toInt())
            })
            card.setOnClickListener {
                dialog.dismiss()
                action()
            }
            container.addView(card)
        }

        if (hasUpdate && result != null) {
            addButtonCard("Download Update (${result.latestVersion})", R.color.sw_coral_primary, android.R.color.white) {
                onDownloadUrl(result.downloadUrl)
            }
            addButtonCard("View Release Notes", R.color.sw_pastel_sky) {
                onDownloadUrl(result.releaseUrl)
            }
        }
        addButtonCard("Check GitHub Releases Now", R.color.sw_pastel_mint) {
            onCheckNow()
        }
        addButtonCard("Open TaalMesh Download Website", R.color.sw_pastel_sky) {
            onDownloadUrl(com.syncwave.app.util.Constants.DOWNLOAD_WEBSITE_URL)
        }
        addButtonCard(
            if (autoCheckEnabled) "Auto-Check Online: ON (Tap to turn OFF)" else "Auto-Check Online: OFF (Tap to turn ON)",
            R.color.sw_cream_bg
        ) {
            onToggleAutoCheck(!autoCheckEnabled)
        }

        dialog.show()
        animateEntrance(view, fromBottom = true)
        return dialog
    }

    fun showReferralRewardsDialog(
        context: Context,
        localUserId: String,
        localName: String,
        points: Int,
        referredBy: com.syncwave.app.util.ReferralManager.ReferralRecord?,
        referredFriends: List<com.syncwave.app.util.ReferralManager.ReferralRecord>,
        websiteInviteUrl: String,
        onOpenWebsite: (String) -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_wavey_choice, null)
        view.findViewById<TextView>(R.id.tvChoiceTitle).text = "Rewards • $points pts"
        val body = buildString {
            append("Your Referral ID: $localName ($localUserId)\n")
            append("Every verified QR invite awards +10 pts to BOTH you and your friend.\n\n")
            if (referredBy != null) {
                append("Referred By (Verified): ${referredBy.peerName} (${referredBy.peerId}) • +${referredBy.pointsAwarded} pts\n")
            } else {
                append("Referred By: Not claimed on this phone yet\n")
            }
            if (referredFriends.isEmpty()) {
                append("Friends You Referred: None yet")
            } else {
                append("Friends You Referred (${referredFriends.size}):\n")
                referredFriends.take(5).forEach { rec ->
                    append("• ${rec.peerName} (${rec.peerId}) • Room ${rec.roomCode} • +${rec.pointsAwarded} pts\n")
                }
            }
        }.trim()
        view.findViewById<TextView>(R.id.tvChoiceSub).text = body

        val container = view.findViewById<LinearLayout>(R.id.choiceContainer)
        val dialog = buildCustomDialog(context, view, bottomAligned = true)
        val dp = context.resources.displayMetrics.density

        fun addCardBtn(label: String, bgRes: Int, onClick: () -> Unit) {
            val card = MaterialCardView(context).apply {
                radius = 18f * dp
                cardElevation = 0f
                strokeWidth = (1.5f * dp).toInt()
                strokeColor = ContextCompat.getColor(context, R.color.sw_border_subtle)
                setCardBackgroundColor(ContextCompat.getColor(context, bgRes))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10f * dp).toInt() }
            }
            card.addView(TextView(context).apply {
                text = label
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.sw_text_primary))
                gravity = Gravity.CENTER
                setPadding((14f * dp).toInt(), (12f * dp).toInt(), (14f * dp).toInt(), (12f * dp).toInt())
            })
            card.setOnClickListener {
                dialog.dismiss()
                onClick()
            }
            container.addView(card)
        }

        addCardBtn("Copy Referral Website Link", R.color.sw_pastel_mint) {
            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cb?.setPrimaryClip(ClipData.newPlainText("TaalMesh Referral Link", websiteInviteUrl))
            showToast(context, "Referral website link copied")
        }
        addCardBtn("Open TaalMesh Download Website", R.color.sw_pastel_sky) {
            onOpenWebsite(websiteInviteUrl)
        }
        addCardBtn("Close", R.color.sw_cream_bg) {}

        dialog.show()
        animateEntrance(view, fromBottom = true)
    }

    private fun buildCustomDialog(context: Context, view: View, bottomAligned: Boolean): Dialog {
        return Dialog(context).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(view)
            window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                val lp = attributes
                lp.width = WindowManager.LayoutParams.MATCH_PARENT
                lp.height = WindowManager.LayoutParams.WRAP_CONTENT
                lp.gravity = if (bottomAligned) Gravity.BOTTOM else Gravity.CENTER
                lp.dimAmount = 0.45f
                attributes = lp
                addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
            }
        }
    }

    private fun animateEntrance(view: View, fromBottom: Boolean) {
        view.alpha = 0f
        view.translationY = if (fromBottom) 90f else 36f
        view.scaleX = if (fromBottom) 0.98f else 0.93f
        view.scaleY = if (fromBottom) 0.98f else 0.93f
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(240L)
            .setInterpolator(DecelerateInterpolator(1.6f))
            .start()
    }
}
