package com.iconblack.convertor

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.android.apksig.ApkSigner
import java.io.*
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ApkGenerator {

    private class CountingOutputStream(out: OutputStream) : FilterOutputStream(out) {
        var byteCount: Long = 0
            private set

        @Throws(IOException::class)
        override fun write(b: Int) {
            out.write(b)
            byteCount++
        }

        @Throws(IOException::class)
        override fun write(b: ByteArray) {
            write(b, 0, b.size)
        }

        @Throws(IOException::class)
        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            byteCount += len
        }
    }

    /**
     * Generates and signs the Icon Pack APK.
     * @param context The application context.
     * @param appsToConvert Map of package name to the generated black gradient icon Bitmap.
     * @return Uri of the generated APK file, or null if failed.
     */
    fun generateIconPackApk(
        context: Context,
        appsToConvert: Map<String, Bitmap>,
        onProgress: (String) -> Unit
    ): Uri? {
        var tempTemplate: File? = null
        try {
            onProgress("Initializing files...")
            val cacheDir = context.cacheDir
            val unsignedApk = File(cacheDir, "unsigned.apk")
            val signedApk = File(cacheDir, "signed.apk")

            if (unsignedApk.exists()) unsignedApk.delete()
            if (signedApk.exists()) signedApk.delete()

            // Copy template.apk from assets to cache file to open with ZipFile
            tempTemplate = File(cacheDir, "temp_template.apk")
            if (tempTemplate.exists()) tempTemplate.delete()
            context.assets.open("template.apk").use { input ->
                tempTemplate.outputStream().use { output ->
                    input.copyTo(output)
                }
            }

            onProgress("Injecting icons into template...")
            
            val appList = appsToConvert.keys.toList()
            val mappings = mutableListOf<String>()

            java.util.zip.ZipFile(tempTemplate).use { zipFile ->
                val cos = CountingOutputStream(BufferedOutputStream(FileOutputStream(unsignedApk)))
                ZipOutputStream(cos).use { zipOutput ->
                    val entries = zipFile.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val name = entry.name

                        // Skip META-INF signature files
                        if (name.startsWith("META-INF/")) {
                            continue
                        }

                        var isReplaced = false
                        
                        // Check if this is one of our template icon placeholders
                        val isIconPlaceholder = (name.startsWith("res/drawable-nodpi/") || name.startsWith("res/drawable-nodpi-v4/"))
                                && name.substringAfterLast("/").startsWith("icon_")
                                && name.endsWith(".png")

                        if (isIconPlaceholder) {
                            val filename = name.substringAfterLast("/")
                            val numStr = filename.substringAfter("icon_").substringBefore(".png")
                            val index = numStr.toIntOrNull()
                            if (index != null && index < appList.size) {
                                val pkg = appList[index]
                                val bitmap = appsToConvert[pkg]
                                if (bitmap != null) {
                                    val outBytes = ByteArrayOutputStream()
                                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, outBytes)
                                    val pngData = outBytes.toByteArray()

                                    val newEntry = ZipEntry(name)
                                    newEntry.method = ZipEntry.STORED
                                    newEntry.size = pngData.size.toLong()
                                    newEntry.compressedSize = pngData.size.toLong()

                                    val crc = java.util.zip.CRC32()
                                    crc.update(pngData)
                                    newEntry.crc = crc.value

                                    // Alignment for STORED entries
                                    val currentOffset = cos.byteCount
                                    val nameBytesLength = name.toByteArray(Charsets.UTF_8).size
                                    val hdrAndNameOffset = currentOffset + 30 + nameBytesLength
                                    val paddingSize = ((4 - (hdrAndNameOffset % 4)) % 4).toInt()
                                    val extraFieldBytes = ByteArray(4 + paddingSize)
                                    extraFieldBytes[0] = 0x35.toByte()
                                    extraFieldBytes[1] = 0xd9.toByte()
                                    extraFieldBytes[2] = (paddingSize and 0xff).toByte()
                                    extraFieldBytes[3] = ((paddingSize shr 8) and 0xff).toByte()
                                    newEntry.extra = extraFieldBytes

                                    zipOutput.putNextEntry(newEntry)
                                    zipOutput.write(pngData)
                                    zipOutput.closeEntry()

                                    isReplaced = true

                                    val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
                                    val component = launchIntent?.component
                                    if (component != null) {
                                        val componentStr = "ComponentInfo{${component.packageName}/${component.className}}"
                                        mappings.add("    <item component=\"$componentStr\" drawable=\"icon_$index\" />")
                                    }
                                }
                            }
                        }

                        if (!isReplaced) {
                            val newEntry = ZipEntry(name)
                            val method = entry.method
                            newEntry.method = method

                            if (method == ZipEntry.STORED) {
                                newEntry.size = entry.size
                                newEntry.compressedSize = entry.compressedSize
                                newEntry.crc = entry.crc

                                // Alignment for STORED entries
                                val currentOffset = cos.byteCount
                                val nameBytesLength = name.toByteArray(Charsets.UTF_8).size
                                val hdrAndNameOffset = currentOffset + 30 + nameBytesLength
                                val paddingSize = ((4 - (hdrAndNameOffset % 4)) % 4).toInt()
                                val extraFieldBytes = ByteArray(4 + paddingSize)
                                extraFieldBytes[0] = 0x35.toByte()
                                extraFieldBytes[1] = 0xd9.toByte()
                                extraFieldBytes[2] = (paddingSize and 0xff).toByte()
                                extraFieldBytes[3] = ((paddingSize shr 8) and 0xff).toByte()
                                newEntry.extra = extraFieldBytes
                            }

                            zipOutput.putNextEntry(newEntry)
                            zipFile.getInputStream(entry).use { entryInput ->
                                val buffer = ByteArray(4096)
                                var len = entryInput.read(buffer)
                                while (len > 0) {
                                    zipOutput.write(buffer, 0, len)
                                    len = entryInput.read(buffer)
                                }
                            }
                            zipOutput.closeEntry()
                        }
                    }

                    // 2. Add assets/appfilter.xml containing the mappings
                    onProgress("Creating appfilter.xml...")
                    val xmlBuilder = StringBuilder()
                    xmlBuilder.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
                    xmlBuilder.append("<resources>\n")
                    mappings.forEach { xmlBuilder.append(it).append("\n") }
                    xmlBuilder.append("</resources>\n")

                    val appfilterEntry = ZipEntry("assets/appfilter.xml")
                    zipOutput.putNextEntry(appfilterEntry)
                    zipOutput.write(xmlBuilder.toString().toByteArray(Charsets.UTF_8))
                    zipOutput.closeEntry()
                }
            }

            // 3. Sign the APK using apksig
            onProgress("Signing APK...")
            val keyStore = KeyStore.getInstance("PKCS12")
            context.assets.open("keystore.bin").use { ksInput ->
                keyStore.load(ksInput, "password".toCharArray())
            }

            val privateKey = keyStore.getKey("iconpack", "password".toCharArray()) as PrivateKey
            val cert = keyStore.getCertificate("iconpack") as X509Certificate

            val signerConfig = ApkSigner.SignerConfig.Builder("iconpack", privateKey, listOf(cert)).build()

            ApkSigner.Builder(listOf(signerConfig)).apply {
                setInputApk(unsignedApk)
                setOutputApk(signedApk)
                setMinSdkVersion(26)
                setV1SigningEnabled(true)
                setV2SigningEnabled(true)
            }.build().sign()

            onProgress("Saving APK to storage...")
            
            // 4. Save signed APK to public storage using MediaStore or File
            val fileName = "ConvertIcons_${System.currentTimeMillis() / 1000}.apk"
            val resolver = context.contentResolver

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }

                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                if (uri != null) {
                    resolver.openOutputStream(uri).use { out ->
                        signedApk.inputStream().use { input ->
                            input.copyTo(out!!)
                        }
                    }
                    onProgress("Icon pack APK successfully saved to Downloads folder!")
                    return uri
                }
            } else {
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val destFile = File(downloadsDir, fileName)
                signedApk.inputStream().use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                onProgress("Icon pack APK successfully saved to Downloads folder!")
                return Uri.fromFile(destFile)
            }

        } catch (e: Exception) {
            onProgress("Error: ${e.message}")
            e.printStackTrace()
        } finally {
            try {
                tempTemplate?.let { if (it.exists()) it.delete() }
            } catch (ignored: Exception) {}
        }
        return null
    }
}
