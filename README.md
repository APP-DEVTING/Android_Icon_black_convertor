# Convert Icons to Dark Black

An offline, open-source Android power-user toolkit to dynamically modify, customize, and style app icons and logos on Android phones. It scans your installed launcher apps, isolates and removes harsh white backgrounds using a custom border-connected Flood-fill (BFS) algorithm, automatically inverts dark logo elements for visibility, overlays them onto sleek AMOLED-black gradients, masks all icons into standard One UI squircles, and compiles them directly on your phone into a signed custom icon pack APK that can be applied via Samsung **Theme Park** / **Good Lock**.

---

## Core Features

- **Border-Connected BFS Background Extraction**: Uses an edge-initialized Breadth-First Search (Flood-fill) algorithm to remove only the outer white background of app icons. This preserves critical white details *inside* the logo itself (e.g., the white parts of the Gmail envelope or Chrome logo).
- **Selective Color Inversion (Anti-Color Skewing)**: Analyzes logo pixels and selectively inverts dark greyscale elements (like the Amazon "a" or arrow) to bright white while keeping colored logo elements (like reds, blues, or greens) completely untouched (preventing red from turning into cyan).
- **Uniform One UI Squircle Masking**: Masks **all** icons (both styled and unmodified ones) into a standard Samsung squircle shape using a cubic Bezier spline path approximation. This ensures a perfectly aligned, clean, and consistent launcher grid.
- **Per-App Style Customization**: Includes a **"Remove BG & Style"** checkbox under each app in the list. Toggling it ON applies the background gradient and logo processing; toggling it OFF leaves the icon colored and simply clips it to a squircle. You have absolute control over every icon in your grid.
- **On-Device APK Packaging & Zipalign**:
  - Dynamically packages custom icons into a child icon pack template.
  - Features programmatic **4-byte zipalignment** and compression preservation (`STORED` vs `DEFLATED`) inside `ZipOutputStream`, preventing Android 11+ Package Manager from throwing "App not installed" errors.
  - Signs the generated child APK offline using the Android Keystore (`apksig` library) with a local v1/v2 signature scheme.
- **Interactive One UI 8.5 Inspired Dashboard**:
  - A pure AMOLED-black themed Compose UI with rounded cards and sleek typography.
  - Custom sliders for brightness/tolerance thresholds and logo size scale adjustments (from 50% up to **200%**).
  - Custom HSV color pickers for background gradient starts and neon glow parameters.
  - Debounced (200ms) live rescan scanning that updates previews instantly.
- **Compliance & Privacy Safe**:
  - Requires **zero high-risk permissions** (no `QUERY_ALL_PACKAGES` dropper permissions).
  - Uses compliance-compliant `<queries>` intent filters to safely fetch launcher app packages.
  - Fully offline; no internet access required.

---

## Project Structure

The project is structured as a multi-module Android build:

1. **`:app`**: The main Jetpack Compose builder application. It handles scanning, image processing, settings sliders, HSV color pickers, and the APK compile-and-sign routine.
2. **`:template`**: A lightweight Android application representing the base icon pack template. The main builder builds this template into an unsigned APK, packs it as an asset, and modifies its contents (icons, `appfilter.xml` configurations) dynamically on the user's phone to generate the custom pack.

---

## Getting Started / Compilation

### Prerequisites
- JDK 17 or JDK 21
- Android SDK (API Level 35)

### Build Instructions
To build the main installer application:
```bash
./gradlew :app:assembleDebug
```
*Note: The Gradle build is configured to automatically compile `:template` to a release build first, copy the unsigned template APK into the `:app` module's asset folder (`app/src/main/assets/template.apk`), and then compile `:app`.*

---

## Sideload & Theme Park Setup Guide

Follow these steps to generate and apply your custom icon pack on Samsung One UI:

1. **Disable Auto Blocker**: Go to `Settings -> Security and Privacy -> Auto Blocker` and turn it **OFF** to allow manual APK installation.
2. **Generate the Icon Pack**:
   - Open the **Convert Icons to Dark Black** app.
   - Adjust gradient background starts, logo scales, and neon glow thickness as desired.
   - Select the apps you want to include.
   - Click **Build APK**. The custom icon pack will be compiled and saved to your device's **Downloads** folder.
3. **Install the Icon Pack**:
   - Open your phone's file manager (e.g., Samsung **My Files**).
   - Go to the **Downloads** folder.
   - Click on the generated APK file (e.g., `ConvertIcons_[timestamp].apk`) and install it.
4. **Apply via Theme Park**:
   - Open the Samsung **Theme Park** app (part of Good Lock).
   - Go to the **Icon** tab.
   - Click **Create New**.
   - Tap on **Iconpack** (the gift icon in the top toolbar).
   - Select **Black Gradient Icon Pack** from the list.
   - Click **Apply** (download icon or arrow at the top right) to build the custom theme, name it, and click **OK**.
   - Tap on the newly created theme card inside Theme Park and click **Apply**!

---

## License

Copyright (c) 2026 Devration

This project is open-source and free for public use under the terms of the MIT License. You are free to copy, modify, merge, publish, and distribute the software, provided that the above copyright notice and attribution to **Devration** are included in all copies or substantial portions of the software.
