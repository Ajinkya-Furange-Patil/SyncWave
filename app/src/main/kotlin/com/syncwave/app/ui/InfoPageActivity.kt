package com.syncwave.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.syncwave.app.BuildConfig
import com.syncwave.app.R
import com.syncwave.app.databinding.ActivityInfoPageBinding

/**
 * Custom Wavey page displaying Privacy Policy or Contact Us & MAD Project attribution.
 */
class InfoPageActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PAGE_TYPE = "page_type"
        const val PAGE_PRIVACY = "privacy"
        const val PAGE_CONTACT = "contact"
    }

    private lateinit var binding: ActivityInfoPageBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityInfoPageBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnInfoBack.setOnClickListener { finish() }

        val pageType = intent.getStringExtra(EXTRA_PAGE_TYPE) ?: PAGE_PRIVACY
        if (pageType == PAGE_CONTACT) {
            binding.tvInfoTitle.setText(R.string.contact_title)
            renderContactPage()
        } else {
            binding.tvInfoTitle.setText(R.string.privacy_title)
            renderPrivacyPage()
        }
    }

    private fun renderPrivacyPage() {
        val dp = resources.displayMetrics.density
        val root = binding.infoCardsContainer
        root.removeAllViews()

        root.addView(
            buildHeroCard(
                bgColorRes = R.color.sw_pastel_sky,
                iconRes = R.drawable.ic_check_circle,
                badge = "ZERO SERVERS • LOCAL NETWORK ONLY",
                title = "Your Audio & Data Stay On Your Local Network",
                subtitle = "SyncWave creates direct device-to-device rooms over shared Wi-Fi, Mobile Hotspot, or Instant Local-Only Hotspot. No cloud servers, accounts, analytics, or external uploads are used."
            )
        )

        addSpacer(root, 14, dp)
        root.addView(
            buildSectionCard(
                title = "1. Encrypted Local Audio & Mesh Transmission",
                body = "• Room connections authenticate using ephemeral P-256 ECDH key exchange + HMAC-SHA256 challenge-response, with ChaCha20-Poly1305 encryption on TCP control/files (45455) and UDP live audio (45454).\n" +
                    "• QR Codes (SW3|...) carry your 4-digit Room ID, local Wi-Fi/Hotspot IPv4 addresses, optional Instant Hotspot credentials, and an ephemeral 128-bit room secret — nothing leaves your local network."
            )
        )

        addSpacer(root, 12, dp)
        root.addView(
            buildSectionCard(
                title = "2. Permissions We Request & Why",
                body = "• Network & Wi-Fi Sockets (INTERNET, CHANGE_WIFI_MULTICAST_STATE, CHANGE_NETWORK_STATE): Required by Android OS at the kernel level to open local TCP/UDP sockets, discover peers via mDNS (NsdManager), serve offline friend invites (:45457/get), bind local 'no-internet' Hotspot links, and power the optional Profile -> App Updates check (GitHub Releases only). Audio rooms stay offline.\n" +
                    "• Nearby Wi-Fi / Legacy Location: Used only when you start Quick Hotspot (LocalOnlyHotspot). SyncWave never reads or tracks your GPS coordinates.\n" +
                    "• Camera: Used only when you tap 'Scan Room QR Code' to decode Host QR codes offline on-device. No images or video frames are saved or uploaded.\n" +
                    "• Microphone (RECORD_AUDIO): Requested strictly on demand only if you open 'Pass the Mic' or 'Auto-Calibrate Sound' to measure speaker/earbud delay locally. Audio frames are never recorded to storage or uploaded.\n" +
                    "• Audio & Media Storage: Reads only the local music track or gallery avatar photo you explicitly pick.\n" +
                    "• Notifications & MediaProjection: Runs the foreground playback service and captures live system audio only during active sessions you start."
            )
        )

        addSpacer(root, 12, dp)
        root.addView(
            buildSectionCard(
                title = "3. On-Device History & Instant Deletion",
                body = "• App cloud backups are disabled (android:allowBackup=\"false\").\n" +
                    "• Profile preferences, room logs, calibration profiles, and temporary cached tracks remain strictly in private app storage.\n" +
                    "• You can permanently erase all saved room history and immediately close any running room anytime from Home -> Recent Rooms -> Clear All."
            )
        )
    }

    private fun renderContactPage() {
        val dp = resources.displayMetrics.density
        val root = binding.infoCardsContainer
        root.removeAllViews()

        root.addView(
            buildHeroCard(
                bgColorRes = R.color.sw_pastel_peach,
                iconRes = R.drawable.ic_wavey_mascot,
                badge = "SYNCWAVE v${BuildConfig.VERSION_NAME} (BUILD ${BuildConfig.VERSION_CODE})",
                title = getString(R.string.dev_name),
                subtitle = getString(R.string.dev_project_note)
            )
        )

        addSpacer(root, 14, dp)
        root.addView(buildDeveloperDetailsCard(dp))

        addSpacer(root, 14, dp)
        val phone = getString(R.string.dev_phone)
        root.addView(
            buildInteractiveContactCard(
                dp = dp,
                bgColorRes = R.color.sw_pastel_mint,
                label = "PHONE / WHATSAPP",
                value = phone,
                actionLabel = getString(R.string.tap_to_call),
                onPrimaryTap = {
                    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                    runCatching { startActivity(intent) }.onFailure {
                        copyToClipboard("Phone", phone)
                    }
                },
                onCopyTap = { copyToClipboard("Phone", phone) }
            )
        )

        addSpacer(root, 10, dp)
        val email = getString(R.string.dev_email)
        root.addView(
            buildInteractiveContactCard(
                dp = dp,
                bgColorRes = R.color.sw_pastel_sky,
                label = "EMAIL ADDRESS",
                value = email,
                actionLabel = getString(R.string.tap_to_email),
                onPrimaryTap = {
                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")).apply {
                        putExtra(Intent.EXTRA_SUBJECT, "SyncWave App Feedback / Support")
                    }
                    runCatching { startActivity(intent) }.onFailure {
                        copyToClipboard("Email", email)
                    }
                },
                onCopyTap = { copyToClipboard("Email", email) }
            )
        )

        addSpacer(root, 10, dp)
        val webUrl = com.syncwave.app.util.Constants.DOWNLOAD_WEBSITE_URL
        root.addView(
            buildInteractiveContactCard(
                dp = dp,
                bgColorRes = R.color.sw_pastel_amber,
                label = "OFFICIAL DOWNLOAD WEBSITE",
                value = webUrl,
                actionLabel = "Tap to open latest APK portal",
                onPrimaryTap = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))
                    runCatching { startActivity(intent) }.onFailure {
                        copyToClipboard("Website", webUrl)
                    }
                },
                onCopyTap = { copyToClipboard("Website", webUrl) }
            )
        )
    }

    private fun buildHeroCard(
        bgColorRes: Int,
        iconRes: Int,
        badge: String,
        title: String,
        subtitle: String
    ): MaterialCardView {
        val dp = resources.displayMetrics.density
        return MaterialCardView(this).apply {
            radius = 24f * dp
            strokeWidth = (1.5f * dp).toInt()
            strokeColor = ContextCompat.getColor(this@InfoPageActivity, R.color.sw_coral_primary)
            setCardBackgroundColor(ContextCompat.getColor(this@InfoPageActivity, bgColorRes))
            cardElevation = 0f

            val col = LinearLayout(this@InfoPageActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding((20f * dp).toInt(), (20f * dp).toInt(), (20f * dp).toInt(), (20f * dp).toInt())
            }
            val iconCard = MaterialCardView(this@InfoPageActivity).apply {
                radius = 34f * dp
                cardElevation = 0f
                setCardBackgroundColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_surface_white))
                layoutParams = LinearLayout.LayoutParams((68f * dp).toInt(), (68f * dp).toInt())
                addView(ImageView(this@InfoPageActivity).apply {
                    setImageResource(iconRes)
                    setPadding((14f * dp).toInt(), (14f * dp).toInt(), (14f * dp).toInt(), (14f * dp).toInt())
                })
            }
            col.addView(iconCard)
            col.addView(TextView(this@InfoPageActivity).apply {
                text = badge
                letterSpacing = 0.05f
                setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_coral_dark))
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, (12f * dp).toInt(), 0, (4f * dp).toInt())
            })
            col.addView(TextView(this@InfoPageActivity).apply {
                text = title
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_text_primary))
                textSize = 19f
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(this@InfoPageActivity).apply {
                text = subtitle
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_text_secondary))
                textSize = 13f
                setLineSpacing(2f * dp, 1f)
                setPadding(0, (6f * dp).toInt(), 0, 0)
            })
            addView(col)
        }
    }

    private fun buildSectionCard(title: String, body: String): MaterialCardView {
        val dp = resources.displayMetrics.density
        return MaterialCardView(this).apply {
            radius = 20f * dp
            strokeWidth = (1f * dp).toInt()
            strokeColor = ContextCompat.getColor(this@InfoPageActivity, R.color.sw_border_subtle)
            setCardBackgroundColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_surface_white))
            cardElevation = 0f

            val col = LinearLayout(this@InfoPageActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((16f * dp).toInt(), (14f * dp).toInt(), (16f * dp).toInt(), (14f * dp).toInt())
            }
            col.addView(TextView(this@InfoPageActivity).apply {
                text = title
                setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_text_primary))
                textSize = 15.5f
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(this@InfoPageActivity).apply {
                text = body
                setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_text_secondary))
                textSize = 13f
                setLineSpacing(3f * dp, 1f)
                setPadding(0, (6f * dp).toInt(), 0, 0)
            })
            addView(col)
        }
    }

    private fun buildDeveloperDetailsCard(dp: Float): MaterialCardView {
        return MaterialCardView(this).apply {
            radius = 20f * dp
            strokeWidth = (1f * dp).toInt()
            strokeColor = ContextCompat.getColor(this@InfoPageActivity, R.color.sw_border_subtle)
            setCardBackgroundColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_surface_white))
            cardElevation = 0f

            val col = LinearLayout(this@InfoPageActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((16f * dp).toInt(), (14f * dp).toInt(), (16f * dp).toInt(), (14f * dp).toInt())
            }
            col.addView(TextView(this@InfoPageActivity).apply {
                text = "Academic & Developer Details"
                setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_text_primary))
                textSize = 15.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 0, 0, (10f * dp).toInt())
            })

            val rows = listOf(
                "Developer" to getString(R.string.dev_name),
                "Department" to getString(R.string.dev_department),
                "College" to getString(R.string.dev_college),
                "Project" to getString(R.string.dev_project_note)
            )
            rows.forEachIndexed { idx, (label, value) ->
                col.addView(TextView(this@InfoPageActivity).apply {
                    text = label.uppercase()
                    setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_coral_dark))
                    textSize = 10.5f
                    setTypeface(null, Typeface.BOLD)
                })
                col.addView(TextView(this@InfoPageActivity).apply {
                    text = value
                    setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_text_primary))
                    textSize = 14f
                    setPadding(0, (2f * dp).toInt(), 0, if (idx < rows.lastIndex) (10f * dp).toInt() else 0)
                })
            }
            addView(col)
        }
    }

    private fun buildInteractiveContactCard(
        dp: Float,
        bgColorRes: Int,
        label: String,
        value: String,
        actionLabel: String,
        onPrimaryTap: () -> Unit,
        onCopyTap: () -> Unit
    ): MaterialCardView {
        return MaterialCardView(this).apply {
            radius = 20f * dp
            strokeWidth = (1f * dp).toInt()
            strokeColor = ContextCompat.getColor(this@InfoPageActivity, R.color.sw_border_subtle)
            setCardBackgroundColor(ContextCompat.getColor(this@InfoPageActivity, bgColorRes))
            cardElevation = 0f

            val row = LinearLayout(this@InfoPageActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((16f * dp).toInt(), (14f * dp).toInt(), (14f * dp).toInt(), (14f * dp).toInt())
            }
            val textCol = LinearLayout(this@InfoPageActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(this@InfoPageActivity).apply {
                text = label
                setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_coral_dark))
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
            })
            textCol.addView(TextView(this@InfoPageActivity).apply {
                text = value
                setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_text_primary))
                textSize = 15.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, (2f * dp).toInt(), 0, (2f * dp).toInt())
            })
            textCol.addView(TextView(this@InfoPageActivity).apply {
                text = actionLabel
                setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_text_secondary))
                textSize = 12f
            })

            val copyPill = MaterialCardView(this@InfoPageActivity).apply {
                radius = 14f * dp
                cardElevation = 0f
                strokeWidth = (1f * dp).toInt()
                strokeColor = ContextCompat.getColor(this@InfoPageActivity, R.color.sw_border_subtle)
                setCardBackgroundColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_surface_white))
                addView(TextView(this@InfoPageActivity).apply {
                    text = "Copy"
                    setTextColor(ContextCompat.getColor(this@InfoPageActivity, R.color.sw_text_primary))
                    textSize = 12.5f
                    setTypeface(null, Typeface.BOLD)
                    setPadding((12f * dp).toInt(), (7f * dp).toInt(), (12f * dp).toInt(), (7f * dp).toInt())
                })
                setOnClickListener { onCopyTap() }
            }

            row.addView(textCol)
            row.addView(copyPill)
            addView(row)
            setOnClickListener { onPrimaryTap() }
        }
    }

    private fun addSpacer(parent: LinearLayout, heightDp: Int, dp: Float) {
        parent.addView(android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (heightDp * dp).toInt()
            )
        })
    }

    private fun copyToClipboard(label: String, value: String) {
        val cb = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(this, "${getString(R.string.copied_to_clipboard)}: $value", Toast.LENGTH_SHORT).show()
    }
}
