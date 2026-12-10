package com.example.securetouchpad

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TouchpadEngineTest {

    @Test
    fun `HID report clamps extreme deltas to signed byte limits`() {
        val engine = TouchpadEngine(onSendPacket = {})
        val report = engine.buildHidReport(buttons = 0, dx = 500, dy = -300, wheel = 150)

        // Expected: [0, 127, -127, 127]
        assertArrayEquals(byteArrayOf(0, 127, -127, 127), report)
    }

    @Test
    fun `single finger swipe emits scaled dx and dy movement packet`() {
        val sentPackets = mutableListOf<ByteArray>()
        val engine = TouchpadEngine(sensitivity = 1.5f) { sentPackets.add(it) }

        engine.onDown(100f, 100f, timestampMs = 1000L)
        engine.onMove(110f, 120f, pointerCount = 1)

        assertEquals(1, sentPackets.size)
        // dx = 10 * 1.5 = 15, dy = 20 * 1.5 = 30
        assertArrayEquals(byteArrayOf(0, 15, 30, 0), sentPackets[0])
    }

    @Test
    fun `quick single finger tap emits left click press and release`() {
        val sentPackets = mutableListOf<ByteArray>()
        val engine = TouchpadEngine { sentPackets.add(it) }

        engine.onDown(50f, 50f, timestampMs = 1000L)
        engine.onUp(timestampMs = 1100L) // 100ms duration (< 220ms)

        assertEquals(2, sentPackets.size)
        assertArrayEquals(byteArrayOf(1, 0, 0, 0), sentPackets[0]) // Left Down
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), sentPackets[1]) // Left Up
    }

    @Test
    fun `quick two finger tap emits right click press and release`() {
        val sentPackets = mutableListOf<ByteArray>()
        val engine = TouchpadEngine { sentPackets.add(it) }

        engine.onDown(50f, 50f, timestampMs = 1000L)
        engine.onPointerDown(pointerCount = 2)
        engine.onUp(timestampMs = 1120L)

        assertEquals(2, sentPackets.size)
        assertArrayEquals(byteArrayOf(2, 0, 0, 0), sentPackets[0]) // Right Down
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), sentPackets[1]) // Right Up
    }

    @Test
    fun `two finger vertical drag emits scroll wheel packets instead of cursor movement`() {
        val sentPackets = mutableListOf<ByteArray>()
        val engine = TouchpadEngine(sensitivity = 1.0f) { sentPackets.add(it) }

        engine.onDown(100f, 200f, timestampMs = 1000L)
        engine.onPointerDown(pointerCount = 2)
        engine.onMove(100f, 160f, pointerCount = 2) // dy = -40 -> scroll = +10

        assertEquals(1, sentPackets.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 10), sentPackets[0])
    }
}