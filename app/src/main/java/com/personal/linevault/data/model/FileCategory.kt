package com.personal.linevault.data.model

enum class FileCategory(val label: String) {
    ALL("全部"),
    ARCHIVE("壓縮檔"),
    DOCUMENT("文件/PDF"),
    IMAGE("圖片"),
    VIDEO("影片"),
    AUDIO("音訊"),
    TEXT("純文字"),
    OTHER("其他")
}

enum class SourceFilter(val label: String) {
    VAULT("LINE 收歸保險箱"),
    FAVORITES("我的最愛")
}

enum class SortOrder(val label: String) {
    DATE_DESC("最新修改"),
    DATE_ASC("最舊修改"),
    NAME_ASC("檔名 A-Z"),
    SIZE_DESC("檔案最大")
}

data class VaultFile(
    val id: String,
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val extension: String,
    val mimeType: String,
    val category: FileCategory,
    val sourceFilter: SourceFilter,
    val sourceLabel: String,
    val isFavorite: Boolean = false,
    val note: String = "",
    val importedFromLine: Boolean = false,
    val importedAt: Long = 0L,
    val contentUriString: String? = null
)
