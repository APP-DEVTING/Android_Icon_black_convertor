package com.iconblack.convertor

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color(0xFF000000)
            ) {
                MainScreen()
            }
        }
    }
}

data class AppIconItem(
    val packageName: String,
    val label: String,
    val originalIcon: Bitmap,
    var processedIcon: Bitmap,
    val isWhite: Boolean,
    val isSelected: MutableState<Boolean> = mutableStateOf(true),
    val isEdited: MutableState<Boolean> = mutableStateOf(isWhite)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var tolerance by remember { mutableStateOf(235f) }
    var ratioThreshold by remember { mutableStateOf(0.10f) }
    var backgroundMode by remember { mutableStateOf("GRADIENT") } // "GRADIENT", "AMOLED"
    var bgGradientStartColor by remember { mutableStateOf(0xFF2C2C2C.toInt()) } // Custom start color for background
    var muteVibrancy by remember { mutableStateOf(false) }
    var logoEffect by remember { mutableStateOf("NONE") } // "NONE", "MONOCHROME", "NEON_GLOW", "TINT"
    var iconScale by remember { mutableStateOf(0.82f) }
    var glowColor by remember { mutableStateOf(0xFF00BFFF.toInt()) } // Custom glow color (or tint color)
    var glowThickness by remember { mutableStateOf(10f) } // Custom glow thickness
    var lastGeneratedApkUri by remember { mutableStateOf<Uri?>(null) } // Last successfully built APK URI

    var statusMessage by remember { mutableStateOf("Ready to scan") }
    var isLoading by remember { mutableStateOf(false) }
    var appsList by remember { mutableStateOf<List<AppIconItem>>(emptyList()) }
    var isGuideExpanded by remember { mutableStateOf(false) }

    fun drawableToBitmap(drawable: Drawable): Bitmap {
        val size = 192 // Standardized software icon size
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bitmap
    }

    // We removed promptInstallApk to bypass Play Protect harmful app installer blocks.
    // The user will install the generated APK manually from the Downloads folder.

    fun scanApps() {
        coroutineScope.launch {
            isLoading = true
            statusMessage = "Scanning apps..."
            val pm = context.packageManager
            
            // Capture current states to preserve selection and custom conversion choices across rescans
            val currentStates = appsList.associate { it.packageName to Pair(it.isSelected.value, it.isEdited.value) }

            val result = withContext(Dispatchers.Default) {
                val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolveInfos = pm.queryIntentActivities(launcherIntent, 0)
                val filtered = mutableListOf<AppIconItem>()
                val addedPackages = mutableSetOf<String>()
                
                resolveInfos.forEach { resolveInfo ->
                    val appInfo = resolveInfo.activityInfo.applicationInfo
                    val packageName = appInfo.packageName
                    if (packageName != context.packageName && !addedPackages.contains(packageName)) {
                        addedPackages.add(packageName)
                        try {
                            val drawable = appInfo.loadIcon(pm)
                            val originalBitmap = drawableToBitmap(drawable)
                            
                            val isWhite = Detector.isWhiteBackground(
                                originalBitmap, 
                                tolerance.toInt(), 
                                ratioThreshold
                            )
                            
                            val label = appInfo.loadLabel(pm).toString()
                            
                            // Restore state if it already existed in the previous list
                            val savedState = currentStates[packageName]
                            val isSel = savedState?.first ?: true
                            val isEdit = savedState?.second ?: isWhite
                            
                            val processed = if (isEdit) {
                                Processor.convertToBlackGradient(
                                    originalBitmap,
                                    whiteTolerance = tolerance.toInt() - 10,
                                    backgroundColorMode = backgroundMode,
                                    bgGradientStartColor = bgGradientStartColor,
                                    muteVibrancy = muteVibrancy,
                                    logoEffect = logoEffect,
                                    logoScale = iconScale,
                                    glowColor = glowColor,
                                    glowThickness = glowThickness,
                                    tintColor = glowColor
                                ).let { Processor.cropToSquircle(it) }
                            } else {
                                Processor.cropToSquircle(originalBitmap)
                            }
                            
                            filtered.add(
                                AppIconItem(
                                    packageName = packageName,
                                    label = label,
                                    originalIcon = originalBitmap,
                                    processedIcon = processed,
                                    isWhite = isWhite,
                                    isSelected = mutableStateOf(isSel),
                                    isEdited = mutableStateOf(isEdit)
                                )
                            )
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
                
                // Sort: white background apps first, then non-white apps
                val whiteApps = filtered.filter { it.isWhite }.sortedBy { it.label }
                val nonWhiteApps = filtered.filter { !it.isWhite }.sortedBy { it.label }
                whiteApps + nonWhiteApps
            }

            appsList = result
            isLoading = false
            val whiteCount = result.count { it.isWhite }
            statusMessage = "Found ${result.size} apps total (${whiteCount} with white background)."
        }
    }

    fun backupOriginals() {
        val selectedApps = appsList.filter { it.isSelected.value }
        if (selectedApps.isEmpty()) {
            Toast.makeText(context, "No apps selected. Please check at least one app.", Toast.LENGTH_SHORT).show()
            return
        }
        coroutineScope.launch {
            isLoading = true
            statusMessage = "Backing up original icons to ZIP..."
            val uri = withContext(Dispatchers.IO) {
                BackupManager.backupIconsAsZip(context, selectedApps)
            }
            isLoading = false
            if (uri != null) {
                statusMessage = "Successfully backed up icons as a compressed ZIP file in your Downloads folder!"
                Toast.makeText(context, "Backup complete! ZIP saved to Downloads.", Toast.LENGTH_LONG).show()
            } else {
                statusMessage = "Failed to create backup ZIP file."
                Toast.makeText(context, "Backup failed.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun generateApk() {
        val selectedApps = appsList.filter { it.isSelected.value }
        if (selectedApps.isEmpty()) {
            Toast.makeText(context, "No icons selected. Please check at least one app.", Toast.LENGTH_SHORT).show()
            return
        }
        coroutineScope.launch {
            isLoading = true
            statusMessage = "Generating APK..."
            
            val iconMap = selectedApps.associate { it.packageName to it.processedIcon }
            
            val uri = withContext(Dispatchers.IO) {
                ApkGenerator.generateIconPackApk(context, iconMap) { progress ->
                    coroutineScope.launch {
                        statusMessage = progress
                    }
                }
            }
            
            isLoading = false
            if (uri != null) {
                statusMessage = "Icon Pack APK saved to Downloads folder!"
                lastGeneratedApkUri = uri
                Toast.makeText(context, "APK Generated Successfully! Saved to Downloads.", Toast.LENGTH_LONG).show()
            } else {
                if (!statusMessage.startsWith("Error:")) {
                    statusMessage = "Failed to generate APK. Check logs."
                }
            }
        }
    }

    // Automatic debounced live scan when any slider changes
    LaunchedEffect(tolerance, ratioThreshold, iconScale, glowThickness) {
        delay(200) // Debounce slider changes by 200ms
        scanApps()
    }

    // Trigger update of previews when visual style parameters change
    LaunchedEffect(backgroundMode, bgGradientStartColor, muteVibrancy, logoEffect, glowColor) {
        if (appsList.isNotEmpty()) {
            val updated = withContext(Dispatchers.Default) {
                appsList.map { item ->
                    val newProcessed = if (item.isEdited.value) {
                        Processor.convertToBlackGradient(
                            item.originalIcon,
                            whiteTolerance = tolerance.toInt() - 10,
                            backgroundColorMode = backgroundMode,
                            bgGradientStartColor = bgGradientStartColor,
                            muteVibrancy = muteVibrancy,
                            logoEffect = logoEffect,
                            logoScale = iconScale,
                            glowColor = glowColor,
                            glowThickness = glowThickness,
                            tintColor = glowColor
                        ).let { Processor.cropToSquircle(it) }
                    } else {
                        Processor.cropToSquircle(item.originalIcon)
                    }
                    item.processedIcon = newProcessed
                    item
                }
            }
            appsList = emptyList() // Clear to trigger recomposition
            appsList = updated
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding() // FIX: Solves status bar overlap issue
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // App Header Section
        item {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Text(
                    text = "Convert Icons to Dark Black",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Transform white background icons into sleek dark ones offline.",
                    color = Color.Gray,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        // Install Pending Built APK Row (Shows if a package has been built)
        if (lastGeneratedApkUri != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF161618)),
                    shape = RoundedCornerShape(26.dp),
                    border = BorderStroke(1.dp, Color(0xFF10B981)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text("Icon Pack Built Successfully! 🎉", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "To bypass Play Protect blocks, we removed all installer permissions from this app. Please install the APK manually:\n\n" +
                                   "1. Open the 'My Files' (or any File Manager) app on your phone.\n" +
                                   "2. Go to your 'Downloads' folder.\n" +
                                   "3. Tap on the newly generated APK file to install it.\n" +
                                   "4. Apply the new icon pack via your Launcher's settings!",
                            color = Color.LightGray,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }

        // Expandable Guide Section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF161618)),
                shape = RoundedCornerShape(26.dp),
                border = BorderStroke(1.dp, Color(0xFF232325)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isGuideExpanded = !isGuideExpanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "How to Use Guide 🚀",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = if (isGuideExpanded) "Collapse ▲" else "Expand ▼",
                            color = Color(0xFF3F8CFF),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (isGuideExpanded) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "1. Adjust 'Detection Parameters' below and tap 'Scan' to find white-background icons.\n" +
                                   "2. Select your background shade (Deep Black/Slate/Gradient) and try neon or tint effects!\n" +
                                   "3. Check/uncheck apps in the list to choose what to modify.\n" +
                                   "4. Tap 'Build APK' to compile. The generated APK will be saved directly to your Downloads folder.\n" +
                                   "5. Tap 'Backup' to create a single compressed ZIP backup of your original icons in Downloads.\n\n" +
                                   "⚠️ NOTE: If you are UPDATING your icons, you MUST uninstall the previous 'Black Gradient Icon Pack' from your phone first!\n\n" +
                                   "⚠️ NOTE: Since this app does not request query-all-packages or package-installer permissions, it will install cleanly. Simply install the generated icon pack APK manually from your Downloads folder using the 'My Files' app.",
                            color = Color.LightGray,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }

        // Detection Parameters Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF161618)),
                shape = RoundedCornerShape(26.dp),
                border = BorderStroke(1.dp, Color(0xFF232325)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Detection Parameters",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )

                    // Tolerance Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("White Color Tolerance", color = Color.Gray, fontSize = 12.sp)
                        Text("${tolerance.toInt()}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = tolerance,
                        onValueChange = { tolerance = it },
                        valueRange = 150f..255f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color(0xFF3F8CFF),
                            inactiveTrackColor = Color(0xFF2C2C2E)
                        ),
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    // Ratio Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Min Border White Ratio", color = Color.Gray, fontSize = 12.sp)
                        Text("${(ratioThreshold * 100).toInt()}%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = ratioThreshold,
                        onValueChange = { ratioThreshold = it },
                        valueRange = 0.01f..1.00f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color(0xFF3F8CFF),
                            inactiveTrackColor = Color(0xFF2C2C2E)
                        )
                    )
                }
            }
        }

        // Style Customizer Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF161618)),
                shape = RoundedCornerShape(26.dp),
                border = BorderStroke(1.dp, Color(0xFF232325)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Icon Pack Style & Effects",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )

                    // Background Style (Gradient vs Solid AMOLED)
                    Text("Background style", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                    OneUiSegmentedSelector(
                        options = listOf("GRADIENT" to "Radial Gradient", "AMOLED" to "Solid AMOLED Black"),
                        selectedOption = backgroundMode,
                        onOptionSelected = { backgroundMode = it }
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Background start color chip selection (only if Gradient is selected)
                    if (backgroundMode == "GRADIENT") {
                        Text("Gradient center color", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val bgColors = listOf(
                                0xFF2C2C2C.toInt(), // Charcoal
                                0xFF1E293B.toInt(), // Navy
                                0xFF2A1B3D.toInt(), // Obsidian Purple
                                0xFF3A1111.toInt(), // Crimson Red
                                0xFF112E1A.toInt(), // Forest Green
                                0xFF334155.toInt()  // Slate Blue
                            )
                            bgColors.forEach { colorVal ->
                                val selected = bgGradientStartColor == colorVal
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(Color(colorVal), RoundedCornerShape(16.dp))
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) Color.White else Color.Gray.copy(alpha = 0.5f),
                                            shape = RoundedCornerShape(16.dp)
                                        )
                                        .clickable { bgGradientStartColor = colorVal }
                                )
                            }
                        }
                        HsvColorPicker(
                            currentColor = bgGradientStartColor,
                            onColorChanged = { bgGradientStartColor = it },
                            label = "Custom Gradient Center Color"
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Mute Vibrancy Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mute extra bright app icons", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("Dims vibrant colors / adds a subtle dark overlay", color = Color.Gray, fontSize = 11.sp)
                        }
                        Switch(
                            checked = muteVibrancy,
                            onCheckedChange = { muteVibrancy = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF3F8CFF),
                                checkedTrackColor = Color(0xFF3F8CFF).copy(alpha = 0.5f),
                                uncheckedThumbColor = Color.Gray,
                                uncheckedTrackColor = Color(0xFF232325)
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Logo Scale (Size) Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Logo Scale (Size)", color = Color.Gray, fontSize = 12.sp)
                        Text("${(iconScale * 100).toInt()}%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = iconScale,
                        onValueChange = { iconScale = it },
                        valueRange = 0.5f..2.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color(0xFF3F8CFF),
                            inactiveTrackColor = Color(0xFF2C2C2E)
                        )
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Logo Effects
                    Text("Logo visual effect", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                    OneUiSegmentedSelector(
                        options = listOf(
                            "NONE" to "Normal",
                            "MONOCHROME" to "Grayscale",
                            "NEON_GLOW" to "Neon Glow",
                            "TINT" to "Tint"
                        ),
                        selectedOption = logoEffect,
                        onOptionSelected = { logoEffect = it }
                    )

                    // Glow or Tint Color Picker (shows if Neon Glow or Tint is selected)
                    if (logoEffect == "NEON_GLOW" || logoEffect == "TINT") {
                        val selectionLabel = if (logoEffect == "NEON_GLOW") "Neon glow color" else "Silhouette tint color"
                        Text(selectionLabel, color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val effectColors = listOf(
                                0xFF00BFFF.toInt(), // Cyan
                                0xFFFFD700.toInt(), // Gold
                                0xFF00FF00.toInt(), // Green
                                0xFFFF1493.toInt(), // Pink
                                0xFFFF0000.toInt(), // Red
                                0xFF9400D3.toInt(), // Purple
                                0xFFFF8C00.toInt(), // Orange
                                0xFFFFFFFF.toInt()  // White
                            )
                            effectColors.forEach { colorVal ->
                                val selected = glowColor == colorVal
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(Color(colorVal), RoundedCornerShape(16.dp))
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) Color.White else Color.Gray.copy(alpha = 0.5f),
                                            shape = RoundedCornerShape(16.dp)
                                        )
                                        .clickable { glowColor = colorVal }
                                )
                            }
                        }
                        
                        HsvColorPicker(
                            currentColor = glowColor,
                            onColorChanged = { glowColor = it },
                            label = if (logoEffect == "NEON_GLOW") "Custom Glow Color" else "Custom Tint Color"
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    // Glow thickness slider (shows if Neon Glow is selected)
                    if (logoEffect == "NEON_GLOW") {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Neon Glow Thickness", color = Color.Gray, fontSize = 12.sp)
                            Text("${glowThickness.toInt()}px", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Slider(
                            value = glowThickness,
                            onValueChange = { glowThickness = it },
                            valueRange = 2f..40f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color(0xFF3F8CFF),
                                inactiveTrackColor = Color(0xFF2C2C2E)
                            )
                        )
                    }
                }
            }
        }

        // Manual Buttons Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { scanApps() },
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF232325)),
                    shape = RoundedCornerShape(99.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Scan", color = Color.White, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = { backupOriginals() },
                    enabled = !isLoading && appsList.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF232325)),
                    shape = RoundedCornerShape(99.dp),
                    modifier = Modifier.weight(1.1f).height(48.dp)
                ) {
                    Text("Backup", color = Color.White, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = { generateApk() },
                    enabled = !isLoading && appsList.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3F8CFF)),
                    shape = RoundedCornerShape(99.dp),
                    modifier = Modifier.weight(1.2f).height(48.dp)
                ) {
                    Text("Build APK", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Status Message Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF161618)),
                shape = RoundedCornerShape(26.dp),
                border = BorderStroke(1.dp, Color(0xFF232325)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = Color(0xFF3F8CFF),
                            modifier = Modifier.size(18.dp).padding(end = 8.dp),
                            strokeWidth = 2.dp
                        )
                    }
                    Text(
                        text = statusMessage,
                        color = Color.LightGray,
                        fontSize = 12.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Checklist Selection Controls
        if (appsList.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Detected Apps (${appsList.size})",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { appsList.forEach { it.isSelected.value = true } }) {
                            Text("Select All", color = Color(0xFF3F8CFF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = { appsList.forEach { it.isSelected.value = false } }) {
                            Text("Deselect All", color = Color.Gray, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // List of Apps
            items(appsList) { item ->
                AppRow(item, onEditedChanged = { checked ->
                    item.isEdited.value = checked
                    item.processedIcon = if (checked) {
                        Processor.convertToBlackGradient(
                            item.originalIcon,
                            whiteTolerance = tolerance.toInt() - 10,
                            backgroundColorMode = backgroundMode,
                            bgGradientStartColor = bgGradientStartColor,
                            muteVibrancy = muteVibrancy,
                            logoEffect = logoEffect,
                            logoScale = iconScale,
                            glowColor = glowColor,
                            glowThickness = glowThickness,
                            tintColor = glowColor
                        ).let { Processor.cropToSquircle(it) }
                    } else {
                        Processor.cropToSquircle(item.originalIcon)
                    }
                    // Reassign appsList to trigger Composable recomposition for the updated preview
                    val temp = appsList.toList()
                    appsList = emptyList()
                    appsList = temp
                })
            }
        }
    }
}

@Composable
fun AppRow(item: AppIconItem, onEditedChanged: (Boolean) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF161618)),
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, Color(0xFF232325)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Checkbox for selection
            Checkbox(
                checked = item.isSelected.value,
                onCheckedChange = { item.isSelected.value = it },
                colors = CheckboxDefaults.colors(
                    checkedColor = Color(0xFF3F8CFF),
                    uncheckedColor = Color.Gray
                )
            )

            // App details
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            ) {
                Text(
                    text = item.label,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.packageName,
                    color = Color.Gray,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = item.isEdited.value,
                        onCheckedChange = { onEditedChanged(it) },
                        colors = CheckboxDefaults.colors(
                            checkedColor = Color(0xFF3F8CFF),
                            uncheckedColor = Color.Gray
                        ),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Remove BG & Style",
                        color = if (item.isEdited.value) Color(0xFF3F8CFF) else Color.Gray,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Original Icon preview
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Original", color = Color.Gray, fontSize = 9.sp)
                Image(
                    bitmap = item.originalIcon.asImageBitmap(),
                    contentDescription = "Original Icon",
                    modifier = Modifier.size(40.dp).padding(2.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Processed Icon preview
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Converted", color = Color(0xFF3F8CFF), fontSize = 9.sp)
                Image(
                    bitmap = item.processedIcon.asImageBitmap(),
                    contentDescription = "Processed Icon",
                    modifier = Modifier.size(40.dp).padding(2.dp)
                )
            }
        }
    }
}

@Composable
fun HsvColorPicker(
    currentColor: Int,
    onColorChanged: (Int) -> Unit,
    label: String
) {
    val hsv = remember(currentColor) {
        FloatArray(3).apply {
            android.graphics.Color.colorToHSV(currentColor, this)
        }
    }
    
    val hue = hsv[0]
    val saturation = hsv[1]
    val value = hsv[2]

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Box(
                modifier = Modifier
                    .size(45.dp, 24.dp)
                    .background(Color(currentColor), RoundedCornerShape(4.dp))
                    .border(1.dp, Color.Gray.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
            )
        }
        
        Spacer(modifier = Modifier.height(8.dp))
        
        // Hue Slider
        Text("Hue: ${hue.toInt()}°", color = Color.Gray, fontSize = 11.sp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.Red, Color.Yellow, Color.Green, 
                            Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                        )
                    ),
                    shape = RoundedCornerShape(5.dp)
                )
        )
        Slider(
            value = hue,
            onValueChange = { newHue ->
                val newColor = android.graphics.Color.HSVToColor(floatArrayOf(newHue, saturation, value))
                onColorChanged(newColor)
            },
            valueRange = 0f..360f,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent
            ),
            modifier = Modifier.height(24.dp)
        )

        Spacer(modifier = Modifier.height(4.dp))

        // Saturation and Brightness Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Saturation: ${(saturation * 100).toInt()}%", color = Color.Gray, fontSize = 11.sp)
                Slider(
                    value = saturation,
                    onValueChange = { newSat ->
                        val newColor = android.graphics.Color.HSVToColor(floatArrayOf(hue, newSat, value))
                        onColorChanged(newColor)
                    },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFF3B82F6),
                        activeTrackColor = Color(0xFF3B82F6),
                        inactiveTrackColor = Color.DarkGray
                    ),
                    modifier = Modifier.height(24.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text("Brightness: ${(value * 100).toInt()}%", color = Color.Gray, fontSize = 11.sp)
                Slider(
                    value = value,
                    onValueChange = { newVal ->
                        val newColor = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, newVal))
                        onColorChanged(newColor)
                    },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFF10B981),
                        activeTrackColor = Color(0xFF10B981),
                        inactiveTrackColor = Color.DarkGray
                    ),
                    modifier = Modifier.height(24.dp)
                )
            }
        }
    }
}

@Composable
fun OneUiSegmentedSelector(
    options: List<Pair<String, String>>,
    selectedOption: String,
    onOptionSelected: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF232325), RoundedCornerShape(99.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { (value, label) ->
            val selected = selectedOption == value
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(
                        if (selected) Color(0xFF3F8CFF) else Color.Transparent,
                        RoundedCornerShape(99.dp)
                    )
                    .clickable { onOptionSelected(value) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) Color.White else Color.Gray,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
