package com.syncwave.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Looper
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import android.view.View
import android.widget.TextView
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.ui.MemberJoinActivity
import com.syncwave.app.ui.widget.AnimatedCoralWaveView
import com.syncwave.app.ui.widget.AvatarCropView
import com.syncwave.app.ui.widget.WaveyDialogs
import com.syncwave.app.util.AppUpdateChecker
import com.syncwave.app.util.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowDialog

@RunWith(org.robolectric.RobolectricTestRunner::class)
class UiEnhancementsV45Test {

    @Test
    fun `AvatarCropView keeps fixed 1x1 square inside view and transforms pixels cleanly`() {
        val ctx = RuntimeEnvironment.getApplication()
        val cropView = AvatarCropView(ctx)
        cropView.layout(0, 0, 400, 300)

        val rect = cropView.getCropRect()
        assertEquals(rect.width(), rect.height(), 0.5f)
        assertTrue(rect.left > 0f)
        assertTrue(rect.top > 0f)
        assertTrue(rect.right < 400f)
        assertTrue(rect.bottom < 300f)

        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        p.color = Color.RED
        c.drawRect(0f, 0f, 100f, 100f, p)
        p.color = Color.GREEN
        c.drawRect(100f, 0f, 200f, 100f, p)
        p.color = Color.BLUE
        c.drawRect(0f, 100f, 100f, 200f, p)
        p.color = Color.YELLOW
        c.drawRect(100f, 100f, 200f, 200f, p)

        cropView.setImageBitmap(bmp)
        assertEquals(0, cropView.rotationDeg)
        assertFalse(cropView.isFlippedHorizontal)
        assertFalse(cropView.isFlippedVertical)

        cropView.rotateRight()
        assertEquals(90, cropView.rotationDeg)
        cropView.rotateLeft()
        assertEquals(0, cropView.rotationDeg)

        cropView.flipHorizontal()
        assertTrue(cropView.isFlippedHorizontal)
        cropView.flipVertical()
        assertTrue(cropView.isFlippedVertical)

        // Verify matrix maps original top-left (0, 0) to bottom-right (512, 512) after Flip H + Flip V
        val flipMatrix = cropView.computeExportMatrix(512)
        assertNotNull(flipMatrix)
        val mapped = floatArrayOf(0f, 0f)
        flipMatrix!!.mapPoints(mapped)
        assertEquals(512f, mapped[0], 1f)
        assertEquals(512f, mapped[1], 1f)

        // Verify Rotate Right (+90°) maps original top-left (0, 0) to top-right (512, 0)
        cropView.resetTransform()
        cropView.rotateRight()
        val rotMatrix = cropView.computeExportMatrix(512)!!
        val rotPoint = floatArrayOf(0f, 0f)
        rotMatrix.mapPoints(rotPoint)
        assertEquals(512f, rotPoint[0], 1f)
        assertEquals(0f, rotPoint[1], 1f)

        // Verify exportCroppedBitmap outputs exact 512x512 square
        val exported = cropView.exportCroppedBitmap(512)
        assertNotNull(exported)
        assertEquals(512, exported!!.width)
        assertEquals(512, exported.height)

        // Reset restores initial orientation
        cropView.resetTransform()
        assertEquals(0, cropView.rotationDeg)
        assertFalse(cropView.isFlippedHorizontal)
        assertFalse(cropView.isFlippedVertical)
        assertEquals(1f, cropView.zoomScale, 0.01f)
    }

    @Test
    fun `showAvatarCropDialog inflates controls and saves 512x512 bitmap`() {
        val activity = Robolectric.buildActivity(MemberJoinActivity::class.java).setup().get()
        val src = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.MAGENTA)

        var savedBitmap: Bitmap? = null
        val dialog = WaveyDialogs.showAvatarCropDialog(
            context = activity,
            sourceBitmap = src,
            onSave = { savedBitmap = it }
        )
        assertTrue(dialog.isShowing)
        assertNotNull(dialog.findViewById<View>(R.id.avatarCropView))
        dialog.findViewById<View>(R.id.btnCropRotateRight).performClick()
        dialog.findViewById<View>(R.id.btnCropFlipH).performClick()
        dialog.findViewById<View>(R.id.btnCropSave).performClick()

        assertNotNull(savedBitmap)
        assertEquals(512, savedBitmap!!.width)
        assertEquals(512, savedBitmap!!.height)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun `formatReleaseNotes strips asterisks and applies bold, code, bullet and link spans`() {
        val raw = """
            ## What's Changed
            - Added `AvatarCropView` with 3x3 grid
            **Full Changelog**: https://github.com/Ajinkya-Furange-Patil/TaalMesh/compare/v4.3.0...v4.4.0
        """.trimIndent()

        val formatted = AppUpdateChecker.formatReleaseNotes(raw)
        val text = formatted.toString()
        assertFalse("Literal ** should be stripped", text.contains("**"))
        assertFalse("Literal ## should be stripped", text.contains("##"))
        assertFalse("Literal backticks should be stripped", text.contains("`"))
        assertTrue(text.contains("• Added AvatarCropView"))
        assertTrue(text.contains("Full Changelog: https://github.com/"))

        assertTrue(formatted is Spanned)
        val spanned = formatted as Spanned
        val boldSpans = spanned.getSpans(0, spanned.length, StyleSpan::class.java)
            .filter { it.style == Typeface.BOLD }
        assertTrue("Expected bold spans for heading and Full Changelog", boldSpans.size >= 2)
        val boldTexts = boldSpans.map { text.substring(spanned.getSpanStart(it), spanned.getSpanEnd(it)) }
        assertTrue(boldTexts.contains("Full Changelog"))

        val codeSpans = spanned.getSpans(0, spanned.length, TypefaceSpan::class.java)
        assertTrue(codeSpans.isNotEmpty())

        val urlSpans = spanned.getSpans(0, spanned.length, URLSpan::class.java)
        assertTrue(urlSpans.isNotEmpty())
        assertTrue(urlSpans[0].url.contains("compare/v4.3.0...v4.4.0"))
    }

    @Test
    fun `MainShellActivity shows startup update popup with formatted What's New when newer version cached`() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        ShadowDialog.reset()

        val update = AppUpdateChecker.UpdateCheckResult(
            status = AppUpdateChecker.Status.UPDATE_AVAILABLE,
            currentVersion = BuildConfig.VERSION_NAME,
            latestVersion = "v9.9.9",
            downloadUrl = "https://example.com/app-arm64-v8a-release.apk",
            releaseUrl = "https://example.com/releases/tag/v9.9.9",
            releaseNotes = "- Smooth 3x3 avatar cropper\n**Full Changelog**: https://example.com/compare"
        )
        AppUpdateChecker.saveCachedResult(ctx, update)

        Robolectric.buildActivity(MainShellActivity::class.java).setup().get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val shown = ShadowDialog.getLatestDialog()
        assertNotNull("Expected startup update popup dialog", shown)
        assertTrue(shown!!.isShowing)
        assertEquals("Update Available (v9.9.9)", shown.findViewById<TextView>(R.id.tvChoiceTitle).text.toString())
        assertEquals(ctx.getString(R.string.update_later), shown.findViewById<TextView>(R.id.btnChoiceClose).text.toString())

        ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `MemberJoinActivity includes AnimatedCoralWaveView that steps smoothly without errors`() {
        val activity = Robolectric.buildActivity(MemberJoinActivity::class.java).setup().get()
        val waveView = activity.findViewById<AnimatedCoralWaveView>(R.id.animatedJoinWaveView)
        assertNotNull(waveView)
        waveView.layout(0, 0, 1080, 320)

        val bmp = Bitmap.createBitmap(1080, 320, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        waveView.draw(canvas)
        waveView.stepWaves(0.016f, 2_000L)
        waveView.stepWaves(0.016f, 5_000L)
        waveView.draw(canvas)
    }
}
