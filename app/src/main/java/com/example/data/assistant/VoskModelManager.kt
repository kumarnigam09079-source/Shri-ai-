package com.example.data.assistant

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

private const val TAG = "VoskModelManager"

data class VoskModelSpec(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val localePrefix: String,
    val downloadUrl: String,
    val approxSizeMb: Int,
    val folderName: String
)

sealed interface VoskModelInstallState {
    data object NotInstalled : VoskModelInstallState
    data class Downloading(val progressPercent: Int, val downloadedMb: Float, val totalMb: Float) : VoskModelInstallState
    data object Extracting : VoskModelInstallState
    data class Installed(val absolutePath: String, val sizeMb: Float, val fromAssets: Boolean) : VoskModelInstallState
    data class Error(val message: String) : VoskModelInstallState
}

data class InstalledVoskModel(
    val spec: VoskModelSpec,
    val absolutePath: String,
    val sizeMb: Float
)

/**
 * Manages official open-source Apache 2.0 Vosk small offline speech models (no API key required).
 * Supports both manually bundled assets (`app/src/main/assets/<folderName>`) and in-app download
 * into app-private internal storage with Zip-Slip protection.
 */
object VoskModelManager {
    val ENGLISH_IN = VoskModelSpec(
        id = "en-in",
        displayName = "Vosk English (India) Small",
        shortLabel = "EN-IN",
        localePrefix = "en",
        downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip",
        approxSizeMb = 36,
        folderName = "vosk-model-small-en-in-0.4"
    )

    val HINDI = VoskModelSpec(
        id = "hi",
        displayName = "Vosk Hindi Small",
        shortLabel = "HI-IN",
        localePrefix = "hi",
        downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
        approxSizeMb = 42,
        folderName = "vosk-model-small-hi-0.22"
    )

    val ALL_MODELS: List<VoskModelSpec> = listOf(ENGLISH_IN, HINDI)

    private val _modelStates = MutableStateFlow<Map<String, VoskModelInstallState>>(
        ALL_MODELS.associate { it.id to VoskModelInstallState.NotInstalled }
    )
    val modelStates: StateFlow<Map<String, VoskModelInstallState>> = _modelStates.asStateFlow()

    fun getModelSpec(modelId: String): VoskModelSpec? = ALL_MODELS.firstOrNull { it.id == modelId }

    fun getModelsRoot(context: Context): File = File(context.filesDir, "vosk-models")

    fun getModelDir(context: Context, spec: VoskModelSpec): File = File(getModelsRoot(context), spec.id)

    fun refreshStates(context: Context) {
        val next = ALL_MODELS.associate { spec ->
            val current = _modelStates.value[spec.id]
            // Don't clobber active download/extraction progress
            if (current is VoskModelInstallState.Downloading || current is VoskModelInstallState.Extracting) {
                spec.id to current
            } else {
                val installed = findInstalledDir(context, spec)
                if (installed != null) {
                    spec.id to VoskModelInstallState.Installed(
                        absolutePath = installed.absolutePath,
                        sizeMb = directorySizeMb(installed),
                        fromAssets = false
                    )
                } else if (hasBundledAssetModel(context, spec)) {
                    spec.id to VoskModelInstallState.Installed(
                        absolutePath = "asset://${spec.folderName}",
                        sizeMb = spec.approxSizeMb.toFloat(),
                        fromAssets = true
                    )
                } else {
                    spec.id to VoskModelInstallState.NotInstalled
                }
            }
        }
        _modelStates.value = next
    }

    fun findBestInstalledModel(context: Context, localeTag: String): InstalledVoskModel? {
        val preferredOrder = if (localeTag.startsWith("hi", ignoreCase = true)) {
            listOf(HINDI, ENGLISH_IN)
        } else {
            listOf(ENGLISH_IN, HINDI)
        }
        for (spec in preferredOrder) {
            val dir = findInstalledDir(context, spec)
            if (dir != null) {
                return InstalledVoskModel(spec, dir.absolutePath, directorySizeMb(dir))
            }
        }
        return null
    }

    fun ensureBundledAssetExtracted(context: Context, spec: VoskModelSpec): File? {
        findInstalledDir(context, spec)?.let { return it }
        if (!hasBundledAssetModel(context, spec)) return null
        return try {
            val dest = getModelDir(context, spec)
            copyAssetFolder(context, spec.folderName, dest)
            if (isValidVoskModelDir(dest)) {
                refreshStates(context)
                dest
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed extracting bundled asset model ${spec.folderName}", e)
            null
        }
    }

    suspend fun downloadAndInstall(context: Context, modelId: String): Result<InstalledVoskModel> =
        withContext(Dispatchers.IO) {
            val spec = getModelSpec(modelId)
                ?: return@withContext Result.failure(IllegalArgumentException("Unknown model id: $modelId"))

            val appContext = context.applicationContext
            val root = getModelsRoot(appContext).apply { mkdirs() }
            val zipFile = File(root, "${spec.id}.zip.part")
            val tempExtractDir = File(root, "${spec.id}_extracting")
            val finalDir = getModelDir(appContext, spec)

            try {
                updateState(spec.id, VoskModelInstallState.Downloading(0, 0f, spec.approxSizeMb.toFloat()))
                if (zipFile.exists()) zipFile.delete()
                if (tempExtractDir.exists()) tempExtractDir.deleteRecursively()

                val conn = (URL(spec.downloadUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                }

                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw IllegalStateException("Download failed with HTTP $code")
                    }
                    val totalBytes = conn.contentLengthLong.takeIf { it > 0L }
                        ?: (spec.approxSizeMb.toLong() * 1024L * 1024L)
                    var downloaded = 0L
                    var lastReportedPct = -1

                    BufferedInputStream(conn.inputStream).use { input ->
                        FileOutputStream(zipFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReportedPct) {
                                    lastReportedPct = pct
                                    updateState(
                                        spec.id,
                                        VoskModelInstallState.Downloading(
                                            progressPercent = pct,
                                            downloadedMb = downloaded / (1024f * 1024f),
                                            totalMb = totalBytes / (1024f * 1024f)
                                        )
                                    )
                                }
                            }
                            output.flush()
                        }
                    }
                } finally {
                    conn.disconnect()
                }

                updateState(spec.id, VoskModelInstallState.Extracting)
                unzipSafely(zipFile, tempExtractDir)
                zipFile.delete()

                // Vosk zips contain one top-level folder (e.g., vosk-model-small-en-in-0.4/)
                val unpackedRoot = when {
                    isValidVoskModelDir(tempExtractDir) -> tempExtractDir
                    else -> tempExtractDir.listFiles()?.firstOrNull { it.isDirectory && isValidVoskModelDir(it) }
                } ?: throw IllegalStateException("Downloaded archive did not contain a valid Vosk model directory.")

                if (finalDir.exists()) finalDir.deleteRecursively()
                if (!unpackedRoot.renameTo(finalDir)) {
                    unpackedRoot.copyRecursively(finalDir, overwrite = true)
                }
                tempExtractDir.deleteRecursively()

                if (!isValidVoskModelDir(finalDir)) {
                    finalDir.deleteRecursively()
                    throw IllegalStateException("Installed Vosk model failed validation.")
                }

                val installed = InstalledVoskModel(spec, finalDir.absolutePath, directorySizeMb(finalDir))
                updateState(
                    spec.id,
                    VoskModelInstallState.Installed(installed.absolutePath, installed.sizeMb, fromAssets = false)
                )
                HeyShriWakeService.refreshEngineStatus(appContext)
                Result.success(installed)
            } catch (e: Exception) {
                Log.e(TAG, "Failed downloading/installing Vosk model ${spec.id}", e)
                zipFile.delete()
                tempExtractDir.deleteRecursively()
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Model download failed. Check internet and storage space."
                updateState(spec.id, VoskModelInstallState.Error(msg))
                Result.failure(e)
            }
        }

    fun deleteModel(context: Context, modelId: String): Boolean {
        val spec = getModelSpec(modelId) ?: return false
        val dir = getModelDir(context, spec)
        val deleted = if (dir.exists()) dir.deleteRecursively() else true
        updateState(spec.id, VoskModelInstallState.NotInstalled)
        refreshStates(context)
        HeyShriWakeService.refreshEngineStatus(context)
        return deleted
    }

    /**
     * Checks that a directory looks like a real Vosk acoustic model directory.
     */
    fun isValidVoskModelDir(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val hasAm = File(dir, "am").isDirectory || File(dir, "final.mdl").isFile
        val hasConf = File(dir, "conf").isDirectory
        val hasGraph = File(dir, "graph").isDirectory
        return hasAm && hasConf && hasGraph
    }

    /**
     * Safe ZIP extraction with canonical path validation to prevent Zip-Slip traversal attacks.
     */
    fun unzipSafely(zipFile: File, targetDir: File) {
        targetDir.mkdirs()
        val canonicalTarget = targetDir.canonicalPath + File.separator
        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zis ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val entry = zis.nextEntry ?: break
                val outFile = File(targetDir, entry.name)
                val canonicalOut = outFile.canonicalPath
                if (!canonicalOut.startsWith(canonicalTarget) && canonicalOut != targetDir.canonicalPath) {
                    throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val count = zis.read(buffer)
                            if (count == -1) break
                            fos.write(buffer, 0, count)
                        }
                    }
                }
                zis.closeEntry()
            }
        }
    }

    private fun findInstalledDir(context: Context, spec: VoskModelSpec): File? {
        val dir = getModelDir(context, spec)
        return dir.takeIf { isValidVoskModelDir(it) }
    }

    private fun hasBundledAssetModel(context: Context, spec: VoskModelSpec): Boolean {
        return try {
            val entries = context.assets.list(spec.folderName).orEmpty()
            entries.contains("conf") && entries.contains("graph")
        } catch (_: Exception) {
            false
        }
    }

    private fun copyAssetFolder(context: Context, assetPath: String, destDir: File) {
        val assets = context.assets
        val children = assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            destDir.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(destDir).use { output ->
                    input.copyTo(output)
                }
            }
        } else {
            destDir.mkdirs()
            for (child in children) {
                copyAssetFolder(context, "$assetPath/$child", File(destDir, child))
            }
        }
    }

    private fun directorySizeMb(dir: File): Float {
        if (!dir.exists()) return 0f
        val bytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return bytes / (1024f * 1024f)
    }

    private fun updateState(modelId: String, state: VoskModelInstallState) {
        _modelStates.value = _modelStates.value.toMutableMap().apply { put(modelId, state) }
    }
}
