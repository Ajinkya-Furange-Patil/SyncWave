package com.syncwave.app.mesh

import android.content.Context
import android.os.Build
import com.syncwave.app.BuildConfig
import com.syncwave.app.util.Constants
import com.syncwave.app.util.HashUtils
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

/**
 * Resolves, extracts, and verifies APK binaries for zero-internet local sharing over `:45457/get`.
 *
 * Keeps default release builds under 5 MB & F-Droid reproducible by serving the Host's signed
 * installed APK directly (`applicationInfo.sourceDir`) when no companion/universal APKs were
 * bundled in `assets/apks/` or cached in `filesDir/syncwave_apks/`.
 */
object ApkShareManager {

    const val ASSET_APK_DIR = "apks"
    const val LOCAL_APK_CACHE_DIR = "syncwave_apks"
    private val KNOWN_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

    data class ApkCandidate(
        val file: File,
        val abiLabel: String,
        val sizeBytes: Long,
        val sha256: String,
        val sourceKind: String,
        val supportedAbis: Set<String>
    ) {
        val isUniversal: Boolean
            get() = supportedAbis.size >= 2 || abiLabel.equals("universal", ignoreCase = true)

        val sizeMbLabel: String
            get() = String.format(java.util.Locale.US, "%.2f MB", sizeBytes / (1024.0 * 1024.0))

        val shortSha256: String
            get() = if (sha256.length >= 12) sha256.substring(0, 12) else sha256
    }

    private data class CachedDigest(val key: String, val sha256: String, val abis: Set<String>)

    private val digestCache = ConcurrentHashMap<String, CachedDigest>()

    /**
     * Extracts any optional APKs staged under `assets/apks/` into app internal storage once per app
     * version so `:45457/get` can serve zero-copy File streams directly.
     */
    fun extractBundledApksIfNeeded(context: Context): List<File> {
        val assetNames = runCatching { context.assets.list(ASSET_APK_DIR)?.toList().orEmpty() }
            .getOrDefault(emptyList())
            .filter { it.endsWith(".apk", ignoreCase = true) }
        if (assetNames.isEmpty()) return emptyList()

        val targetDir = File(context.filesDir, LOCAL_APK_CACHE_DIR).apply { mkdirs() }
        val prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val extractedVer = prefs.getInt(Constants.PREF_APKS_EXTRACTED_VERSION, -1)
        val extracted = mutableListOf<File>()

        assetNames.forEach { name ->
            val outFile = File(targetDir, name)
            if (!outFile.exists() || extractedVer != BuildConfig.VERSION_CODE) {
                runCatching {
                    context.assets.open("$ASSET_APK_DIR/$name").use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output, bufferSize = 32 * 1024) }
                    }
                }
            }
            if (outFile.isFile && outFile.length() > 0L) {
                digestCache.remove(outFile.absolutePath)
                extracted.add(outFile)
            }
        }
        prefs.edit().putInt(Constants.PREF_APKS_EXTRACTED_VERSION, BuildConfig.VERSION_CODE).apply()
        return extracted
    }

    fun detectRequestedAbi(explicitAbi: String?, userAgent: String?): String {
        val cleanExplicit = explicitAbi?.trim()?.lowercase().orEmpty()
        when {
            cleanExplicit.contains("arm64") || cleanExplicit.contains("aarch64") -> return "arm64-v8a"
            cleanExplicit.contains("armeabi") || cleanExplicit.contains("arm32") || cleanExplicit == "armv7" -> return "armeabi-v7a"
            cleanExplicit.contains("x86_64") || cleanExplicit.contains("amd64") -> return "x86_64"
            cleanExplicit == "x86" -> return "x86"
            cleanExplicit == "universal" -> return "universal"
        }
        val ua = userAgent.orEmpty().lowercase()
        return when {
            ua.contains("x86_64") || ua.contains("amd64") -> "x86_64"
            ua.contains("aarch64") || ua.contains("arm64") || ua.contains("armv8") -> "arm64-v8a"
            ua.contains("armeabi") || ua.contains("armv7") || ua.contains("armhf") -> "armeabi-v7a"
            else -> "universal"
        }
    }

    fun resolveApkCandidate(
        context: Context,
        explicitAbi: String? = null,
        userAgent: String? = null
    ): ApkCandidate? {
        val requestedAbi = detectRequestedAbi(explicitAbi, userAgent)
        val cacheDir = File(context.filesDir, LOCAL_APK_CACHE_DIR)
        val cachedFiles = cacheDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".apk", ignoreCase = true) && it.length() > 0L }
            .orEmpty()

        val candidates = mutableListOf<ApkCandidate>()
        cachedFiles.forEach { file ->
            resolveApkFromFile(file, sourceKind = "CACHED_ASSET")?.let { candidates.add(it) }
        }

        val installedPath = context.applicationInfo?.sourceDir
        if (!installedPath.isNullOrBlank()) {
            val baseApk = File(installedPath)
            if (baseApk.isFile && baseApk.length() > 0L) {
                resolveApkFromFile(baseApk, sourceKind = "INSTALLED_HOST_APK")?.let { candidates.add(it) }
            }
        }
        if (candidates.isEmpty()) return null

        // Priority: (1) Exact ABI-specific APK matching friend device -> (2) Universal APK -> (3) Any installed/available APK
        return candidates.firstOrNull { cand ->
            requestedAbi != "universal" && cand.supportedAbis.size == 1 && cand.supportedAbis.contains(requestedAbi)
        } ?: candidates.firstOrNull { cand ->
            cand.isUniversal || cand.supportedAbis.contains(requestedAbi)
        } ?: candidates.first()
    }

    fun resolveApkFromFile(file: File, sourceKind: String = "INSTALLED_HOST_APK"): ApkCandidate? {
        if (!file.isFile || !file.canRead() || file.length() <= 0L) return null
        val path = file.absolutePath
        val stamp = "${file.length()}|${file.lastModified()}"
        val cached = digestCache[path]?.takeIf { it.key == stamp }
        val sha256: String
        val abis: Set<String>
        if (cached != null) {
            sha256 = cached.sha256
            abis = cached.abis
        } else {
            sha256 = HashUtils.sha256Hex(file)
            abis = inspectApkAbis(file)
            digestCache[path] = CachedDigest(stamp, sha256, abis)
        }

        val abiLabel = when {
            abis.size >= 2 -> "universal"
            abis.size == 1 -> abis.first()
            Build.SUPPORTED_ABIS.isNotEmpty() -> Build.SUPPORTED_ABIS.first()
            else -> "universal"
        }
        return ApkCandidate(
            file = file,
            abiLabel = abiLabel,
            sizeBytes = file.length(),
            sha256 = sha256,
            sourceKind = sourceKind,
            supportedAbis = abis
        )
    }

    fun inspectApkAbis(apkFile: File): Set<String> {
        val found = LinkedHashSet<String>()
        runCatching {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.startsWith("lib/")) {
                        val parts = name.split('/')
                        val abi = parts.getOrNull(1)
                        if (abi != null && KNOWN_ABIS.contains(abi)) {
                            found.add(abi)
                        }
                    }
                }
            }
        }
        return found
    }

    fun isAbiCompatible(candidate: ApkCandidate, requestedAbi: String): Boolean {
        if (requestedAbi == "universal" || candidate.isUniversal) return true
        if (candidate.supportedAbis.isEmpty()) return true
        return candidate.supportedAbis.contains(requestedAbi)
    }
}
