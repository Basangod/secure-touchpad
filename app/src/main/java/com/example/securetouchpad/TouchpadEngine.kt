package com.example.securetouchpad

import kotlin.math.abs
import kotlin.math.roundToInt

class TouchpadEngine(
    private val sensitivity: Float = 1.4f,
    private val onSendPacket: (ByteArray) -> Unit
) {
    private var lastX = 0f
    private var lastY = 0f
    private var touchDownTime = 0L
    private var maxPointers = 0
    private var totalMoved = 0f

    fun buildHidReport(buttons: Int = 0, dx: Int = 0, dy: Int = 0, wheel: Int = 0): ByteArray {
        return byteArrayOf(
            buttons.toByte(),
            dx.coerceIn(-127, 127).toByte(),
            dy.coerceIn(-127, 127).toByte(),
            wheel.coerceIn(-127, 127).toByte()
        )
    }

    fun onDown(x: Float, y: Float, timestampMs: Long) {
        lastX = x
        lastY = y
        touchDownTime = timestampMs
        maxPointers = 1
        totalMoved = 0f
    }

    fun onPointerDown(pointerCount: Int) {
        maxPointers = maxOf(maxPointers, pointerCount)
    }

    fun onMove(x: Float, y: Float, pointerCount: Int) {
        val dx = (x - lastX) * sensitivity
        val dy = (y - lastY) * sensitivity
        totalMoved += abs(dx) + abs(dy)
        lastX = x
        lastY = y

        if (pointerCount == 1 && maxPointers == 1) {
            onSendPacket(buildHidReport(dx = dx.roundToInt(), dy = dy.roundToInt()))
        } else if (pointerCount == 2) {
            val scroll = (-dy * 0.25f).roundToInt()
            if (scroll != 0) {
                onSendPacket(buildHidReport(wheel = scroll))
            }
        }
    }

    fun onUp(timestampMs: Long) {
        val duration = timestampMs - touchDownTime
        if (duration < 220L && totalMoved < 20f) {
            if (maxPointers == 1) {
                onSendPacket(buildHidReport(buttons = 1)) // Left click down
                onSendPacket(buildHidReport(buttons = 0)) // Left click up
            } else if (maxPointers == 2) {
                onSendPacket(buildHidReport(buttons = 2)) // Right click down
                onSendPacket(buildHidReport(buttons = 0)) // Right click up
            }
        }
    }
}