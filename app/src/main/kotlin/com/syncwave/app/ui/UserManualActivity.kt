package com.syncwave.app.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.syncwave.app.R
import com.syncwave.app.databinding.ActivityUserManualBinding

/**
 * Comprehensive User Manual explaining exact step-by-step instructions for every
 * connection method (QR Code, Hotspot/Wi-Fi LAN, Wi-Fi Direct) and audio sharing mode.
 */
class UserManualActivity : AppCompatActivity() {

    private data class ManualStep(val title: String, val body: String)
    private data class ManualSection(
        val tag: String,
        val heading: String,
        val subtitle: String,
        val headerColorRes: Int,
        val steps: List<ManualStep>,
        val tipNote: String? = null
    )

    private lateinit var binding: ActivityUserManualBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityUserManualBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnManualBack.setOnClickListener { finish() }
        binding.cardReplayTour.setOnClickListener {
            startActivity(
                Intent(this, AppTourActivity::class.java)
                    .putExtra(AppTourActivity.EXTRA_FROM_ONBOARDING, false)
            )
        }

        renderManualSections()
    }

    private fun renderManualSections() {
        val sections = listOf(
            ManualSection(
                tag = "CONNECTION METHOD 1 • RECOMMENDED",
                heading = "Join Using Room QR Code",
                subtitle = "Fastest offline pairing across Hotspot, Wi-Fi, and Android 10+ Wi-Fi Direct",
                headerColorRes = R.color.sw_pastel_sky,
                steps = listOf(
                    ManualStep(
                        "Step 1 (Host): Turn on Wi-Fi & Create Room",
                        "Make sure Wi-Fi is ON on the Host phone. Open Home and tap 'Host Room'. Grant nearby Wi-Fi, Notification, and Audio permissions if asked."
                    ),
                    ManualStep(
                        "Step 2 (Host): Open the Room Tab",
                        "Switch to the 'Room' tab at the bottom. You will see your 4-digit code (ROOM-XXXX) and a live QR Code card ('Scan to Join ROOM-XXXX')."
                    ),
                    ManualStep(
                        "Step 3 (Friend): Scan the Host QR Code",
                        "Open SyncWave on Friend's phone -> tap 'Join Room' -> tap 'Scan Room QR Code' -> point the camera at the Host QR screen. SyncWave reads the Host's local IP and direct P2P group credentials and connects automatically."
                    )
                ),
                tipNote = "Works best when both phones share a router/Hotspot OR run Android 10+ with Wi-Fi enabled."
            ),
            ManualSection(
                tag = "CONNECTION METHOD 2 • EASIEST FOR GROUPS",
                heading = "Shared Wi-Fi or Mobile Hotspot + Room ID",
                subtitle = "Zero Location-P2P issues — uses direct LAN UDP 45456 beacon & TCP 45455",
                headerColorRes = R.color.sw_pastel_mint,
                steps = listOf(
                    ManualStep(
                        "Step 1: Put Both Phones on One Network",
                        "Turn ON Mobile Hotspot on Host phone and connect Friend phones to that Hotspot (or connect all phones to the same Wi-Fi router). Internet/mobile data is NOT required."
                    ),
                    ManualStep(
                        "Step 2 (Host): Start a Room",
                        "Open Home -> tap 'Host Room'. SyncWave automatically starts listening on TCP 45455 and broadcasting UDP 45456 beacons across the local network."
                    ),
                    ManualStep(
                        "Step 3 (Friend): Enter 4-Digit ID or Scan QR",
                        "Tap 'Join Room', type the 4-digit Room ID shown on Host (or scan QR), and tap 'Join Room'. Friends connect within 1–3 seconds."
                    )
                ),
                tipNote = "Recommended whenever two phone brands restrict background Wi-Fi Direct probes."
            ),
            ManualSection(
                tag = "CONNECTION METHOD 3 • PURE PEER-TO-PEER",
                heading = "Offline Wi-Fi Direct (No Hotspot / Router)",
                subtitle = "Uses Wi-Fi Direct DNS-SD + Nearby Connections fallback",
                headerColorRes = R.color.sw_pastel_lavender,
                steps = listOf(
                    ManualStep(
                        "Step 1 (Both Phones): Enable Wi-Fi & Location",
                        "Android OS requires both Wi-Fi AND the system Location toggle to be turned ON for Wi-Fi Direct discovery (no GPS location is ever collected)."
                    ),
                    ManualStep(
                        "Step 2 (Host): Keep SyncWave Open While Pairing",
                        "Tap 'Host Room' and open the 'Room' tab. SyncWave registers '_syncwave._udp' and initiates peer probing."
                    ),
                    ManualStep(
                        "Step 3 (Friend): Enter 4-Digit ID & Wait up to 20s",
                        "Type the Host's 4-digit Room ID and tap 'Join Room'. Keep both phones unlocked within 5–10 meters until Connected Peers updates."
                    )
                )
            ),
            ManualSection(
                tag = "AUDIO MODE A • UNIVERSAL APP CAPTURE",
                heading = "Share Any App Live (YouTube, Insta, WhatsApp)",
                subtitle = "Captures internal device audio at 48 kHz & streams at ~48 KB/s ADPCM",
                headerColorRes = R.color.sw_pastel_peach,
                steps = listOf(
                    ManualStep(
                        "Step 1: Connect Peers in a Room First",
                        "Confirm at least 1 friend appears in the 'Room' tab (or Host banner shows connected peers)."
                    ),
                    ManualStep(
                        "Step 2: Tap 'Share Any App Live' (Android 10+ Host)",
                        "From Home, tap 'Share Any App Live' and accept Android's Screen/Audio Capture prompt. A persistent SyncWave notification keeps background capture alive."
                    ),
                    ManualStep(
                        "Step 3: Open YouTube, Instagram, WhatsApp, or Spotify",
                        "Press play in any app! SyncWave auto-detects speech/music, displays real-time waveform energy, and switches to 'Standby' whenever playback pauses or goes silent."
                    )
                ),
                tipNote = "Single-Room Tip: Wear headphones on the Host in Live Mode because third-party apps play audio instantly on Host speakers while Friends buffer 35–80 ms. DRM-protected streams and voice calls are blocked by Android OS security policy."
            ),
            ManualSection(
                tag = "AUDIO MODE B • LOCAL MUSIC FILES",
                heading = "Pick Local Track (.mp3 / .wav) — Sub-20ms Sync",
                subtitle = "Pre-caches the verified file to all phones for sample-tight Host + Friend playback",
                headerColorRes = R.color.sw_pastel_teal,
                steps = listOf(
                    ManualStep(
                        "Step 1: Tap 'Pick Track' on Home",
                        "Select any local .mp3 or .wav file up to 100 MB (files under 25 MB transfer fastest)."
                    ),
                    ManualStep(
                        "Step 2: Wait for 100% SHA-256 Pre-Buffer",
                        "Each peer caches the audio file locally, verifies its SHA-256 hash, and reports READY TO SYNC PLAYBACK."
                    ),
                    ManualStep(
                        "Step 3: Control Playback in Studio",
                        "Play, Pause, and Seek in Studio execute at an aligned Host clock timestamp (+1.2 s lead) so every phone stays within <= 20 ms."
                    )
                )
            ),
            ManualSection(
                tag = "DJ HANDOFF, SYNC SLIDER & TROUBLESHOOTING",
                heading = "Passing DJ Role, Adjusting Delay & Fixing Drops",
                subtitle = "Multi-DJ control and per-device fine tuning",
                headerColorRes = R.color.sw_pastel_amber,
                steps = listOf(
                    ManualStep(
                        "DJ Handoff (Friend Wants to Play Next)",
                        "Friend taps 'Request DJ' in Studio. With 'Require DJ Approval' ON (default in Room tab), Host taps 'Accept' — or Host toggles approval OFF for instant takeover. Host can tap 'Reclaim DJ' anytime."
                    ),
                    ManualStep(
                        "Fine Sync Slider (-10ms to +10ms / +-200ms BT)",
                        "In Studio, slide left/right in 1 ms steps if a device sounds slightly early/late. Tap '+-200ms BT' chip when wearing Bluetooth earphones."
                    ),
                    ManualStep(
                        "Background Stability & Battery Optimization",
                        "Visit Profile -> Device settings to allow unrestricted battery usage so OEM power savers do not kill long listening sessions. Profile -> Mesh settings lets you choose 35ms, 50ms, or 80ms jitter buffer."
                    )
                )
            )
        )

        val container = binding.manualSectionsContainer
        container.removeAllViews()
        val dp = resources.displayMetrics.density

        sections.forEachIndexed { idx, section ->
            val card = MaterialCardView(this).apply {
                radius = 22f * dp
                strokeWidth = (1f * dp).toInt()
                strokeColor = ContextCompat.getColor(this@UserManualActivity, R.color.sw_border_subtle)
                setCardBackgroundColor(ContextCompat.getColor(this@UserManualActivity, R.color.sw_surface_white))
                cardElevation = 0f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < sections.lastIndex) bottomMargin = (14f * dp).toInt()
                }
            }

            val rootCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }

            // Pastel Header Strip (tapping toggles section body)
            val headerBox = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(ContextCompat.getColor(this@UserManualActivity, section.headerColorRes))
                setPadding((16f * dp).toInt(), (14f * dp).toInt(), (16f * dp).toInt(), (14f * dp).toInt())
            }
            val headerTextCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            headerTextCol.addView(TextView(this).apply {
                text = section.tag
                letterSpacing = 0.05f
                setTextColor(ContextCompat.getColor(this@UserManualActivity, R.color.sw_coral_dark))
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
            })
            headerTextCol.addView(TextView(this).apply {
                text = section.heading
                setTextColor(ContextCompat.getColor(this@UserManualActivity, R.color.sw_text_primary))
                textSize = 16.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, (2f * dp).toInt(), 0, (2f * dp).toInt())
            })
            headerTextCol.addView(TextView(this).apply {
                text = section.subtitle
                setTextColor(ContextCompat.getColor(this@UserManualActivity, R.color.sw_text_secondary))
                textSize = 12f
            })

            val toggleGlyph = TextView(this).apply {
                text = "−"
                setTextColor(ContextCompat.getColor(this@UserManualActivity, R.color.sw_text_primary))
                textSize = 20f
                setTypeface(null, Typeface.BOLD)
                setPadding((10f * dp).toInt(), 0, (4f * dp).toInt(), 0)
            }
            headerBox.addView(headerTextCol)
            headerBox.addView(toggleGlyph)

            // Body with numbered steps
            val bodyCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((16f * dp).toInt(), (12f * dp).toInt(), (16f * dp).toInt(), (14f * dp).toInt())
            }

            section.steps.forEachIndexed { sIdx, step ->
                val stepRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.TOP
                    setPadding(0, 0, 0, if (sIdx < section.steps.lastIndex) (12f * dp).toInt() else 0)
                }
                val numCircle = MaterialCardView(this).apply {
                    radius = 12f * dp
                    cardElevation = 0f
                    setCardBackgroundColor(ContextCompat.getColor(this@UserManualActivity, R.color.sw_coral_primary))
                    layoutParams = LinearLayout.LayoutParams((24f * dp).toInt(), (24f * dp).toInt()).apply {
                        topMargin = (2f * dp).toInt()
                        marginEnd = (10f * dp).toInt()
                    }
                    addView(TextView(this@UserManualActivity).apply {
                        text = (sIdx + 1).toString()
                        gravity = Gravity.CENTER
                        setTextColor(Color.WHITE)
                        textSize = 12f
                        setTypeface(null, Typeface.BOLD)
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    })
                }
                val stepTextCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                stepTextCol.addView(TextView(this).apply {
                    text = step.title
                    setTextColor(ContextCompat.getColor(this@UserManualActivity, R.color.sw_text_primary))
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                })
                stepTextCol.addView(TextView(this).apply {
                    text = step.body
                    setTextColor(ContextCompat.getColor(this@UserManualActivity, R.color.sw_text_secondary))
                    textSize = 13f
                    setLineSpacing(2f * dp, 1f)
                    setPadding(0, (3f * dp).toInt(), 0, 0)
                })
                stepRow.addView(numCircle)
                stepRow.addView(stepTextCol)
                bodyCol.addView(stepRow)
            }

            if (!section.tipNote.isNullOrBlank()) {
                val tipCard = MaterialCardView(this).apply {
                    radius = 12f * dp
                    cardElevation = 0f
                    strokeWidth = (1f * dp).toInt()
                    strokeColor = ContextCompat.getColor(this@UserManualActivity, R.color.sw_border_subtle)
                    setCardBackgroundColor(ContextCompat.getColor(this@UserManualActivity, R.color.sw_cream_bg))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (12f * dp).toInt() }
                }
                tipCard.addView(TextView(this).apply {
                    text = section.tipNote
                    setTextColor(ContextCompat.getColor(this@UserManualActivity, R.color.sw_text_secondary))
                    textSize = 12f
                    setPadding((12f * dp).toInt(), (9f * dp).toInt(), (12f * dp).toInt(), (9f * dp).toInt())
                })
                bodyCol.addView(tipCard)
            }

            headerBox.setOnClickListener {
                val expanded = bodyCol.visibility == View.VISIBLE
                bodyCol.visibility = if (expanded) View.GONE else View.VISIBLE
                toggleGlyph.text = if (expanded) "+" else "−"
            }

            rootCol.addView(headerBox)
            rootCol.addView(bodyCol)
            card.addView(rootCol)
            container.addView(card)
        }
    }
}
