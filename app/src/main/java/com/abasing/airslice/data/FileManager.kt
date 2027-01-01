package com.abasing.airslice.data

import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.Log
import android.webkit.MimeTypeMap
import com.abasing.airslice.domain.model.DirectoryContent
import com.abasing.airslice.domain.model.FileMetadata
import com.abasing.airslice.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.log10
import kotlin.math.pow

@Singleton
class FileManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val directBufferPool: DirectBufferPool,
    private val fileAccessTracker: FileAccessTracker,
    private val settingsRepository: SettingsRepository,
) {

    @Volatile
    var showHiddenFiles: Boolean = false
        private set

    /** Absolute paths guests are allowed to see. Empty = the whole storage root. */
    @Volatile
    private var sharedFolders: Set<String> = emptySet()

    /** Individually shared file paths (Task 4.3) — canonical at use time. */
    @Volatile
    private var sharedFiles: Set<String> = emptySet()

    /** Public top-level directories every Android device defines, used as the
     *  guaranteed root fallback when scoped storage blocks raw directory scans. */
    private val STANDARD_PUBLIC_ROOT_DIRS = arrayOf(
        "DCIM", "Download", "Documents", "Movies", "Music", "Pictures",
        "Recordings", "Alarms", "Audiobooks", "Notifications", "Podcasts",
        "Ringtones", "Android",
    )


    init {
        settingsRepository.getShowHiddenFiles().onEach { showHidden ->
            showHiddenFiles = showHidden
        }.launchIn(CoroutineScope(Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, t -> Log.w("FileManager", "Settings collector failed: ${t.message}") }))
        settingsRepository.getSharedFolders().onEach { folders ->
            sharedFolders = folders
        }.launchIn(CoroutineScope(Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, t -> Log.w("FileManager", "Settings collector failed: ${t.message}") }))
        settingsRepository.getSharedFiles().onEach { files ->
            sharedFiles = files
        }.launchIn(CoroutineScope(Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, t -> Log.w("FileManager", "Settings collector failed: ${t.message}") }))
    }

    /** True when the host restricted sharing to a folder or file selection. */
    fun isShareScopeActive(): Boolean = sharedFolders.isNotEmpty() || sharedFiles.isNotEmpty()

    /**
     * Best-effort resolvability probe for a configured shared folder. Several
     * OEM FUSE builds report exists()/isDirectory() as false for directories
     * that listFiles() answers happily, so the listing is trusted first and the
     * stat calls only back it up.
     */
    private fun probeSharedFolder(dir: File): Boolean {
        return try {
            if (dir.listFiles() != null) return true
            dir.isDirectory && dir.exists()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Per-folder probe state streamed with the listing header, so a guest that
     * still sees nothing can show exactly which shared folder the phone cannot
     * resolve (ok / stat_only / denied) instead of a bare folder count.
     */
    private fun sharedFolderProbeJson(): String {
        if (sharedFolders.isEmpty()) return "[]"
        return sharedFolders.map { path ->
            val dir = try { File(path) } catch (_: Exception) { null }
            val probe = when {
                dir == null -> "invalid"
                try { dir.listFiles() != null } catch (_: Exception) { false } -> "ok"
                try { dir.isDirectory && dir.exists() } catch (_: Exception) { false } -> "stat_only"
                else -> "denied"
            }
            "{\"path\":\"${escapeJson(path)}\",\"probe\":\"$probe\"}"
        }.joinToString(",", "[", "]")
    }

    /** True when [file] sits inside one of the shared folders (or is one
     *  itself), or is an individually shared file (Task 4.3). */
    fun isFileWithinSharedScope(file: File): Boolean {
        if (!isShareScopeActive()) return true
        return try {
            val target = file.canonicalFile
            if (target.path in sharedFiles) return true
            sharedFolders.any { sharedPath ->
                val sharedDir = File(sharedPath).canonicalFile
                target.path == sharedDir.path ||
                    FileAccessBoundary.isWithinRoot(sharedDir.path, target.path)
            }
        } catch (_: Exception) {
            false
        }
    }

    /** True when an individually shared file is NOT already reachable through
     *  one of the shared folders — it needs its own root-listing entry. */
    private fun needsOwnRootEntry(canonicalPath: String): Boolean {
        return sharedFolders.none { sharedPath ->
            try {
                FileAccessBoundary.isWithinRoot(
                    File(sharedPath).canonicalFile.path, canonicalPath
                )
            } catch (_: Exception) {
                false
            }
        }
    }

    /** Raw top-level storage folders for the host-side share picker (scope-agnostic). */
    fun listTopLevelFolders(): List<File> {
        return try {
            val root = File(getDefaultStoragePath())
            (root.listFiles() ?: emptyArray())
                .filter { it.isDirectory && !it.name.startsWith(".") }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Direct subfolders of [path] — the share picker's drill-down level. */
    fun listSubFolders(path: String): List<File> {
        return try {
            val dir = File(path)
            (dir.listFiles() ?: emptyArray())
                .filter { it.isDirectory && !it.name.startsWith(".") }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Folder contents for the share picker's individual-file browser
     * (Task 4.3): directories first for drill-down, then files. Hidden
     * entries stay hidden regardless of the showHiddenFiles preference —
     * the picker selects what guests may see, not what the host browses.
     */
    fun listFolderEntries(path: String): List<File> {
        return try {
            val dir = File(path)
            val entries = (dir.listFiles() ?: emptyArray())
                .filter { !it.name.startsWith(".") }
            entries.sortedWith(
                compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) })
            )
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getDefaultStoragePath(): String {
        return Environment.getExternalStorageDirectory().absolutePath
    }

    fun getDirectoryContent(requestedPath: String? = null): DirectoryContent {
        val rootPath = getDefaultStoragePath()
        val targetPath = if (requestedPath.isNullOrBlank()) rootPath else requestedPath

        val targetDir = File(targetPath)
        val storageGranted = hasFullStorageAccess()

        // File.canRead() lies on several OEM builds (FUSE reports unreadable for
        // directories the app can actually list), so reachability is recorded for
        // diagnostics but NEVER used to skip the actual scan attempt.
        val dirExists = try { targetDir.exists() && targetDir.isDirectory } catch (_: Exception) { false }

        val canonicalRoot = File(rootPath).canonicalFile
        val canonicalTarget = try { targetDir.canonicalFile } catch (_: Exception) { targetDir }
        val isRoot = canonicalTarget.path == canonicalRoot.path

        val itemsList = mutableListOf<FileMetadata>()

        // 1. Direct filesystem scan — attempted unconditionally, because a failed
        //    canRead()/exists() check is a known liar while listFiles() succeeds.
        val rawListing = try { targetDir.listFiles() } catch (_: Exception) { null }
        if (rawListing != null) {
            val files: List<File> = if (showHiddenFiles) {
                rawListing.toList()
            } else {
                rawListing.filter { !it.name.startsWith(".") }
            }
            itemsList.addAll(files.map { buildFileMetadata(it) })
        }
        val scanDenied = rawListing == null

        // 2. MediaStore reconstruction when the direct scan was denied outright or
        //    scanned as empty.
        var usedMediaStore = false
        if (itemsList.isEmpty()) {
            val mediaItems = listViaMediaStore(targetDir)
            usedMediaStore = mediaItems.isNotEmpty()
            itemsList.addAll(mediaItems)
        }

        // 2b. Standard-directory probe for the "granted but FUSE still denies the
        //    scan" OEM quirk: permission reports fine, raw listFiles() returns null
        //    or an empty array, and MediaStore answers nothing. Probing the known
        //    public directories directly (exists() is a separate FUSE op that
        //    often still succeeds) rescues the listing without user action.
        var usedStandardProbe = false
        if (itemsList.isEmpty() && storageGranted) {
            for (name in STANDARD_PUBLIC_ROOT_DIRS) {
                val dir = File(targetDir, name)
                if (dir.isDirectory && dir.exists()) itemsList.add(buildFileMetadata(dir))
            }
            usedStandardProbe = itemsList.isNotEmpty()
        }

        // 3. Last-resort root fallback: a real phone's storage root is NEVER empty.
        //    If the direct scan, MediaStore and everything else came back empty
        //    (scoped-storage denials, OEM FUSE quirks, USB-tethering profiles),
        //    probe the standard public top-level directories so the guest always
        //    lands on a browsable home instead of a dead "This folder is empty" wall.
        var usedRootFallback = false
        if (itemsList.isEmpty() && isRoot) {
            for (name in STANDARD_PUBLIC_ROOT_DIRS) {
                val dir = File(targetDir, name)
                if (dir.exists()) itemsList.add(buildFileMetadata(dir))
            }
            usedRootFallback = itemsList.isNotEmpty()
        }

        // 4. Diagnostic before scope filtering: what produced (or failed to
        //    produce) the raw listing.
        val diagnostic = when {
            !dirExists -> "unreachable"
            usedMediaStore -> "media_backed"
            usedStandardProbe -> "std_probe"
            usedRootFallback -> "root_fallback"
            scanDenied && itemsList.isEmpty() -> "scan_denied"
            itemsList.isEmpty() -> "empty"
            else -> "ok"
        }
        // A root listing that is still empty after every fallback is always a
        // permission/scan failure, never a genuinely empty phone — a real device
        // always has DCIM/Download/Android. Flag it so the guest sees the
        // self-healing explainer instead of a bare dead end.
        var limited = scanDenied ||
            (isRoot && itemsList.isEmpty()) ||
            (!storageGranted && itemsList.isNotEmpty() && diagnostic != "ok")

        // 5. Restricted sharing: at the storage root guests see ONLY the folders
        //    the host picked; deeper paths are already guarded by resolveSharedFile.
        //    The probe trusts listFiles() over the stat calls some OEM FUSE builds
        //    lie about, and gives MediaStore one last chance before declaring a
        //    configured folder missing — otherwise a Samsung quirk blanks the home
        //    screen even though every folder is fine on the device itself.
        if (isRoot && isShareScopeActive()) {
            val scopedItems = mutableListOf<FileMetadata>()
            for (path in sharedFolders) {
                val dir = try { File(path) } catch (_: Exception) { continue }
                // A metadata stat failure (FUSE hiccup) must never zero the whole
                // scoped listing — fall back to a minimal directory entry built
                // from the path itself, which the guest can still open.
                try {
                    if (probeSharedFolder(dir)) scopedItems.add(buildFileMetadata(dir))
                } catch (e: Exception) {
                    Log.w(TAG, "Scoped folder metadata failed for '$path'; using minimal entry: ${e.message}")
                    scopedItems.add(minimalDirectoryMetadata(path))
                }
            }
            if (scopedItems.isEmpty()) {
                for (path in sharedFolders) {
                    val dir = try { File(path) } catch (_: Exception) { continue }
                    if (listViaMediaStore(dir).isNotEmpty()) scopedItems.add(buildFileMetadata(dir))
                }
            }
            // Individually shared files (Task 4.3): files exposed without their
            // folder appear directly in the root listing so guests can reach
            // them. Files already inside a shared folder are skipped — the
            // folder itself is the way in, duplicating them here would show
            // the same content twice.
            for (path in sharedFiles) {
                val file = try { File(path).canonicalFile } catch (_: Exception) { continue }
                try {
                    if (file.exists() && file.isFile && needsOwnRootEntry(file.path)) {
                        scopedItems.add(buildFileMetadata(file))
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Shared file metadata failed for '$path': ${e.message}")
                }
            }
            itemsList.clear()
            itemsList.addAll(scopedItems)
            // Every configured shared folder is gone/unreadable — the honest
            // answer is the explainer, never a bare "empty" wall.
            limited = scopedItems.isEmpty()
        }

        // A root listing can never honestly be "fine but empty" — a real phone
        // always has content. Any zero-item root answer is a failed scan no
        // matter what the probes claimed, so it always carries the explainer
        // state instead of a bare dead end.
        if (isRoot && itemsList.isEmpty() && !limited) {
            limited = true
        }

        // Final diagnostic after scope filtering.
        val finalDiagnostic = when {
            isRoot && isShareScopeActive() && itemsList.isEmpty() -> "scope_invalid"
            isRoot && isShareScopeActive() -> "scope_ok"
            else -> diagnostic
        }

        val parentPath = if (!isRoot && canonicalTarget.parentFile != null) {
            canonicalTarget.parentFile?.absolutePath
        } else {
            null
        }

        // Default Sort: Directories first, then files alphabetically
        itemsList.sortWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))

        return DirectoryContent(
            currentPath = targetDir.absolutePath,
            parentPath = parentPath,
            folderName = if (isRoot) "Internal" else targetDir.name.ifEmpty { "Storage" },
            totalItems = itemsList.size,
            items = itemsList,
            permissionLimited = limited,
            diagnostic = finalDiagnostic,
            storageAccessGranted = storageGranted,
            sharedFolderCount = sharedFolders.size,
        )
    }

    /**
     * Scoped-storage fallback: when the direct filesystem scan is denied, the
     * MediaStore index still knows the media files the app holds read
     * permissions for. Reconstructs a partial, honest listing so guests can
     * keep browsing instead of hitting an empty wall.
     */
    private fun listViaMediaStore(targetDir: File): List<FileMetadata> {
        return try {
            val rootPath = getDefaultStoragePath()
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Files.getContentUri("external")
            }
            val projection = arrayOf(MediaStore.Files.FileColumns.DATA)
            val items = mutableListOf<FileMetadata>()
            val targetPrefix = targetDir.absolutePath.trimEnd('/')

            context.contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
                val dataIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                if (dataIdx < 0) return emptyList()
                val seenTopDirs = mutableSetOf<String>()
                while (cursor.moveToNext()) {
                    val dataPath = cursor.getString(dataIdx) ?: continue
                    if (!dataPath.startsWith(targetPrefix)) continue
                    if (dataPath.length <= targetPrefix.length + 1) continue

                    val remainder = dataPath.substring(targetPrefix.length + 1)
                    if (targetDir.absolutePath.trimEnd('/') == rootPath.trimEnd('/')) {
                        // Root listing: surface the top-level folders MediaStore knows.
                        val topDir = remainder.substringBefore('/')
                        if (topDir.isNotEmpty() && seenTopDirs.add(topDir)) {
                            items.add(buildFileMetadata(File(targetDir, topDir)))
                        }
                    } else if (!remainder.contains('/')) {
                        val file = File(dataPath)
                        if (file.exists()) items.add(buildFileMetadata(file))
                    }
                    if (items.size >= 2000) break
                }
            }
            items.sortWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
            items
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** All-Files-Access on R+, or the legacy runtime read permission below R. */
    fun hasFullStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    /** Builds the shared metadata snapshot for one file, used by listing and search. */
    fun buildFileMetadata(file: File): FileMetadata {
        val isDir = file.isDirectory
        val size = if (isDir) 0L else file.length()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val ext = file.extension.lowercase(Locale.ROOT)

        val accessedMillis = fileAccessTracker.getLastAccess(file.absolutePath) ?: file.lastModified()
        val mimeType = getMimeType(file)

        return FileMetadata(
            name = file.name,
            path = file.absolutePath,
            isDirectory = isDir,
            sizeBytes = size,
            formattedSize = if (isDir) "Folder" else formatFileSize(size),
            lastModified = file.lastModified(),
            formattedDate = dateFormat.format(Date(file.lastModified())),
            lastAccessedMillis = accessedMillis,
            formattedAccessDate = dateFormat.format(Date(accessedMillis)),
            mimeType = mimeType,
            isMediaImage = isImageExtension(ext) || mimeType.startsWith("image/"),
            isMediaVideo = isVideoExtension(ext) || mimeType.startsWith("video/"),
        )
    }

    fun formatFileSize(size: Long, addSpace: Boolean = true): String {
        if (size <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(size.toDouble()) / log10(1024.0)).toInt()
        val space = if (addSpace) " " else ""
        return DecimalFormat("#,##0.#").format(size / 1024.0.pow(digitGroups.toDouble())) + space + units[digitGroups]
    }

    fun toJson(directoryContent: DirectoryContent): String {
        val sb = StringBuilder()
        sb.append("{")
        sb.append("\"currentPath\":\"").append(escapeJson(directoryContent.currentPath)).append("\",")
        sb.append("\"parentPath\":").append(if (directoryContent.parentPath != null) "\"${escapeJson(directoryContent.parentPath)}\"" else "null").append(",")
        sb.append("\"folderName\":\"").append(escapeJson(directoryContent.folderName)).append("\",")
        sb.append("\"totalItems\":").append(directoryContent.totalItems).append(",")
        sb.append("\"items\":[")

        for (i in directoryContent.items.indices) {
            sb.append(itemToJson(directoryContent.items[i]))
            if (i < directoryContent.items.size - 1) {
                sb.append(",")
            }
        }
        sb.append("]")
        sb.append("}")
        return sb.toString()
    }

    /** First NDJSON line of a streamed folder listing: folder context without items. */
    fun directoryHeaderJson(directoryContent: DirectoryContent): String {
        val sb = StringBuilder()
        sb.append("{\"header\":true,")
        sb.append("\"currentPath\":\"").append(escapeJson(directoryContent.currentPath)).append("\",")
        sb.append("\"parentPath\":").append(if (directoryContent.parentPath != null) "\"${escapeJson(directoryContent.parentPath)}\"" else "null").append(",")
        sb.append("\"folderName\":\"").append(escapeJson(directoryContent.folderName)).append("\",")
        sb.append("\"totalItems\":").append(directoryContent.totalItems).append(",")
        sb.append("\"permissionLimited\":").append(directoryContent.permissionLimited).append(",")
        sb.append("\"diagnostic\":\"").append(directoryContent.diagnostic).append("\",")
        sb.append("\"storageAccessGranted\":").append(directoryContent.storageAccessGranted).append(",")
        sb.append("\"sharedFolderCount\":").append(directoryContent.sharedFolderCount).append(",")
        // Host identity + scan self-check so the guest can display WHY a listing
        // came back empty instead of a bare "This folder is empty" wall.
        sb.append("\"deviceName\":\"").append(escapeJson(android.os.Build.MODEL ?: "Android")).append("\",")
        sb.append("\"hostScanHealthy\":").append(directoryContent.totalItems > 0 || !directoryContent.permissionLimited)
        if (directoryContent.sharedFolderCount > 0) {
            sb.append(",\"sharedFolderProbes\":").append(sharedFolderProbeJson())
        }
        sb.append("}")
        return sb.toString()
    }

    /** One NDJSON item line; [dirPath] marks the containing folder for search results. */
    fun itemToJson(item: FileMetadata, dirPath: String? = null): String {
        val sb = StringBuilder()
        sb.append("{")
        sb.append("\"name\":\"").append(escapeJson(item.name)).append("\",")
        sb.append("\"path\":\"").append(escapeJson(item.path)).append("\",")
        sb.append("\"isDirectory\":").append(item.isDirectory).append(",")
        sb.append("\"sizeBytes\":").append(item.sizeBytes).append(",")
        sb.append("\"formattedSize\":\"").append(escapeJson(item.formattedSize)).append("\",")
        sb.append("\"lastModified\":").append(item.lastModified).append(",")
        sb.append("\"formattedDate\":\"").append(escapeJson(item.formattedDate)).append("\",")
        sb.append("\"lastAccessedMillis\":").append(item.lastAccessedMillis).append(",")
        sb.append("\"formattedAccessDate\":\"").append(escapeJson(item.formattedAccessDate)).append("\",")
        sb.append("\"mimeType\":\"").append(escapeJson(item.mimeType)).append("\",")
        sb.append("\"isMediaImage\":").append(item.isMediaImage).append(",")
        sb.append("\"isMediaVideo\":").append(item.isMediaVideo)
        if (dirPath != null) {
            sb.append(",\"dirPath\":\"").append(escapeJson(dirPath)).append("\"")
        }
        sb.append("}")
        return sb.toString()
    }

    fun escapeJson(str: String): String {
        return str.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\b", "\\b")
            .replace("\u000C", "\\f")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    }

    /**
     * Breadth-first recursive search across the shared storage subtree, reported
     * through [onMatch] as soon as each match is found so the HTTP layer can stream
     * results to the guest while the scan is still running. Folders match by name
     * only when no media type filter narrows the search to files.
     */
    fun searchStorage(
        startDir: File,
        query: String?,
        mediaType: String?,
        limits: StorageSearchLimits = StorageSearchLimits(),
        onMatch: (File, File) -> Unit
    ): StorageSearchSummary {
        val normalizedQuery = query?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        val wantedType = mediaType?.lowercase(Locale.ROOT)?.takeIf { it in setOf("video", "photo", "audio") }

        val queue = ArrayDeque<Pair<File, Int>>()
        queue.addLast(startDir to 0)

        var scannedDirectories = 0
        var matched = 0

        while (queue.isNotEmpty() && scannedDirectories < limits.maxDirectories && matched < limits.maxMatches) {
            val (dir, depth) = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            scannedDirectories++

            for (file in children) {
                if (!file.canRead()) continue
                if (!showHiddenFiles && file.name.startsWith(".")) continue

                if (file.isDirectory) {
                    if (wantedType == null && normalizedQuery != null &&
                        file.name.lowercase(Locale.ROOT).contains(normalizedQuery)
                    ) {
                        matched++
                        onMatch(file, dir)
                        if (matched >= limits.maxMatches) break
                    }
                    if (depth < limits.maxDepth) queue.addLast(file to depth + 1)
                } else {
                    val typeOk = wantedType == null || matchesMediaType(file, wantedType)
                    val nameOk = normalizedQuery == null || file.name.lowercase(Locale.ROOT).contains(normalizedQuery)
                    if (typeOk && nameOk) {
                        matched++
                        onMatch(file, dir)
                        if (matched >= limits.maxMatches) break
                    }
                }
            }
        }

        return StorageSearchSummary(scannedDirectories = scannedDirectories, matchedFiles = matched)
    }

    private fun matchesMediaType(file: File, mediaType: String): Boolean {
        val ext = file.extension.lowercase(Locale.ROOT)
        return when (mediaType) {
            "video" -> isVideoExtension(ext) || getMimeType(file).startsWith("video/")
            "photo" -> isImageExtension(ext) || getMimeType(file).startsWith("image/")
            "audio" -> ext in AUDIO_EXTENSIONS || getMimeType(file).startsWith("audio/")
            else -> true
        }
    }

    data class StorageSearchLimits(
        val maxDepth: Int = 10,
        val maxDirectories: Int = 4000,
        val maxMatches: Int = 500,
    )

    data class StorageSearchSummary(
        val scannedDirectories: Int,
        val matchedFiles: Int,
    )

    /** Minimal directory metadata built from the path alone — the fallback when
     *  even the stat calls misbehave on an OEM FUSE build. The guest can still
     *  see and open the folder. */
    private fun minimalDirectoryMetadata(path: String): FileMetadata {
        val name = path.trimEnd('/').substringAfterLast('/').ifEmpty { path }
        return FileMetadata(
            name = name,
            path = path,
            isDirectory = true,
            sizeBytes = 0L,
            formattedSize = "Folder",
            lastModified = 0L,
            formattedDate = "",
            lastAccessedMillis = 0L,
            formattedAccessDate = "",
            mimeType = "folder",
            isMediaImage = false,
            isMediaVideo = false,
        )
    }

    companion object {
        private const val TAG = "FileManager"
        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "wav", "m4a", "aac", "flac", "ogg", "oga", "opus", "wma", "amr", "mid", "midi"
        )
    }

    fun getStorageStatsJson(): String {
        return try {
            val path = Environment.getExternalStorageDirectory().absolutePath
            val stat = StatFs(path)

            val blockSize = stat.blockSizeLong
            val totalBlocks = stat.blockCountLong
            val availableBlocks = stat.availableBlocksLong

            val totalBytes = totalBlocks * blockSize
            val freeBytes = availableBlocks * blockSize
            val usedBytes = totalBytes - freeBytes

            val usedPercent = if (totalBytes > 0) ((usedBytes.toDouble() / totalBytes) * 100).toInt() else 0

            val formattedFree = formatFileSize(freeBytes, addSpace = false)
            val formattedTotal = formatFileSize(totalBytes, addSpace = false)
            val formattedUsed = formatFileSize(usedBytes, addSpace = false)

            """
            {
                "totalBytes": $totalBytes,
                "freeBytes": $freeBytes,
                "usedBytes": $usedBytes,
                "formattedFree": "$formattedFree",
                "formattedTotal": "$formattedTotal",
                "formattedUsed": "$formattedUsed",
                "usedPercentage": $usedPercent
            }
            """.trimIndent()
        } catch (_: Exception) {
            """
            {
                "totalBytes": 0,
                "freeBytes": 0,
                "usedBytes": 0,
                "formattedFree": "N/A",
                "formattedTotal": "N/A",
                "formattedUsed": "N/A",
                "usedPercentage": 0
            }
            """.trimIndent()
        }
    }

    /**
     * Resolves a guest-requested path for LISTING endpoints (folder browse, search).
     * A null or blank request resolves to the storage root itself, and the root
     * always resolves even when a share scope is active — its listing then only
     * exposes the shared folders. Without this, clicking the "Internal Storage"
     * breadcrumb while scoped sharing is on would 403 and strand the guest.
     * File-serving endpoints use [resolveSharedFile], which stays strict.
     */
    fun resolveWithinStorageRoot(requestedPath: String?): File? {
        return try {
            val rootDir = File(getDefaultStoragePath()).canonicalFile
            if (requestedPath.isNullOrBlank()) return rootDir
            val target = File(requestedPath).canonicalFile
            if (target.path == rootDir.path) return target
            resolveSharedFile(requestedPath)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Canonical boundary check shared by every file-serving endpoint:
     * the target must exist, be readable, and stay inside shared storage.
     */
    fun resolveSharedFile(requestedPath: String): File? {
        return try {
            val target = File(requestedPath).canonicalFile
            val rootDir = File(getDefaultStoragePath()).canonicalFile
            val readable = target.canRead() && FileAccessBoundary.isWithinRoot(rootDir.path, target.path)
            if (readable && isFileWithinSharedScope(target)) target else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Validates input path strings against the shared storage root to prevent
     * path-traversal attacks (`..`).
     */
    fun validateAndResolvePaths(inputPaths: List<String>): List<File> {
        return inputPaths.mapNotNull { p ->
            if (p.isBlank()) null else resolveSharedFile(p)
        }
    }

    /**
     * Streams single or multiple files/folders into network socket as `.zip` archive
     * using `ZipOutputStream` with zero-allocation pooled 512 KB buffers.
     */
    fun streamPathsAsZip(targets: List<File>, outputStream: OutputStream) {
        if (targets.isEmpty()) return

        val bufferedOut = BufferedOutputStream(outputStream, 512 * 1024)
        val zipOut = ZipOutputStream(bufferedOut)

        try {
            if (targets.size == 1 && targets[0].isDirectory) {
                val singleDir = targets[0]
                val rootUri = File(singleDir.absolutePath + "/").toURI()
                compressFolderToZip(rootUri, singleDir, zipOut)
            } else {
                val commonParent = findCommonParentDirectory(targets)
                val rootUri = File(commonParent.absolutePath + "/").toURI()
                for (target in targets) {
                    if (target.isDirectory) {
                        compressFolderToZip(rootUri, target, zipOut)
                    } else {
                        compressSingleFileToZip(rootUri, target, zipOut)
                    }
                }
            }
            zipOut.finish()
            zipOut.flush()
            bufferedOut.flush()
        } catch (_: Exception) {
            // Handle client disconnect gracefully
        }
    }

    fun streamDirectoryAsZip(dirPath: String, outputStream: OutputStream) {
        val targetDir = File(dirPath)
        if (!targetDir.exists() || !targetDir.isDirectory) return
        streamPathsAsZip(listOf(targetDir), outputStream)
    }

    private fun compressFolderToZip(rootUri: java.net.URI, currentDir: File, zipOut: ZipOutputStream) {
        val files = currentDir.listFiles() ?: return

        for (file in files) {
            if (!file.canRead()) continue
            if (file.isDirectory) {
                compressFolderToZip(rootUri, file, zipOut)
            } else {
                compressSingleFileToZip(rootUri, file, zipOut)
            }
        }
    }

    private fun compressSingleFileToZip(rootUri: java.net.URI, file: File, zipOut: ZipOutputStream) {
        if (!file.exists() || !file.canRead() || file.isDirectory) return

        val relativePath = rootUri.relativize(file.toURI()).path
        val zipEntry = ZipEntry(relativePath.ifEmpty { file.name })

        val ext = file.extension.lowercase(Locale.ROOT)
        val isAlreadyCompressed = isUncompressibleExtension(ext)

        if (isAlreadyCompressed) {
            zipOut.setLevel(Deflater.NO_COMPRESSION)
        } else {
            zipOut.setLevel(Deflater.BEST_SPEED)
        }

        try {
            zipOut.putNextEntry(zipEntry)
            FileInputStream(file).use { fis ->
                directBufferPool.useByteArray { tempArray ->
                    var bytesRead: Int
                    while (fis.read(tempArray).also { bytesRead = it } != -1) {
                        zipOut.write(tempArray, 0, bytesRead)
                    }
                }
            }
            zipOut.closeEntry()
        } catch (_: Exception) {
            // Handle client disconnects
        }
    }

    private fun findCommonParentDirectory(files: List<File>): File {
        if (files.isEmpty()) return File(getDefaultStoragePath())
        var parent = files[0].parentFile ?: File(getDefaultStoragePath())
        while (parent.parentFile != null) {
            if (files.all { it.absolutePath.startsWith(parent.absolutePath) }) {
                return parent
            }
            parent = parent.parentFile ?: break
        }
        return File(getDefaultStoragePath())
    }

    private fun isUncompressibleExtension(ext: String): Boolean {
        return ext in setOf(
            "mp4", "mkv", "webm", "avi", "mov", "3gp", "ts",
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "svg", "ico", "tiff", "tif", "dng",
            "mp3", "aac", "m4a", "flac", "ogg",
            "zip", "rar", "7z", "tar", "gz", "apk",
        )
    }

    fun getFileInputStream(filePath: String): Pair<InputStream, Long>? {
        val file = File(filePath)
        if (!file.exists() || !file.isFile || !file.canRead()) return null
        return try {
            Pair(FileInputStream(file), file.length())
        } catch (_: Exception) {
            null
        }
    }

    fun getMimeType(file: File): String {
        if (file.isDirectory) return "folder"
        val extension = file.extension.lowercase(Locale.ROOT)
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
        if (type != null) return type

        return when (extension) {
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "3gp" -> "video/3gpp"
            "ts" -> "video/mp2t"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "heic", "heif" -> "image/heic"
            "svg" -> "image/svg+xml"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg" -> "audio/ogg"
            "flac" -> "audio/flac"
            "pdf" -> "application/pdf"
            "txt", "log" -> "text/plain; charset=UTF-8"
            "md" -> "text/markdown; charset=UTF-8"
            "json" -> "application/json; charset=UTF-8"
            "html", "htm" -> "text/html; charset=UTF-8"
            "css" -> "text/css"
            "js" -> "application/javascript"
            // Subtitle sidecars served through /api/view: ArtPlayer reads them
            // as text and ExoPlayer gets the declared type from the MediaItem
            "srt" -> "application/x-subrip"
            "vtt" -> "text/vtt; charset=UTF-8"
            "ass", "ssa" -> "text/x-ssa; charset=UTF-8"
            else -> "application/octet-stream"
        }
    }

    private fun isImageExtension(ext: String): Boolean {
        return ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "svg", "ico", "tiff", "tif", "dng")
    }

    private fun isVideoExtension(ext: String): Boolean {
        return ext in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "ts")
    }
}
