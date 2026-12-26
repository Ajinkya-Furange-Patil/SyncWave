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
                        "Tap 'Play Song' on Home (or the next icon in Player) and pick an MP3 or WAV file."
                    ),
                    ManualStep(
                        "Play, Pause & Seek Together",
                        "Once friends finish loading the song, tap Play Together! Every phone stays tightly synchronized."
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
                tipNote = "Echo Tip: Wear headphones on the phone playing Live App Sound so sound doesn't double up in the same room."
            ),
            ManualSection(
                tag = "6 • TAKING TURNS & SETTINGS",
                heading = "Let Friends Play, Fix Bluetooth Delay & Screen Off",
                subtitle = "Pass control between friends and tune comfort settings",
                headerColorRes = R.color.sw_pastel_amber,
                steps = listOf(
                    ManualStep(
                        "Take Turn Playing",
                        "Any friend in the room can tap 'Take Turn Playing' in Room or Player. Once Host taps Allow, that phone can play a song or app sound — and give control back anytime."
                    ),
                    ManualStep(
                        "Bluetooth Timing & Smoothness",
                        "If Bluetooth earphones feel slightly off-beat, open 'Bluetooth & Timing Adjust' in Player. For crowded Wi-Fi, set Profile -> Audio Smoothness to 'Extra Smooth'."
                    ),
                    ManualStep(
                        "Keep Playing When Screen Turns Off",
                        "Open Profile -> Keep Playing in Background and allow SyncWave to stay active while locked."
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
                        "Open App Info -> Battery saver -> select 'No restrictions' and enable 'Autostart'."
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
