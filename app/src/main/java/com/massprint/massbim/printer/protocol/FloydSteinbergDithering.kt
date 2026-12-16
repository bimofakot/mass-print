package com.massprint.massbim.printer.protocol

/**
 * Pure Kotlin Floyd-Steinberg 1-bit error diffusion dithering for thermal printers
 * (58mm = 384 dots / 48 bytes per row, 80mm = 576 dots / 72 bytes per row).
 * Supports carrying residual row error across 256 px strip boundaries so there are no seams.
 */
object FloydSteinbergDithering {

    const val DOTS_58MM = 384
    const val DOTS_80MM = 576

    /**
     * @param pixels ARGB pixel array of size [width * height]
     * @param targetDotsWidth Output width in thermal dots (384 for 58mm, 576 for 80mm)
     * @param carryErrorRow Optional FloatArray of size [targetDotsWidth] carried across strips
     * @param invertPolarity If true, 0 = black dot and 1 = white (used by TSPL BITMAP mode)
     */
    fun ditherTo1BitPacked(
        pixels: IntArray,
        width: Int,
        height: Int,
        targetDotsWidth: Int,
        carryErrorRow: FloatArray? = null,
        invertPolarity: Boolean = false,
    ): ByteArray {
        val safeTargetW = targetDotsWidth.coerceAtLeast(8)
        val bytesPerRow = (safeTargetW + 7) / 8
        val output = ByteArray(bytesPerRow * height)
        if (invertPolarity) {
            output.fill(0xFF.toByte())
        }
        if (width <= 0 || height <= 0 || pixels.isEmpty()) return output

        var currErrors = carryErrorRow ?: FloatArray(safeTargetW)
        var nextErrors = FloatArray(safeTargetW)

        for (y in 0 until height) {
            nextErrors.fill(0f)
            val srcRowOffset = y * width
            val dstRowOffset = y * bytesPerRow

            for (x in 0 until safeTargetW) {
                val srcX = ((x.toLong() * width) / safeTargetW).toInt().coerceIn(0, width - 1)
                val color = pixels[srcRowOffset + srcX]
                val r = (color ushr 16) and 0xFF
                val g = (color ushr 8) and 0xFF
                val b = color and 0xFF
                val lum = ((77 * r + 150 * g + 29 * b) shr 8).toFloat()

                val oldVal = (lum + currErrors[x]).coerceIn(0f, 255f)
                val newVal = if (oldVal < 128f) 0f else 255f
                val quantError = oldVal - newVal

                val isBlackDot = newVal == 0f
                val byteIdx = dstRowOffset + (x ushr 3)
                val bitMask = 0x80 ushr (x and 7)
                if (!invertPolarity) {
                    if (isBlackDot) {
                        output[byteIdx] = (output[byteIdx].toInt() or bitMask).toByte()
                    }
                } else {
                    if (isBlackDot) {
                        output[byteIdx] = (output[byteIdx].toInt() and bitMask.inv()).toByte()
                    }
                }

                // Distribute Floyd-Steinberg error weights: 7/16, 3/16, 5/16, 1/16
                if (x + 1 < safeTargetW) {
                    currErrors[x + 1] += quantError * (7f / 16f)
                }
                if (x - 1 >= 0) {
                    nextErrors[x - 1] += quantError * (3f / 16f)
                }
                nextErrors[x] += quantError * (5f / 16f)
                if (x + 1 < safeTargetW) {
                    nextErrors[x + 1] += quantError * (1f / 16f)
                }
            }

            // Swap rows and preserve final row error back into carryErrorRow if provided
            if (y == height - 1 && carryErrorRow != null) {
                System.arraycopy(nextErrors, 0, carryErrorRow, 0, safeTargetW)
            } else {
                val tmp = currErrors
                currErrors = nextErrors
                nextErrors = tmp
            }
        }

        return output
    }
}
