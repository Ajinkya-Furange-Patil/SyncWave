package com.syncwave.app.data

import android.content.Context
import com.syncwave.app.util.Constants
import com.syncwave.app.util.HashUtils
import java.io.File
import java.io.InputStream

class TrackCacheManager(context: Context) {

    private val cacheRoot: File = File(context.cacheDir, Constants.TRACK_CACHE_SUBDIR)

    fun resolveSafeCacheFile(trackUuid: String, mimeTypeOrName: String): File {
        if (!cacheRoot.exists()) {
            cacheRoot.mkdirs()
        }
        val safeUuid = trackUuid.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "track" }
        val ext = when {
            mimeTypeOrName.contains("wav", ignoreCase = true) -> ".wav"
            else -> ".mp3"
        }
        val target = File(cacheRoot, "$safeUuid$ext")
        val canonicalRoot = cacheRoot.canonicalPath
        val canonicalTarget = target.canonicalPath
        require(canonicalTarget.startsWith(canonicalRoot + File.separator)) {
            "Unsafe path outside private cache directory"
        }
        return target
    }

    fun writeAndVerify(
        trackUuid: String,
        mimeTypeOrName: String,
        expectedSha256: String,
        inputStream: InputStream
    ): File? {
        val target = resolveSafeCacheFile(trackUuid, mimeTypeOrName)
        target.outputStream().use { out ->
            inputStream.copyTo(out)
        }
        val actualHash = HashUtils.sha256Hex(target)
        return if (actualHash.equals(expectedSha256, ignoreCase = true)) {
            target
        } else {
            target.delete()
            null
        }
    }

    fun clearAll() {
        if (cacheRoot.exists()) {
            cacheRoot.deleteRecursively()
        }
    }
}
