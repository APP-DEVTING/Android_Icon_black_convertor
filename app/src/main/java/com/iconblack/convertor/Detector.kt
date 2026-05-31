package com.iconblack.convertor

import android.graphics.Bitmap
import android.graphics.Color

object Detector {
    /**
     * Checks if the given bitmap has a white or near-white background.
     * We scan the border pixels of the bitmap.
     * @param bitmap The icon bitmap to scan.
     * @param tolerance The threshold value (0-255). Colors above this value in R, G, B are considered "white".
     * @param ratioThreshold The ratio of border pixels that must be white to consider the background white.
     */
    fun isWhiteBackground(bitmap: Bitmap, tolerance: Int = 240, ratioThreshold: Float = 0.8f): Boolean {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 10 || height < 10) return false

        var totalOpaqueBorderPixels = 0
        var whiteBorderPixels = 0

        // Define a border margin (e.g., 5% of the size or at least 2 pixels)
        val borderSize = (width * 0.05).toInt().coerceAtLeast(2)

        fun checkPixel(x: Int, y: Int) {
            val color = bitmap.getPixel(x, y)
            val alpha = Color.alpha(color)
            if (alpha >= 50) { // Only count opaque/semi-opaque border pixels
                totalOpaqueBorderPixels++
                if (isPixelWhite(color, tolerance)) {
                    whiteBorderPixels++
                }
            }
        }

        // Sample pixels along the top and bottom borders
        for (x in 0 until width step 2) {
            for (y in 0 until borderSize) {
                checkPixel(x, y)
                checkPixel(x, height - 1 - y)
            }
        }

        // Sample pixels along the left and right borders
        for (y in borderSize until (height - borderSize) step 2) {
            for (x in 0 until borderSize) {
                checkPixel(x, y)
                checkPixel(width - 1 - x, y)
            }
        }

        if (totalOpaqueBorderPixels == 0) return false
        val ratio = whiteBorderPixels.toFloat() / totalOpaqueBorderPixels
        return ratio >= ratioThreshold
    }

    private fun isPixelWhite(color: Int, tolerance: Int): Boolean {
        val alpha = Color.alpha(color)
        if (alpha < 50) {
            return false
        }
        val red = Color.red(color)
        val green = Color.green(color)
        val blue = Color.blue(color)
        return red >= tolerance && green >= tolerance && blue >= tolerance
    }
}
