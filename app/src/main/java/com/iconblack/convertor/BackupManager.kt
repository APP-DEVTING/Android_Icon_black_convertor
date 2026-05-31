package com.iconblack.convertor

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object BackupManager {

    /**
     * Zips the original icons of the provided apps and saves the zip file to the Downloads folder.
     * @param context Application context.
     * @param apps List of AppIconItem to back up.
     * @return Uri of the saved zip file, or null if failed.
     */
    fun backupIconsAsZip(context: Context, apps: List<AppIconItem>): Uri? {
        if (apps.isEmpty()) return null
        
        val timestamp = System.currentTimeMillis() / 1000
        val zipFileName = "OriginalIconsBackup_$timestamp.zip"
        val cacheDir = context.cacheDir
        val tempZipFile = File(cacheDir, "temp_backup.zip")
        
        if (tempZipFile.exists()) tempZipFile.delete()
        
        try {
            // 1. Create the zip file in cache
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tempZipFile))).use { zos ->
                apps.forEach { app ->
                    // Clean label to avoid invalid filename characters
                    val safeLabel = app.label.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    val entryName = "${safeLabel}_${app.packageName}.png"
                    
                    val zipEntry = ZipEntry(entryName)
                    zos.putNextEntry(zipEntry)
                    
                    // Compress bitmap to PNG format directly into the zip stream
                    app.originalIcon.compress(Bitmap.CompressFormat.PNG, 90, zos)
                    
                    zos.closeEntry()
                }
            }
            
            // 2. Save the zip file to public Downloads directory
            val resolver = context.contentResolver
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, zipFileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                if (uri != null) {
                    resolver.openOutputStream(uri).use { outStream ->
                        if (outStream != null) {
                            tempZipFile.inputStream().use { input ->
                                input.copyTo(outStream)
                            }
                            return uri
                        }
                    }
                }
            } else {
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val destFile = File(downloadsDir, zipFileName)
                tempZipFile.inputStream().use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                return Uri.fromFile(destFile)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            if (tempZipFile.exists()) {
                tempZipFile.delete()
            }
        }
        return null
    }
}
