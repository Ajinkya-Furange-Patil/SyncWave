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
                tag = "1 • CONNECT VIA WI-FI + QR",
                heading = "Same Wi-Fi or Hotspot + QR Code",
                subtitle = "Fastest way to connect — works anywhere even without internet",
                headerColorRes = R.color.sw_pastel_sky,
                steps = listOf(
                    ManualStep(
                        "Put Phones on the Same Wi-Fi or Hotspot",
                        "Connect all phones to the same Wi-Fi router, OR turn ON Mobile Hotspot on the Host phone and connect friends to it."
                    ),
                    ManualStep(
                        "Create Room & Scan QR Code",
                        "Host taps 'Create Room' on Home and opens the Room tab. Friends tap 'Join Room' -> 'Scan Room QR Code' to join right away."
                    )
                ),
                tipNote = "Tip: Some public or college Wi-Fi routers block phones from talking directly. If scanning on public Wi-Fi doesn't connect, switch to your Phone Hotspot!"
            ),
            ManualSection(
                tag = "2 • NO ROUTER NEEDED",
                heading = "Quick Hotspot (Offline Local Wi-Fi)",
                subtitle = "Creates a private wireless link directly between phones",
                headerColorRes = R.color.sw_pastel_mint,
                steps = listOf(
                    ManualStep(
                        "Tap 'Quick Hotspot' in the Room Tab",
                        "Keep Wi-Fi turned ON, create a room, and tap 'Quick Hotspot'. SyncWave updates the QR code automatically."
                    ),
                    ManualStep(
                        "Friends Scan QR or Enter Shown Password",
                        "Friends scan the QR code (or connect to the Wi-Fi name shown on Host's card) to enter the room."
                    )
                ),
                tipNote = "Some phone brands prefer their built-in Mobile Hotspot toggle in Android Settings; both work smoothly."
            ),
            ManualSection(
                tag = "3 • NO CAMERA / QR NEEDED",
                heading = "Join Using a 4-Digit Room Code",
                subtitle = "Type the short 4-digit code on shared Wi-Fi or Hotspot",
                headerColorRes = R.color.sw_pastel_lavender,
                steps = listOf(
                    ManualStep(
                        "Keep Host Room Open",
                        "Make sure all phones are on the same Wi-Fi or Hotspot and keep the Host's room open."
                    ),
                    ManualStep(
                        "Type the 4-Digit Code",
                        "On friend phones, open Join Room, enter the 4-digit Room Code shown on Host, and tap 'Join Room'."
                    )
                )
            ),
            ManualSection(
                tag = "4 • PLAY SAVED SONGS",
                heading = "Play a Song File (MP3 / WAV)",
                subtitle = "Best precision — keeps beats aligned within 20 ms across all phones",
                headerColorRes = R.color.sw_pastel_teal,
                steps = listOf(
                    ManualStep(
                        "Pick Any Song from Your Phone",
                        "Tap 'Play Song' on Home (or tap 'Pick a Song' in Player) and choose an MP3 or WAV file."
                    ),
                    ManualStep(
                        "Play, Pause & Stop Together",
                        "Once friends finish loading the song, tap Play Together! Your Room tab shows everyone's chosen profile avatar and sync status."
                    )
                )
            ),
            ManualSection(
                tag = "5 • PLAY ANY APP LIVE",
                heading = "YouTube, Spotify, Instagram & Web Browser",
                subtitle = "Share live sound from any video or music app (Android 10+)",
                headerColorRes = R.color.sw_pastel_peach,
                steps = listOf(
                    ManualStep(
                        "Tap 'Play Any App Sound' on Home",
                        "Allow Android's audio sharing prompt, then open YouTube, Spotify, Reels, or any game and press play."
                    ),
                    ManualStep(
                        "Optional Browser Listening",
                        "Inside Room Settings, toggle 'Listen in Web Browser' so a laptop or smart TV on the same Wi-Fi can play along too."
                    )
                ),
                tipNote = "Echo Tip: Wear headphones on the phone playing Live App Sound (or turn on Silent Disco Mode in Profile) so sound doesn't double up in the same room."
            ),
            ManualSection(
                tag = "6 • TAKING TURNS, PAUSE & SETTINGS",
                heading = "Let Friends Play, Pause Control & Recent Rooms",
                subtitle = "Pass turns, pause only your phone or ask everyone, and manage saved rooms",
                headerColorRes = R.color.sw_pastel_amber,
                steps = listOf(
                    ManualStep(
                        "Take Turn Playing",
                        "Any friend in the room can tap 'Take Turn Playing' in Room or Player. Once Host taps Allow, that phone can play a song or app sound — and give control back anytime."
                    ),
                    ManualStep(
                        "Pause Only My Phone vs Pause Everyone",
                        "When a friend taps Pause in Player, they can pause just their own phone (and catch right back up on Resume) or ask the Host to Pause Everyone."
                    ),
                    ManualStep(
                        "Recent Rooms & Cleanup",
                        "Tap 'Recent Rooms' on Home or 'Rooms' on Profile to reopen any saved room or tap 'Clear All' to erase history and end active rooms cleanly."
                    )
                )
            ),
            ManualSection(
                tag = "7 • BRAND BATTERY GUIDES",
                heading = "Stop Xiaomi, Samsung, Vivo & Realme from Pausing Sync",
                subtitle = "One-time settings so music never stops with the screen off",
                headerColorRes = R.color.sw_pastel_pink,
                steps = listOf(
                    ManualStep(
                        "Xiaomi / Redmi / POCO (HyperOS / MIUI)",
                        "Open App Info -> Battery saver -> select 'No restrictions', enable 'Autostart', then tap 'Already Enabled' once on the Keep Playing prompt."
                    ),
                    ManualStep(
                        "Samsung (OneUI)",
                        "Open App Info -> Battery -> select 'Unrestricted', and remove SyncWave from 'Sleeping apps'."
                    ),
                    ManualStep(
                        "Vivo / Oppo / Realme / OnePlus",
                        "Open App Info -> Battery usage -> allow 'Background activity' and 'Auto-launch'."
                    )
                ),
                tipNote = "Fallback Tip: If shared 5 GHz router Wi-Fi drops or isolates friends, switch both phones to 2.4 GHz Wi-Fi or Host Mobile / Quick Hotspot."
            ),
            ManualSection(
                tag = "8 • SOUND QUALITY, STEREO & PASS THE MIC",
                heading = "Opus HD Sound, Left/Right Speakers & Voice Mic",
                subtitle = "Turn multiple phones into stereo speakers or speak live to the room",
                headerColorRes = R.color.sw_pastel_sky,
                steps = listOf(
                    ManualStep(
                        "Choose Sound Quality & Smoothness",
                        "Open Profile -> Sound Quality (Codec) to pick Standard (Low Battery) or High Quality Opus (64–160 kbps), or Profile -> Audio Smoothness for crowded Wi-Fi."
                    ),
                    ManualStep(
                        "Left, Right or Mono Speakers",
                        "Open Profile -> My Speaker Role (or tap a peer card in Room) to assign Full Stereo, Left [L], Right [R], or Mono [M] and tap 'Test Stereo'."
                    ),
                    ManualStep(
                        "Pass the Mic (Push-to-Talk & Hands-Free)",
                        "Once you hold the turn in Player, switch to Pass the Mic to talk live with noise/voice detection."
                    )
                )
            ),
            ManualSection(
                tag = "9 • CALIBRATE SPEAKERS & INVITE OFFLINE",
                heading = "Auto-Calibrate Sound, Silent Disco & Invite Friends",
                subtitle = "Match Bluetooth timing and share the SyncWave app without internet",
                headerColorRes = R.color.sw_pastel_lavender,
                steps = listOf(
                    ManualStep(
                        "Auto-Calibrate Sound & Sync Speed Check",
                        "Open Profile -> Sound Profiles & Calibration to run an automatic audio pulse check, tune ±5 ms offsets, or view live delay and grade in Profile -> Sync Speed Check."
                    ),
                    ManualStep(
                        "Silent Disco Mode",
                        "Turn ON Profile -> Silent Disco Mode (or the Silent Disco chip in Player) to mute phone speakers automatically until wired or Bluetooth headphones connect."
                    ),
                    ManualStep(
                        "Invite Friend (No App Needed)",
                        "In Host's Room tab, tap 'Invite Friend (No App Needed)'. Friends on the same Wi-Fi or Hotspot scan the Coral QR with their Camera browser to download and open SyncWave offline."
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
