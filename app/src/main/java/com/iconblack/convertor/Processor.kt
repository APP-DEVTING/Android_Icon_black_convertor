package com.iconblack.convertor

import android.graphics.*
import java.util.LinkedList
import java.util.Queue

object Processor {

    /**
     * Converts a white background icon to a black gradient background icon, preserving the logo.
     * Uses BFS (Flood-fill) from borders to isolate and remove only the outer white background.
     */
    fun convertToBlackGradient(
        srcBitmap: Bitmap,
        whiteTolerance: Int = 230,
        backgroundColorMode: String = "GRADIENT", // "GRADIENT", "AMOLED"
        bgGradientStartColor: Int = 0xFF2C2C2C.toInt(),
        muteVibrancy: Boolean = false,
        logoEffect: String = "NONE", // "NONE", "MONOCHROME", "NEON_GLOW", "TINT"
        logoScale: Float = 0.82f,
        glowColor: Int = 0xFF00BFFF.toInt(),
        glowThickness: Float = 10f,
        tintColor: Int = 0xFFFFFFFF.toInt()
    ): Bitmap {
        val width = srcBitmap.width
        val height = srcBitmap.height
        
        // 1. Create a copy of src pixels to modify/read
        val pixels = IntArray(width * height)
        srcBitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        // 2. Identify background white pixels using BFS from the edges
        val visited = BooleanArray(width * height)
        val queue: Queue<Int> = LinkedList()

        // Helper to check if a pixel is white
        fun isWhite(color: Int): Boolean {
            val alpha = Color.alpha(color)
            if (alpha < 30) return true // Transparent is background
            val r = Color.red(color)
            val g = Color.green(color)
            val b = Color.blue(color)
            return r >= whiteTolerance && g >= whiteTolerance && b >= whiteTolerance
        }

        // Helper to push pixel index to queue
        fun enqueue(x: Int, y: Int) {
            val idx = y * width + x
            if (idx in 0 until (width * height) && !visited[idx]) {
                if (isWhite(pixels[idx])) {
                    visited[idx] = true
                    queue.add(idx)
                }
            }
        }

        // Initialize BFS queue with all border pixels
        for (x in 0 until width) {
            enqueue(x, 0)
            enqueue(x, height - 1)
        }
        for (y in 1 until height - 1) {
            enqueue(0, y)
            enqueue(width - 1, y)
        }

        // BFS traversal for border-connected white
        val dx = intArrayOf(0, 0, 1, -1)
        val dy = intArrayOf(1, -1, 0, 0)
        while (!queue.isEmpty()) {
            val currIdx = queue.poll() ?: continue
            val cx = currIdx % width
            val cy = currIdx / width

            for (i in 0 until 4) {
                val nx = cx + dx[i]
                val ny = cy + dy[i]
                if (nx in 0 until width && ny in 0 until height) {
                    val nIdx = ny * width + nx
                    if (!visited[nIdx]) {
                        if (isWhite(pixels[nIdx])) {
                            visited[nIdx] = true
                            queue.add(nIdx)
                        }
                    }
                }
            }
        }

        // 2.1. Find enclosed white holes (e.g., inside letters like 'd')
        // We find all unvisited white components and if they are small, mark them as background.
        val componentVisited = BooleanArray(width * height)
        val maxHoleSize = (width * height) * 0.04f // 4% of the image size maximum for a hole
        for (y in 0 until height) {
            for (x in 0 until width) {
                val idx = y * width + x
                if (visited[idx] || componentVisited[idx]) continue
                if (isWhite(pixels[idx])) {
                    // Start BFS for this isolated white component
                    val compQueue: Queue<Int> = LinkedList()
                    val compIndices = mutableListOf<Int>()
                    componentVisited[idx] = true
                    compQueue.add(idx)
                    
                    while (!compQueue.isEmpty()) {
                        val curr = compQueue.poll() ?: continue
                        compIndices.add(curr)
                        val cx = curr % width
                        val cy = curr / width
                        
                        for (i in 0 until 4) {
                            val nx = cx + dx[i]
                            val ny = cy + dy[i]
                            if (nx in 0 until width && ny in 0 until height) {
                                val nIdx = ny * width + nx
                                if (!visited[nIdx] && !componentVisited[nIdx] && isWhite(pixels[nIdx])) {
                                    componentVisited[nIdx] = true
                                    compQueue.add(nIdx)
                                }
                            }
                        }
                    }
                    
                    // If it's a small component, we clear it (it's a hole inside the logo)
                    if (compIndices.size < maxHoleSize) {
                        compIndices.forEach {
                            visited[it] = true
                        }
                    }
                }
            }
        }

        // 2.2. Dilation pass to remove anti-aliasing edges (white halo)
        val dilatedVisited = BooleanArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val idx = y * width + x
                if (visited[idx]) {
                    dilatedVisited[idx] = true
                    continue
                }
                var hasVisitedNeighbor = false
                for (i in 0 until 4) {
                    val nx = x + dx[i]
                    val ny = y + dy[i]
                    if (nx in 0 until width && ny in 0 until height) {
                        if (visited[ny * width + nx]) {
                            hasVisitedNeighbor = true
                            break
                        }
                    }
                }
                if (hasVisitedNeighbor) {
                    val c = pixels[idx]
                    val alpha = Color.alpha(c)
                    val r = Color.red(c)
                    val g = Color.green(c)
                    val b = Color.blue(c)
                    // If pixel is semi-transparent or light-colored (off-white edge), we dilate
                    if (alpha < 160 || (r > 150 && g > 150 && b > 150)) {
                        dilatedVisited[idx] = true
                    }
                }
            }
        }

        // 3. Separate logo: clear background, and invert greyscale pixels only (not colors like red)
        val logoPixels = IntArray(width * height)
        for (i in 0 until (width * height)) {
            if (dilatedVisited[i]) {
                logoPixels[i] = Color.TRANSPARENT
            } else {
                val c = pixels[i]
                val alpha = Color.alpha(c)
                if (alpha < 30) {
                    logoPixels[i] = Color.TRANSPARENT
                } else {
                    val r = Color.red(c)
                    val g = Color.green(c)
                    val b = Color.blue(c)
                    
                    val max = maxOf(r, maxOf(g, b))
                    val min = minOf(r, minOf(g, b))
                    
                    // Greyscale threshold (low saturation, meaning max - min is small) and it is dark
                    if (max - min < 35 && (r + g + b) / 3 < 140) {
                        val invR = 255 - r
                        val invG = 255 - g
                        val invB = 255 - b
                        logoPixels[i] = Color.argb(alpha, invR, invG, invB)
                    } else {
                        logoPixels[i] = c
                    }
                }
            }
        }
        val logoBitmap = Bitmap.createBitmap(logoPixels, width, height, Bitmap.Config.ARGB_8888)

        // 4. Create the final canvas with custom background
        val outputBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outputBitmap)
        
        // Draw background
        val bgPaint = Paint().apply {
            isAntiAlias = true
            when (backgroundColorMode) {
                "AMOLED" -> {
                    color = 0xFF000000.toInt()
                }
                else -> { // GRADIENT (radial gradient using custom start color to black)
                    shader = RadialGradient(
                        width / 2f,
                        height / 2f,
                        width * 0.75f,
                        intArrayOf(bgGradientStartColor, 0xFF000000.toInt()),
                        null,
                        Shader.TileMode.CLAMP
                    )
                }
            }
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Draw the logo centered and scaled down based on logoScale
        val scale = logoScale
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postTranslate((width * (1f - scale)) / 2f, (height * (1f - scale)) / 2f)
        }

        // 5. Configure Logo Paint with effects and muting
        val logoPaint = Paint().apply {
            isAntiAlias = true
            isFilterBitmap = true
            
            when (logoEffect) {
                "MONOCHROME" -> {
                    val matrix = ColorMatrix().apply { setSaturation(0.0f) }
                    colorFilter = ColorMatrixColorFilter(matrix)
                }
                "TINT" -> {
                    colorFilter = PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_ATOP)
                }
                else -> {
                    if (muteVibrancy) {
                        val matrix = ColorMatrix()
                        matrix.setSaturation(0.4f)
                        val scaleMatrix = ColorMatrix().apply { setScale(0.75f, 0.75f, 0.75f, 1.0f) }
                        matrix.postConcat(scaleMatrix)
                        colorFilter = ColorMatrixColorFilter(matrix)
                    }
                }
            }
        }

        // Draw Neon Glow stack background layers if requested
        if (logoEffect == "NEON_GLOW") {
            val glowPaint = Paint().apply {
                isAntiAlias = true
                isFilterBitmap = true
                colorFilter = PorterDuffColorFilter(glowColor, PorterDuff.Mode.SRC_IN)
            }
            
            // Render a smooth outline glow by drawing at scaled-up steps with declining opacity
            val steps = 8
            val maxScaleOffset = (glowThickness / width.toFloat()) * 2f // Translate thickness pixels into scale factor
            for (step in 1..steps) {
                val stepScale = scale + (maxScaleOffset * (steps - step + 1) / steps)
                val stepAlpha = 12 + (98 * (step - 1) / (steps - 1).coerceAtLeast(1))
                glowPaint.alpha = stepAlpha
                
                val glowMatrix = Matrix().apply {
                    postScale(stepScale, stepScale)
                    postTranslate((width * (1f - stepScale)) / 2f, (height * (1f - stepScale)) / 2f)
                }
                canvas.drawBitmap(logoBitmap, glowMatrix, glowPaint)
            }
        }

        // Draw the actual logo on top
        canvas.drawBitmap(logoBitmap, matrix, logoPaint)
        
        return outputBitmap
    }

    /**
     * Crops a bitmap into a Samsung squircle shape (using adaptive icon path approximation).
     */
    fun cropToSquircle(srcBitmap: Bitmap): Bitmap {
        val width = srcBitmap.width
        val height = srcBitmap.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        
        val paint = Paint().apply {
            isAntiAlias = true
        }
        
        canvas.drawARGB(0, 0, 0, 0)
        
        val path = Path().apply {
            val sX = width.toFloat() / 100f
            val sY = height.toFloat() / 100f
            moveTo(50f * sX, 0f * sY)
            cubicTo(10f * sX, 0f * sY, 0f * sX, 10f * sY, 0f * sX, 50f * sY)
            cubicTo(0f * sX, 90f * sY, 10f * sX, 100f * sY, 50f * sX, 100f * sY)
            cubicTo(90f * sX, 100f * sY, 100f * sX, 90f * sY, 100f * sX, 50f * sY)
            cubicTo(100f * sX, 10f * sY, 90f * sX, 0f * sY, 50f * sX, 0f * sY)
            close()
        }
        
        canvas.drawPath(path, paint)
        
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(srcBitmap, 0f, 0f, paint)
        
        return output
    }
}
