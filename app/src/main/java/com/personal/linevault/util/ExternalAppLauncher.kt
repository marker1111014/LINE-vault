package com.personal.linevault.util

import android.content.Context
import android.content.Intent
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
}
