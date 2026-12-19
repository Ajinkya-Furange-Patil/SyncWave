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
                tag = "1 • CONNECTING PHONES",
                heading = "Same Wi-Fi or Mobile Hotspot + QR Code",
                subtitle = "Fastest way to connect — works anywhere even without mobile internet",
                headerColorRes = R.color.sw_pastel_sky,
                steps = listOf(
                    ManualStep(
                        "Put Phones on the Same Wi-Fi or Hotspot",
                        "Turn ON Mobile Hotspot on one phone and connect friend phones to it (great when outdoors), OR connect all phones to the same home/room Wi-Fi."
                    ),
                    ManualStep(
                        "Create a Room on One Phone",
                        "Tap 'Create Room' on Home. The Room tab opens with your 4-digit Room Code and a QR code for friends."
                    ),
                    ManualStep(
                        "Scan QR or Type Code on Friend Phones",
                        "On friend phones, tap 'Join Room' -> 'Scan Room QR Code' (or type the 4-digit code). Phones link up in a moment."
                    )
                ),
                tipNote = "Tip: Some public/college Wi-Fi routers block phones from talking directly to each other. If scanning on public Wi-Fi doesn't connect, turn on your Phone Hotspot instead!"
            ),
            ManualSection(
                tag = "2 • NO WIFI ROUTER?",
                heading = "Quick Hotspot (1-Tap Offline Connection)",
                subtitle = "Creates a private local connection straight between phones",
                headerColorRes = R.color.sw_pastel_mint,
                steps = listOf(
                    ManualStep(
                        "Tap 'Quick Hotspot' in the Room Tab",
                        "Keep Wi-Fi turned ON, create a room, and tap 'Quick Hotspot'. Your phone displays the hotspot details inside the QR code."
                    ),
                    ManualStep(
                        "Friends Scan the QR Code",
                        "Friends simply scan your screen QR (or join the Wi-Fi name and password shown) to enter the room."
                    )
                ),
                tipNote = "Some phone brands prefer their built-in Mobile Hotspot toggle in Android Settings; either one works great with SyncWave."
            ),
            ManualSection(
                tag = "3 • PLAYING MUSIC TOGETHER",
                heading = "Play Phone Songs or Any App Sound",
                subtitle = "Target delay stays under 20 ms for natural in-sync listening",
                headerColorRes = R.color.sw_pastel_peach,
                steps = listOf(
                    ManualStep(
                        "Play a Song File (MP3 / WAV — Best Sync)",
                        "Tap 'Play Song' on Home or the next icon in Player. SyncWave prepares the song on every phone first, then starts Play/Pause/Seek together."
                    ),
                    ManualStep(
                        "Play Any App Sound (YouTube, Spotify, Reels)",
                        "Tap 'Play Any App Sound' (Android 10+) and confirm Android's audio prompt. Whatever app you play is shared live with the whole room."
                    ),
                    ManualStep(
                        "Listen in a Web Browser (Optional)",
                        "Inside Room Settings, Host can toggle 'Listen in Web Browser' so a laptop or smart TV can open the link and play along on the same Wi-Fi."
                    )
                ),
                tipNote = "Echo Tip: When playing Live App Sound, wearing headphones on the playing phone stops sound from overlapping out loud with friend speakers."
            ),
            ManualSection(
                tag = "4 • TAKING TURNS & SETTINGS",
                heading = "Let Friends Play, Fix Bluetooth Delay & Privacy",
                subtitle = "Simple turn-taking and sound smoothness controls",
                headerColorRes = R.color.sw_pastel_amber,
                steps = listOf(
                    ManualStep(
                        "Who Can Join & Room Lock",
                        "Open 'Room Settings' on Host's Room tab anytime to switch between Ask Host (default), Anyone on Wi-Fi, or Passcode lock."
                    ),
                    ManualStep(
                        "Take Turn Playing",
                        "Any connected friend can tap 'Take Turn Playing' in Room or Player. Once Host taps Allow, that friend can play app audio or pick a song from their phone — and give control back anytime."
                    ),
                    ManualStep(
                        "Bluetooth Timing & Sound Smoothness",
                        "Wearing Bluetooth headphones that sound slightly delayed? Open 'Bluetooth & Timing Adjust' in Player, turn on Bluetooth Mode, and slide slightly until beats match. In Profile -> Audio Smoothness, pick 'Extra Smooth' if Wi-Fi is crowded."
                    ),
                    ManualStep(
                        "Keep Playing When Screen Turns Off",
                        "In Profile -> Keep Playing in Background, allow unrestricted background activity so Android won't pause music while your phone is locked."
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
