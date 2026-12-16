package com.unciv.ui.components.input

import com.badlogic.gdx.Input
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/** Owner's crash 2026-12-15 (online world map, phone Back key): an actor whose userObject is not ours must not stop key shortcuts */
@RunWith(GdxTestRunner::class)
class ForeignUserObjectTest {
    private fun keyDown(code: Int) = InputEvent().apply { type = InputEvent.Type.keyDown; keyCode = code }

    @Test
    fun aKeyPressPassesAnActorHoldingSomethingElse() {
        val ribbon = Actor().apply { userObject = 1.5f }
        val root = Group().apply { addActor(ribbon) }
        val listener = KeyShortcutListener(sequenceOf(root)) { null }
        assertFalse(listener.keyDown(keyDown(Input.Keys.BACK), Input.Keys.BACK))
    }
}
