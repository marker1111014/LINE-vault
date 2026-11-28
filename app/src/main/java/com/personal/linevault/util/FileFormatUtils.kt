package com.personal.linevault.util

import android.webkit.MimeTypeMap
import com.personal.linevault.data.model.FileCategory
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32

object FileFormatUtils {

    private val archiveExtensions = setOf("zip", "7z", "rar", "tar", "gz", "tgz", "bz2", "tbz2", "cbz")
    private val documentExtensions = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "pages", "numbers", "key")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
    private val videoExtensions = setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts")
    private val audioExtensions = setOf("mp3", "m4a", "aac", "wav", "ogg", "flac", "opus", "amr")
    private val textExtensions = setOf(
        "txt", "log", "json", "xml", "csv", "tsv", "md", "markdown",
        "html", "htm", "css", "js", "ts", "kt", "java", "py", "c", "cpp",
        "h", "yaml", "yml", "ini", "conf", "properties", "sh", "sql"
    )

    fun getExtension(fileName: String): String {
        val lower = fileName.lowercase(Locale.ROOT)
        if (lower.endsWith(".tar.gz")) return "tar.gz"
        if (lower.endsWith(".tar.bz2")) return "tar.bz2"
        val dot = lower.lastIndexOf('.')
        return if (dot in 1 until lower.length - 1) lower.substring(dot + 1) else ""
    }

    fun classifyExtension(ext: String): FileCategory {
        val normalized = ext.lowercase(Locale.ROOT)
        return when {
            normalized in archiveExtensions -> FileCategory.ARCHIVE
            normalized in documentExtensions -> FileCategory.DOCUMENT
            normalized in imageExtensions -> FileCategory.IMAGE
            normalized in videoExtensions -> FileCategory.VIDEO
            normalized in audioExtensions -> FileCategory.AUDIO
            normalized in textExtensions -> FileCategory.TEXT
            else -> FileCategory.OTHER
        }
    }

    fun isArchive(ext: String): Boolean = ext.lowercase(Locale.ROOT) in archiveExtensions
    fun isImage(ext: String): Boolean = ext.lowercase(Locale.ROOT) in imageExtensions
    fun isVideo(ext: String): Boolean = ext.lowercase(Locale.ROOT) in videoExtensions
    fun isAudio(ext: String): Boolean = ext.lowercase(Locale.ROOT) in audioExtensions
    fun isPdf(ext: String): Boolean = ext.equals("pdf", ignoreCase = true)
    fun isText(ext: String): Boolean = ext.lowercase(Locale.ROOT) in textExtensions

    fun guessMimeType(fileName: String, fallback: String? = null): String {
        val ext = getExtension(fileName)
        return when (ext) {
            "zip" -> "application/zip"
            "7z" -> "application/x-7z-compressed"
            "rar" -> "application/vnd.rar"
            "tar" -> "application/x-tar"
            "gz", "tgz", "tar.gz" -> "application/gzip"
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "txt", "log", "md", "csv", "json", "xml", "kt", "java", "py" -> "text/plain"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic", "heif" -> "image/heic"
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/wav"
            "ogg", "opus" -> "audio/ogg"
            "apk" -> "application/vnd.android.package-archive"
            else -> {
                val fromMap = if (ext.isNotEmpty()) {
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                } else null
                fromMap ?: fallback?.takeIf { it.isNotBlank() && it != "*/*" } ?: "application/octet-stream"
            }
        }
    }

    fun detectExtensionFromMagicBytes(header: ByteArray): String? {
        if (header.size < 4) return null
        fun b(i: Int) = header[i].toInt() and 0xFF

        // ZIP: PK\x03\x04 or PK\x05\x06 (empty zip)
        if (b(0) == 0x50 && b(1) == 0x4B && (b(2) == 0x03 || b(2) == 0x05)) return "zip"
        // PDF: %PDF
        if (b(0) == 0x25 && b(1) == 0x50 && b(2) == 0x44 && b(3) == 0x46) return "pdf"
        // 7Z: 37 7A BC AF 27 1C
        if (header.size >= 6 && b(0) == 0x37 && b(1) == 0x7A && b(2) == 0xBC && b(3) == 0xAF && b(4) == 0x27 && b(5) == 0x1C) return "7z"
        // RAR: Rar!
        if (b(0) == 0x52 && b(1) == 0x61 && b(2) == 0x72 && b(3) == 0x21) return "rar"
        // GZIP: 1F 8B
        if (b(0) == 0x1F && b(1) == 0x8B) return "gz"
        // PNG: 89 50 4E 47
        if (b(0) == 0x89 && b(1) == 0x50 && b(2) == 0x4E && b(3) == 0x47) return "png"
        // JPEG: FF D8 FF
        if (b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF) return "jpg"
        // GIF: GIF8
        if (b(0) == 0x47 && b(1) == 0x49 && b(2) == 0x46 && b(3) == 0x38) return "gif"
        // WEBP: RIFF....WEBP
        if (header.size >= 12 && b(0) == 0x52 && b(1) == 0x49 && b(2) == 0x46 && b(3) == 0x46 &&
            b(8) == 0x57 && b(9) == 0x45 && b(10) == 0x42 && b(11) == 0x50
        ) return "webp"
        // MP4: ....ftyp
        if (header.size >= 8 && b(4) == 0x66 && b(5) == 0x74 && b(6) == 0x79 && b(7) == 0x70) return "mp4"
        // MP3: ID3 or FF FB
        if ((b(0) == 0x49 && b(1) == 0x44 && b(2) == 0x33) || (b(0) == 0xFF && (b(1) and 0xE0) == 0xE0)) return "mp3"
        return null
    }

    fun sanitizeFileName(name: String): String {
        val cleaned = name
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim()
        return cleaned.ifEmpty { "LINE_File_${System.currentTimeMillis()}" }
    }

    fun resolveUniqueFile(dir: File, desiredName: String): File {
        val safeName = sanitizeFileName(desiredName)
        val initial = File(dir, safeName)
        if (!initial.exists()) return initial

        val dotIndex = safeName.lastIndexOf('.')
        val base = if (dotIndex > 0) safeName.substring(0, dotIndex) else safeName
        val ext = if (dotIndex > 0) safeName.substring(dotIndex) else ""

        var counter = 1
        while (true) {
            val candidate = File(dir, "${base}_$counter$ext")
            if (!candidate.exists()) return candidate
            counter++
        }
    }

    fun computeFileCrc32(file: File): Long {
        val crc = CRC32()
        val buffer = ByteArray(16 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                crc.update(buffer, 0, read)
            }
        }
        return crc.value
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 0) return "未知"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatTimestamp(millis: Long): String {
        if (millis <= 0L) return ""
        val sdf = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.TAIWAN)
        return sdf.format(Date(millis))
    }
}
