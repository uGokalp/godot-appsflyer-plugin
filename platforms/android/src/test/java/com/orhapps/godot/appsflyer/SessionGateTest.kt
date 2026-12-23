package com.orhapps.godot.appsflyer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionGateTest {
    private val gate = SessionGate()

    @Test
    fun `waits for both the game and the SDK in either order`() {
        assertFalse(gate.onSessionReady())
        assertTrue(gate.requestStart())
        val other = SessionGate()
        assertFalse(other.requestStart())
        assertTrue(other.onSessionReady())
    }

    @Test
    fun `starts once per foreground`() {
        gate.requestStart()
        assertTrue(gate.onSessionReady())
        assertFalse(gate.onSessionReady())
        assertFalse(gate.requestStart())
        gate.onBackground()
        assertTrue(gate.onSessionReady())
    }

    @Test
    fun `readiness from the last foreground does not start the next one`() {
        gate.onSessionReady()
        gate.onBackground()
        assertFalse(gate.requestStart())
    }
}
