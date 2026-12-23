package com.orhapps.godot.appsflyer

/** Allows one SDK start per foreground, as session_gate.h does on iOS. True means call start now. */
internal class SessionGate {
    private var requested = false
    private var ready = false
    private var started = false

    fun requestStart(): Boolean {
        requested = true
        return release()
    }

    fun onSessionReady(): Boolean {
        ready = true
        return release()
    }

    fun onBackground() {
        ready = false
        started = false
    }

    private fun release(): Boolean {
        if (!requested || !ready || started) return false
        ready = false
        started = true
        return true
    }
}
