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
                eyebrow = "STEP 1 • WELCOME",
                title = "Play Music Together on Nearby Phones",
                summary = "Turn friends' phones into synchronized speakers using local Wi-Fi or Hotspot — no internet data needed.",
                heroBgRes = R.color.sw_pastel_amber,
                iconRes = R.drawable.ic_wavey_mascot,
                bullets = listOf(
                    TourBullet(
                        "1",
                        "One Host, Up to 8 Friends",
                        "Create a Room on one phone and invite friends to join by scanning a simple QR code."
                    ),
                    TourBullet(
                        "2",
                        "Stays Under 20 ms Delay",
                        "SyncWave automatically measures delay between phones so beats play together on time."
                    ),
                    TourBullet(
                        "3",
                        "Works With Screen Off",
                        "Music keeps playing smoothly in your pocket until you stop it."
                    )
                )
            ),
            TourSlide(
                eyebrow = "STEP 2 • CONNECT PHONES",
                title = "Easy Ways to Connect",
                summary = "Put phones on the same Wi-Fi or Hotspot, then scan or type the 4-digit code.",
                heroBgRes = R.color.sw_pastel_sky,
                iconRes = R.drawable.ic_qr_scan,
                bullets = listOf(
                    TourBullet(
                        "1",
                        "Phone Hotspot or Same Wi-Fi + QR",
                        "Connect both phones to the same Wi-Fi or one phone's Hotspot, then scan the QR code to join right away."
                    ),
                    TourBullet(
                        "2",
                        "No Router? Use Quick Hotspot",
                        "On Host's Room tab, tap 'Quick Hotspot' and have friends scan the QR code on screen."
                    ),
                    TourBullet(
                        "3",
                        "Type the 4-Digit Room Code",
                        "Prefer typing? Open Join Room on friend phones and enter the 4-digit code shown on Host."
                    )
                )
            ),
            TourSlide(
                eyebrow = "STEP 3 • CHOOSE SOUND",
                title = "Play Phone Songs or Any App Sound",
                summary = "Pick a song saved on your phone, or play live sound from YouTube, Spotify, or Instagram.",
                heroBgRes = R.color.sw_pastel_mint,
                iconRes = R.drawable.ic_music_note,
                bullets = listOf(
                    TourBullet(
                        "1",
                        "Play Any App Sound (Android 10+)",
                        "Tap 'Play Any App Sound' on Home, allow sharing, and play anything in YouTube, Spotify, or Reels."
                    ),
                    TourBullet(
                        "2",
                        "Use Headphones on Host for Live App Sound",
                        "Friends buffer a tiny fraction of a second for smooth sound, so headphones prevent echo on the playing phone."
                    ),
                    TourBullet(
                        "3",
                        "Play Song File (.mp3 / .wav) for Best Sync",
                        "Saved songs load onto every phone beforehand so all speakers play together in tight sync."
                    )
                )
            ),
            TourSlide(
                eyebrow = "STEP 4 • TAKE TURNS",
                title = "Share the DJ Turn Anytime",
                summary = "Any friend in the room can ask to play next, right from the Room or Player tab.",
                heroBgRes = R.color.sw_pastel_lavender,
                iconRes = R.drawable.ic_dj_crown,
                bullets = listOf(
                    TourBullet(
                        "1",
                        "Take Turn Playing",
                        "Friends tap 'Take Turn Playing'. Once Host taps Allow, that phone controls music for everyone."
                    ),
                    TourBullet(
                        "2",
                        "Bluetooth Timing Adjust",
                        "Using Bluetooth headphones? Open 'Bluetooth & Timing Adjust' in Player if anything sounds slightly off."
                    ),
                    TourBullet(
                        "3",
                        "Need Help Anytime?",
                        "Open Profile -> How to Use for clear instructions whenever you need them."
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
        binding.tourScroll.setOnTouchListener { v, event ->
            val handled = gestureDetector.onTouchEvent(event)
            if (event.action == MotionEvent.ACTION_UP && !handled) {
                v.performClick()
            }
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
                isClickable = true
                isFocusable = true
                contentDescription = getString(R.string.tour_badge_fmt, i + 1, slides.size)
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
            .apply {
                if (fromOnboarding) {
                    putBoolean(Constants.PREF_ONBOARDED, true)
                }
            }
            .apply()
        setResult(RESULT_OK)
        finish()
    }
}
