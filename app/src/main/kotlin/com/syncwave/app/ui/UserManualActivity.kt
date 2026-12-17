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
 * local mesh connection method (Shared Wi-Fi / Mobile Hotspot, Instant Hotspot, QR Code, mDNS Room ID)
 * and audio sharing mode.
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
                heading = "Shared Wi-Fi or Mobile Hotspot + QR Code",
                subtitle = "Fastest direct TCP/UDP connection — works with or without internet",
                headerColorRes = R.color.sw_pastel_sky,
                steps = listOf(
                    ManualStep(
                        "Step 1: Connect Both Phones to One Local Network",
                        "Turn ON Mobile Hotspot on Host and connect Friend phones to that Hotspot (best for travel/college Wi-Fi), OR connect all phones to the same Wi-Fi router. Mobile data/internet is optional."
                    ),
                    ManualStep(
                        "Step 2 (Host): Host Room & Open the Room Tab",
                        "Tap 'Host Room' on Home and open the 'Room' tab. SyncWave binds TCP 45455 & UDP 45454, displays your Host IP (e.g., 192.168.43.1), registers mDNS (_syncwave._tcp.), and shows a live QR Code."
                    ),
                    ManualStep(
                        "Step 3 (Friend): Scan the Room QR Code",
                        "Tap 'Join Room' -> 'Scan Room QR Code' and scan the Host screen. SyncWave reads the Host IP directly from the QR and connects in under 1 second (no Location toggle required)."
                    )
                ),
                tipNote = "Important: Some public/college Wi-Fi routers enable AP Client Isolation, which blocks phone-to-phone connections. If scanning on router Wi-Fi times out, switch to Host Mobile Hotspot or Instant Hotspot."
            ),
            ManualSection(
                tag = "CONNECTION METHOD 2 • ROUTERLESS OFFLINE",
                heading = "1-Tap Instant Hotspot (Local-Only Wi-Fi)",
                subtitle = "Creates a temporary local Wi-Fi AP inside SyncWave — no router needed",
                headerColorRes = R.color.sw_pastel_mint,
                steps = listOf(
                    ManualStep(
                        "Step 1 (Host): Tap 'Instant Hotspot' in Room Tab",
                        "Keep Wi-Fi turned ON, tap 'Host Room', open the 'Room' tab, and tap 'Instant Hotspot'. Android spins up an isolated local Wi-Fi network and updates the Room QR with the Hotspot name, password, and Host IP."
                    ),
                    ManualStep(
                        "Step 2 (Friend): Scan QR or Join Shown Wi-Fi",
                        "On Android 10+, scanning the QR automatically prompts 1 tap to connect to the Host's Instant Hotspot. On Android 8–9 (or if prompted), connect to the Wi-Fi name and password shown on Host's card."
                    ),
                    ManualStep(
                        "Step 3: Automatic Wi-Fi Network Binding",
                        "SyncWave binds its TCP/UDP audio sockets to the local Wi-Fi network so cellular mobile data never hijacks local 'No Internet' traffic."
                    )
                ),
                tipNote = "Some device brands restrict programmatic Local-Only Hotspot; if unavailable, enable your phone's built-in Mobile Hotspot and tap 'Refresh QR'."
            ),
            ManualSection(
                tag = "CONNECTION METHOD 3 • TYPED ROOM ID",
                heading = "4-Digit Room ID via mDNS (_syncwave._tcp.)",
                subtitle = "Zero-scan pairing on shared Wi-Fi or Hotspot using Android NsdManager",
                headerColorRes = R.color.sw_pastel_lavender,
                steps = listOf(
                    ManualStep(
                        "Step 1: Share the Same Wi-Fi or Hotspot",
                        "Ensure Host and Friend devices are on the same Wi-Fi router or Host Mobile Hotspot."
                    ),
                    ManualStep(
                        "Step 2 (Host): Keep Room Open",
                        "Host keeps the Room active on SyncWave, advertising 'SyncWave-XXXX' via mDNS and UDP 45456 local beacon."
                    ),
                    ManualStep(
                        "Step 3 (Friend): Enter 4-Digit Code & Tap Join",
                        "Open 'Join Room', enter the 4-digit Room ID (e.g., 4092), and tap 'Join Room'. SyncWave resolves the Host IP via NsdManager mDNS and connects automatically."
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
                    ),
                    ManualStep(
                        "Browser Audio Stream (:45457), Quick Tile & Home Widget",
                        "Host can optionally toggle 'Browser Audio Stream (:45457)' inside the Room tab so any laptop or TV browser plays live audio at http://<host-ip>:45457/ (unencrypted LAN stream). Use the Android Quick Settings tile or Home Screen Widget for 1-tap Room status & Stop Sync."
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
                        "Room Access Security (Ask Host / Open / Key Locked)",
                        "In the Room tab, Host chooses how manual room-code or mDNS joiners are admitted: Ask Host (Host taps Accept/Decline, default), Open (any room-code peer enters automatically), or Key Locked (requires the 6-char Host Room Key shown in Room Security). QR joiners prove possession of the room secret embedded in the QR payload."
                    ),
                    ManualStep(
                        "DJ Handoff (Friend Wants to Play Next)",
                        "Friend taps 'Request DJ' in Studio. With 'Require DJ Approval' ON (default in Room tab), Host taps 'Accept' — or Host toggles approval OFF for instant takeover. Host can tap 'Reclaim DJ' anytime."
                    ),
                    ManualStep(
                        "Fine Sync Slider (-10ms to +10ms / +-200ms BT)",
                        "In Studio, slide left/right in 1 ms steps if a device sounds slightly early/late. Tap '+-200ms BT' chip when wearing Bluetooth earphones."
                    ),
                    ManualStep(
                        "Diagnostics, Background Stability & Battery",
                        "Tap the network info banner in Room (or 'Check Connection Diagnostics' on Join) to inspect active TCP 45455, mDNS, UDP 45454, and peer IPs. Visit Profile -> Device settings to allow unrestricted battery usage, and Profile -> Mesh settings to choose 35ms, 50ms, or 80ms jitter buffer."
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
