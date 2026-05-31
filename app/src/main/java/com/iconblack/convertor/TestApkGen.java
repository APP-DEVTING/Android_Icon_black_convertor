package com.iconblack.convertor;

import com.android.apksig.ApkSigner;
import java.io.*;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class TestApkGen {
    public static void main(String[] args) {
        try {
            System.out.println("Starting test APK generation...");
            File templateApk = new File("src/main/assets/template.apk");
            File keystoreFile = new File("src/main/assets/keystore.bin");
            File unsignedApk = new File("build/unsigned_test.apk");
            File signedApk = new File("build/signed_test.apk");

            if (unsignedApk.exists()) unsignedApk.delete();
            if (signedApk.exists()) signedApk.delete();

            // 1. Create mapping and copy
            List<String> mappings = new ArrayList<>();
            byte[] dummyPng = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
                0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01, 0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, (byte) 0xC4,
                (byte) 0x89, 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41, 0x54, 0x78, (byte) 0x9C, 0x63, 0x00, 0x01, 0x00,
                0x00, 0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, (byte) 0xB4, 0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
                (byte) 0xAE, 0x42, 0x60, (byte) 0x82
            }; // Valid 1x1 transparent PNG

            try (ZipInputStream zipInput = new ZipInputStream(new BufferedInputStream(new FileInputStream(templateApk)));
                 ZipOutputStream zipOutput = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(unsignedApk)))) {

                ZipEntry entry = zipInput.getNextEntry();
                while (entry != null) {
                    String name = entry.getName();
                    if (name.startsWith("META-INF/")) {
                        entry = zipInput.getNextEntry();
                        continue;
                    }

                    boolean isReplaced = false;
                    boolean isIconPlaceholder = (name.startsWith("res/drawable-nodpi/") || name.startsWith("res/drawable-nodpi-v4/"))
                            && name.substring(name.lastIndexOf("/") + 1).startsWith("icon_")
                            && name.endsWith(".png");

                    if (isIconPlaceholder) {
                        String filename = name.substring(name.lastIndexOf("/") + 1);
                        String numStr = filename.substring("icon_".length(), filename.indexOf(".png"));
                        Integer index = null;
                        try {
                            index = Integer.parseInt(numStr);
                        } catch (Exception e) {}

                        if (index != null && index < 5) { // Replace first 5
                            ZipEntry newEntry = new ZipEntry(name);
                            zipOutput.putNextEntry(newEntry);
                            zipOutput.write(dummyPng);
                            zipOutput.closeEntry();
                            isReplaced = true;
                            
                            mappings.add("    <item component=\"ComponentInfo{com.test/com.test.MainActivity}\" drawable=\"icon_" + index + "\" />");
                        }
                    }

                    if (!isReplaced) {
                        zipOutput.putNextEntry(new ZipEntry(name));
                        byte[] buffer = new byte[4096];
                        int len = zipInput.read(buffer);
                        while (len > 0) {
                            zipOutput.write(buffer, 0, len);
                            len = zipInput.read(buffer);
                        }
                        zipOutput.closeEntry();
                    }
                    entry = zipInput.getNextEntry();
                }

                // Add appfilter.xml
                StringBuilder xmlBuilder = new StringBuilder();
                xmlBuilder.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
                xmlBuilder.append("<resources>\n");
                for (String m : mappings) xmlBuilder.append(m).append("\n");
                xmlBuilder.append("</resources>\n");

                ZipEntry appfilterEntry = new ZipEntry("assets/appfilter.xml");
                zipOutput.putNextEntry(appfilterEntry);
                zipOutput.write(xmlBuilder.toString().getBytes("UTF-8"));
                zipOutput.closeEntry();
            }

            System.out.println("Unsigned APK created. Now signing...");

            // Sign APK
            KeyStore keyStore = KeyStore.getInstance("PKCS12");
            try (FileInputStream ksInput = new FileInputStream(keystoreFile)) {
                keyStore.load(ksInput, "password".toCharArray());
            }

            PrivateKey privateKey = (PrivateKey) keyStore.getKey("iconpack", "password".toCharArray());
            X509Certificate cert = (X509Certificate) keyStore.getCertificate("iconpack");

            ApkSigner.SignerConfig signerConfig = new ApkSigner.SignerConfig.Builder("iconpack", privateKey, List.of(cert)).build();

            new ApkSigner.Builder(List.of(signerConfig))
                .setInputApk(unsignedApk)
                .setOutputApk(signedApk)
                .setMinSdkVersion(26)
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(true)
                .build()
                .sign();

            System.out.println("APK successfully signed! Output is build/signed_test.apk");

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
