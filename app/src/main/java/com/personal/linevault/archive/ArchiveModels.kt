package com.personal.linevault.archive

import java.nio.charset.Charset

enum class ArchiveEncodingOption(val label: String, val charset: Charset?) {
    AUTO("自動偵測", null),
    UTF8("UTF-8", Charsets.UTF_8),
    BIG5("Big5 / MS950", runCatching { Charset.forName("MS950") }.getOrElse { Charset.forName("Big5") }),
    SHIFT_JIS("日文 Shift-JIS", runCatching { Charset.forName("Shift_JIS") }.getOrNull()),
    GBK("簡體 GBK", runCatching { Charset.forName("GBK") }.getOrNull())
}

data class ArchiveEntryItem(
    val fullPath: String,
    val name: String,
    val parentPath: String,
    val isDirectory: Boolean,
    val size: Long,
    val compressedSize: Long,
    val lastModified: Long,
    val isEncrypted: Boolean,
    val extension: String
)

sealed interface ArchiveLoadResult {
    data class Success(
        val entries: List<ArchiveEntryItem>,
        val hasEncryptedEntries: Boolean,
        val activeEncodingLabel: String
    ) : ArchiveLoadResult

    data class PasswordRequired(val message: String) : ArchiveLoadResult
    data class UnsupportedFormat(val message: String) : ArchiveLoadResult
    data class Error(val message: String) : ArchiveLoadResult
}

sealed interface ArchiveExtractResult {
    data class Success(val extractedFiles: List<java.io.File>, val destinationDir: java.io.File) : ArchiveExtractResult
    data class PasswordRequired(val message: String) : ArchiveExtractResult
    data class Error(val message: String) : ArchiveExtractResult
}
