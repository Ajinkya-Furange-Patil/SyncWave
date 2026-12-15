package com.syncwave.app.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.net.Uri
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import com.syncwave.app.R
import com.syncwave.app.util.Constants
import java.io.File
import java.io.FileOutputStream

object ProfileAvatarHelper {

    const val AVATAR_CORAL = "wavey_coral"
    const val AVATAR_MINT = "wavey_mint"
    const val AVATAR_LAVENDER = "wavey_lavender"
    const val AVATAR_SKY = "wavey_sky"
    const val AVATAR_AMBER = "wavey_amber"
    const val AVATAR_PEACH = "wavey_peach"
    const val AVATAR_GALLERY = "gallery"

    private const val GALLERY_FILE_NAME = "profile_avatar.jpg"

    data class AvatarOption(val id: String, val label: String, val drawableRes: Int)

    val presets = listOf(
        AvatarOption(AVATAR_CORAL, "Coral", R.drawable.ic_avatar_wavey_coral),
        AvatarOption(AVATAR_MINT, "Beats", R.drawable.ic_avatar_wavey_mint),
        AvatarOption(AVATAR_LAVENDER, "DJ", R.drawable.ic_avatar_wavey_lavender),
        AvatarOption(AVATAR_SKY, "Pulse", R.drawable.ic_avatar_wavey_sky),
        AvatarOption(AVATAR_AMBER, "Sunny", R.drawable.ic_avatar_wavey_amber),
        AvatarOption(AVATAR_PEACH, "Peach", R.drawable.ic_avatar_wavey_peach)
    )

    fun getSelectedAvatarId(context: Context): String {
        val prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(Constants.PREF_AVATAR_ID, AVATAR_CORAL) ?: AVATAR_CORAL
    }

    fun setSelectedAvatarId(context: Context, avatarId: String) {
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(Constants.PREF_AVATAR_ID, avatarId)
            .apply()
    }

    fun galleryFile(context: Context): File = File(context.filesDir, GALLERY_FILE_NAME)

    fun saveGalleryPhoto(context: Context, uri: Uri): Boolean {
        return runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return false

            val size = minOf(raw.width, raw.height)
            val left = (raw.width - size) / 2
            val top = (raw.height - size) / 2
            val cropped = Bitmap.createBitmap(raw, left, top, size, size)
            val scaled = Bitmap.createScaledBitmap(cropped, 512, 512, true)
            if (cropped !== raw) cropped.recycle()
            if (raw !== scaled) raw.recycle()

            val dest = galleryFile(context)
            FileOutputStream(dest).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            scaled.recycle()
            true
        }.getOrDefault(false)
    }

    fun bindAvatar(context: Context, imageView: ImageView, avatarId: String = getSelectedAvatarId(context)) {
        applyCircularClip(imageView)
        if (avatarId == AVATAR_GALLERY) {
            val file = galleryFile(context)
            if (file.exists() && file.length() > 0L) {
                val bmp = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                if (bmp != null) {
                    imageView.scaleType = ImageView.ScaleType.CENTER_CROP
                    imageView.setImageBitmap(toCircularBitmap(bmp))
                    return
                }
            }
        }
        val option = presets.firstOrNull { it.id == avatarId } ?: presets.first()
        imageView.scaleType = ImageView.ScaleType.FIT_CENTER
        imageView.setImageResource(option.drawableRes)
    }

    fun applyCircularClip(view: View) {
        view.clipToOutline = true
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setOval(0, 0, v.width, v.height)
            }
        }
    }

    private fun toCircularBitmap(source: Bitmap): Bitmap {
        val size = minOf(source.width, source.height)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, size, size)
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(source, rect, rect, paint)
        return output
    }
}
