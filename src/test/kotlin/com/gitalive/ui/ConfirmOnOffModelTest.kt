package com.gitalive.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import javax.swing.JToggleButton

class ConfirmOnOffModelTest {

    @Test
    fun clickFiresActionWithoutChangingSelectedState() {
        val model = ConfirmOnOffModel()
        val button = JToggleButton()
        button.model = model
        val selectedAtAction = mutableListOf<Boolean>()
        button.addActionListener { selectedAtAction += button.isSelected }

        model.setArmed(true)
        model.setPressed(true)
        model.setPressed(false)

        assertEquals(listOf(false), selectedAtAction)
        assertFalse(button.isSelected)
    }

    @Test
    fun focusLostReleaseWhileConfirmationDialogIsOpenDoesNotFireSecondRequest() {
        val model = ConfirmOnOffModel()
        val button = JToggleButton()
        button.model = model
        var actions = 0
        button.addActionListener {
            actions++
            // The confirmation dialog takes focus while the original release is still on the stack.
            model.setPressed(false)
        }

        model.setArmed(true)
        model.setPressed(true)
        model.setPressed(false)

        assertEquals(1, actions)
        assertFalse(button.isSelected)
    }

    @Test
    fun programmaticStateUpdatesDoNotFireActions() {
        val model = ConfirmOnOffModel()
        val button = JToggleButton()
        button.model = model
        var actions = 0
        button.addActionListener { actions++ }

        button.isSelected = true
        button.isSelected = false

        assertEquals(0, actions)
    }
}
