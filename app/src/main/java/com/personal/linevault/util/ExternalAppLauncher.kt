package com.personal.linevault.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

object ExternalAppLauncher {

    fun openWithExternalApp(context: Context, file: File, mimeType: String? = null) {
        if (!file.exists()) {
            Toast.makeText(context, "檔案不存在：${file.name}", Toast.LENGTH_SHORT).show()
            return
        }
        val resolvedMime = FileFormatUtils.guessMimeType(file.name, mimeType)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolvedMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "選擇開啟「${file.name}」的應用程式")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        runCatching {
            context.startActivity(chooser)
        }.onFailure {
            // If specific MIME failed, try generic */* fallback
            val genericIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(
                    Intent.createChooser(genericIntent, "選擇開啟「${file.name}」的應用程式")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure {
                Toast.makeText(context, "找不到可開啟此格式的應用程式", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String? = null) {
        if (!file.exists()) {
            Toast.makeText(context, "檔案不存在：${file.name}", Toast.LENGTH_SHORT).show()
            return
        }
        val resolvedMime = FileFormatUtils.guessMimeType(file.name, mimeType)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = resolvedMime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "分享「${file.name}」")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        runCatching {
            context.startActivity(chooser)
        }.onFailure {
            Toast.makeText(context, "無法開啟分享選單", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFiles(context: Context, files: List<File>) {
        val validFiles = files.filter { it.exists() && it.isFile }
        if (validFiles.isEmpty()) {
            Toast.makeText(context, "找不到可分享的檔案", Toast.LENGTH_SHORT).show()
            return
        }
        if (validFiles.size == 1) {
            shareFile(context, validFiles.first())
            return
        }

        val authority = "${context.packageName}.fileprovider"
        val uris = ArrayList<Uri>(validFiles.size)
        val mimes = ArrayList<String>(validFiles.size)
        var clip: ClipData? = null

        for (file in validFiles) {
            val uri = FileProvider.getUriForFile(context, authority, file)
            uris.add(uri)
            mimes.add(FileFormatUtils.guessMimeType(file.name))
            if (clip == null) {
                clip = ClipData.newUri(context.contentResolver, file.name, uri)
            } else {
                clip.addItem(ClipData.Item(uri))
            }
        }

        val commonMime = resolveCommonMimeType(mimes)
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = commonMime
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "分享 ${validFiles.size} 個檔案")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        runCatching {
            context.startActivity(chooser)
        }.onFailure {
            Toast.makeText(context, "無法開啟多檔分享選單", Toast.LENGTH_SHORT).show()
        }
    }

    internal fun resolveCommonMimeType(mimeTypes: List<String>): String {
        if (mimeTypes.isEmpty()) return "*/*"
        val distinct = mimeTypes.distinct()
        if (distinct.size == 1) return distinct.first()
        val topLevels = distinct.map { it.substringBefore('/') }.distinct()
        val wildcardAllowed = setOf("image", "video", "audio", "text")
        return if (topLevels.size == 1 && topLevels.first() in wildcardAllowed) {
            "${topLevels.first()}/*"
        } else {
            "*/*"
        }
    }
}
