package com.syncwave.app.ui

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.syncwave.app.R
import com.syncwave.app.databinding.ActivityAppTourBinding
import com.syncwave.app.util.Constants
import kotlin.math.abs

/**
 * Interactive 4-step onboarding tour shown to first-time installers and replayable anytime
 * from Profile -> User Manual -> Replay Interactive App Tour.
 */
class AppTourActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FROM_ONBOARDING = "from_onboarding"
    }

    private data class TourBullet(val number: String, val heading: String, val detail: String)
    private data class TourSlide(
        val eyebrow: String,
        val title: String,
        val summary: String,
        val heroBgRes: Int,
        val iconRes: Int,
        val bullets: List<TourBullet>
    )

    private lateinit var binding: ActivityAppTourBinding
    private var currentIndex = 0
    private var fromOnboarding = false

    private val slides by lazy {
        listOf(
            TourSlide(
                eyebrow = "STEP 1 • OVERVIEW",
                title = "Group Audio Sync, Zero Internet",
                summary = "Turn multiple Android phones into one synchronized speaker or headphone wall — works offline.",
                heroBgRes = R.color.sw_pastel_amber,
                iconRes = R.drawable.ic_wavey_mascot,
                bullets = listOf(
                    TourBullet(
                        "1",
                        "One Host, Up to 8 Friends",
                        "Create a Room on one phone (Host) and invite friends nearby using a QR code or 4-digit Room ID."
                    ),
                    TourBullet(
                        "2",
                        "20ms Clock Synchronization",
                        "SyncWave aligns playback timestamps over your local radio mesh so beats land together."
                    ),
                    TourBullet(
                        "3",
                        "Background-First Service",
                        "A live foreground notification keeps audio streaming safely even when screens turn off."
                    )
                )
            ),
            TourSlide(
                eyebrow = "STEP 2 • CONNECT PHONES",
                title = "3 Easy Ways to Join a Room",
                summary = "Pick any method below depending on where you are with friends.",
                heroBgRes = R.color.sw_pastel_sky,
                iconRes = R.drawable.ic_qr_scan,
                bullets = listOf(
                    TourBullet(
                        "1",
                        "Method A: Scan Room QR Code (Fastest)",
                        "Host opens the Room tab -> Friend taps Join Room -> Scan Room QR Code for instant offline pairing."
                    ),
                    TourBullet(
                        "2",
                        "Method B: Hotspot / Shared Wi-Fi + Room ID",
                        "Turn on Host Mobile Hotspot (or use same Wi-Fi) -> Friend enters the 4-digit Room ID (e.g., 4092)."
                    ),
                    TourBullet(
                        "3",
                        "Method C: Pure Offline Wi-Fi Direct",
                        "Keep Wi-Fi + OS Location ON on both phones -> Host creates Room -> Friend enters 4-digit ID."
                    )
                )
            ),
            TourSlide(
                eyebrow = "STEP 3 • AUDIO SOURCES",
                title = "Stream Any App or Local Music",
                summary = "Choose Live Any-App Capture for social/video apps or Local Track for lossless pre-cached sync.",
                heroBgRes = R.color.sw_pastel_mint,
                iconRes = R.drawable.ic_music_note,
                bullets = listOf(
                    TourBullet(
                        "1",
                        "Share Any App Live (YouTube, Insta, WhatsApp)",
                        "Host taps 'Share Any App Live' (Android 10+) and plays any app. Silence switches to Standby automatically."
                    ),
                    TourBullet(
                        "2",
                        "Wear Headphones on Host for Live Mode",
                        "Android apps play live audio immediately on Host while peers buffer 35–80ms, so headphones prevent echo."
                    ),
                    TourBullet(
                        "3",
                        "Pick Track (.mp3 / .wav) for Full Sync",
                        "Pre-caches audio with SHA-256 verification across all phones so Host & Friends play in strict lockstep."
                    )
                )
            ),
            TourSlide(
                eyebrow = "STEP 4 • CONTROLS & HELP",
                title = "DJ Handoff, Sync Slider & Manual",
                summary = "Let friends take turns playing music and tweak millisecond sync right in Studio.",
                heroBgRes = R.color.sw_pastel_lavender,
                iconRes = R.drawable.ic_dj_crown,
                bullets = listOf(
                    TourBullet(
                        "1",
                        "Tap-to-Approve DJ Handoff",
                        "Any friend can tap 'Request DJ' in Room/Studio. Host taps Accept to swap the active broadcaster."
                    ),
                    TourBullet(
                        "2",
                        "Studio Waveform & Sync Slider",
                        "Monitor real-time waveform energy, adjust ±10ms fine sync, or enable ±200ms BT for Bluetooth headsets."
                    ),
                    TourBullet(
                        "3",
                        "Full User Manual Anytime in Profile",
                        "Visit Profile -> User Manual for detailed steps, Privacy Policy, or Contact Us support anytime."
                    )
                )
            )
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityAppTourBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fromOnboarding = intent.getBooleanExtra(EXTRA_FROM_ONBOARDING, false)

        val gestureDetector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float
                ): Boolean {
                    val startX = e1?.x ?: return false
                    val dx = e2.x - startX
                    val dy = e2.y - (e1.y)
                    if (abs(dx) > 90 && abs(dx) > abs(dy) * 1.4f) {
                        if (dx < 0 && currentIndex < slides.lastIndex) {
                            renderSlide(currentIndex + 1, forward = true)
                            return true
                        } else if (dx > 0 && currentIndex > 0) {
                            renderSlide(currentIndex - 1, forward = false)
                            return true
                        }
                    }
                    return false
                }
            }
        )
        binding.tourScroll.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            false
        }

        binding.tvTourSkip.setOnClickListener { completeTour() }
        binding.btnTourBack.setOnClickListener {
            if (currentIndex > 0) renderSlide(currentIndex - 1, forward = false)
        }
        binding.btnTourNext.setOnClickListener {
            if (currentIndex < slides.lastIndex) {
                renderSlide(currentIndex + 1, forward = true)
            } else {
                completeTour()
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentIndex > 0) {
                    renderSlide(currentIndex - 1, forward = false)
                } else {
                    completeTour()
                }
            }
        })

        renderSlide(0, forward = true, animate = false)
    }

    private fun renderSlide(index: Int, forward: Boolean, animate: Boolean = true) {
        currentIndex = index.coerceIn(0, slides.lastIndex)
        val slide = slides[currentIndex]

        binding.tvTourStepBadge.text = getString(R.string.tour_badge_fmt, currentIndex + 1, slides.size)
        binding.cardTourHero.setCardBackgroundColor(ContextCompat.getColor(this, slide.heroBgRes))
        binding.ivTourIcon.setImageResource(slide.iconRes)
        binding.tvTourEyebrow.text = slide.eyebrow
        binding.tvTourTitle.text = slide.title
        binding.tvTourSummary.text = slide.summary

        binding.llTourSteps.removeAllViews()
        val dp = resources.displayMetrics.density
        slide.bullets.forEachIndexed { idx, bullet ->
            val card = MaterialCardView(this).apply {
                radius = 18f * dp
                strokeWidth = (1f * dp).toInt()
                strokeColor = ContextCompat.getColor(this@AppTourActivity, R.color.sw_border_subtle)
                setCardBackgroundColor(ContextCompat.getColor(this@AppTourActivity, R.color.sw_surface_white))
                cardElevation = 0f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < slide.bullets.lastIndex) bottomMargin = (10f * dp).toInt()
                }
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((14f * dp).toInt(), (12f * dp).toInt(), (14f * dp).toInt(), (12f * dp).toInt())
            }

            val numBadge = MaterialCardView(this).apply {
                radius = 16f * dp
                cardElevation = 0f
                setCardBackgroundColor(ContextCompat.getColor(this@AppTourActivity, R.color.sw_coral_primary))
                layoutParams = LinearLayout.LayoutParams((32f * dp).toInt(), (32f * dp).toInt()).apply {
                    marginEnd = (12f * dp).toInt()
                }
                addView(TextView(this@AppTourActivity).apply {
                    text = bullet.number
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                })
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(this).apply {
                text = bullet.heading
                setTextColor(ContextCompat.getColor(this@AppTourActivity, R.color.sw_text_primary))
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
            })
            textCol.addView(TextView(this).apply {
                text = bullet.detail
                setTextColor(ContextCompat.getColor(this@AppTourActivity, R.color.sw_text_secondary))
                textSize = 12.5f
                setPadding(0, (3f * dp).toInt(), 0, 0)
            })

            row.addView(numBadge)
            row.addView(textCol)
            card.addView(row)
            binding.llTourSteps.addView(card)
        }

        renderDots(dp)

        binding.btnTourBack.visibility = if (currentIndex > 0) View.VISIBLE else View.GONE
        binding.btnTourNext.setText(
            if (currentIndex == slides.lastIndex) R.string.tour_finish else R.string.tour_next
        )
        binding.tvTourSkip.visibility = if (currentIndex == slides.lastIndex) View.INVISIBLE else View.VISIBLE
        binding.tourScroll.scrollTo(0, 0)

        if (animate) {
            binding.tourSlideContainer.alpha = 0f
            binding.tourSlideContainer.translationX = (if (forward) 36f else -36f) * dp
            binding.tourSlideContainer.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(220L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun renderDots(dp: Float) {
        binding.llTourDots.removeAllViews()
        slides.indices.forEach { i ->
            val active = i == currentIndex
            val dot = MaterialCardView(this).apply {
                radius = 5f * dp
                cardElevation = 0f
                setCardBackgroundColor(
                    ContextCompat.getColor(
                        this@AppTourActivity,
                        if (active) R.color.sw_coral_primary else R.color.sw_border_subtle
                    )
                )
                layoutParams = LinearLayout.LayoutParams(
                    ((if (active) 28f else 9f) * dp).toInt(),
                    (8f * dp).toInt()
                ).apply {
                    marginEnd = (6f * dp).toInt()
                }
            }
            dot.setOnClickListener {
                if (i != currentIndex) renderSlide(i, forward = i > currentIndex)
            }
            binding.llTourDots.addView(dot)
        }
    }

    private fun completeTour() {
        getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
            .edit()
            .putBoolean(Constants.PREF_TOUR_COMPLETED, true)
            .apply()
        setResult(RESULT_OK)
        finish()
    }
}
