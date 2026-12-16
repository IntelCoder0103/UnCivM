package com.unciv.ui.components.input

/**
 * Lets each key press through once: a second key-down before that key's key-up (Android repeats a held or slowly handled
 * Back) is dropped, so one press never closes two screens. Shared by all stages, as the key-up may reach the next screen.
 */
class KeyPressFilter {
    private val held = HashSet<Int>()

    /** True when this key-down is a new press */
    fun down(keyCode: Int): Boolean = held.add(keyCode)

    fun up(keyCode: Int) { held.remove(keyCode) }
}
