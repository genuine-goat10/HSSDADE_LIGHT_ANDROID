package com.hssdade.light

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream

object AppFileStorage {
    const val ROOT_FOLDER = "ApexBid"

    /**
     * Saves a file into Documents/ApexBid/<subFolder> on Android 10+ (MediaStore)
     * or app-specific Documents/ApexBid/<subFolder> on Android 8-9.
     * Returns the saved Uri (or null if it failed).
     */
    fun saveFileToApexBidFolder(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String,
        subFolder: String
    ): Uri? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relPath = "${Environment.DIRECTORY_DOCUMENTS}/$ROOT_FOLDER/$subFolder"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                }
                val resolver = context.contentResolver
                val collection = MediaStore.Files.getContentUri("external")
                val itemUri = resolver.insert(collection, values)
                if (itemUri != null) {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        sourceFile.inputStream().use { it.copyTo(out) }
                    }
                }
                itemUri
            } else {
                val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
                val dir = File(baseDir, "$ROOT_FOLDER/$subFolder").apply { mkdirs() }
                val dest = File(dir, fileName)
                sourceFile.copyTo(dest, overwrite = true)
                Uri.fromFile(dest)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Saves raw bytes (e.g., JSON backup) directly into Documents/ApexBid/<subFolder>.
     */
    fun saveBytesToApexBidFolder(
        context: Context,
        bytes: ByteArray,
        fileName: String,
        mimeType: String,
        subFolder: String
    ): Uri? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relPath = "${Environment.DIRECTORY_DOCUMENTS}/$ROOT_FOLDER/$subFolder"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                }
                val resolver = context.contentResolver
                val collection = MediaStore.Files.getContentUri("external")
                val itemUri = resolver.insert(collection, values)
                if (itemUri != null) {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        out.write(bytes)
                    }
                }
                itemUri
            } else {
                val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
                val dir = File(baseDir, "$ROOT_FOLDER/$subFolder").apply { mkdirs() }
                val dest = File(dir, fileName)
                FileOutputStream(dest).use { it.write(bytes) }
                Uri.fromFile(dest)
            }
        } catch (_: Exception) {
            null
        }
    }
}
