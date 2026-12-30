package com.ankidrive.app

import com.ankidrive.app.anki.shortDeckNames
import org.junit.Assert.assertEquals
import org.junit.Test

class ShortDeckNamesTest {

    @Test
    fun onlyTheLastLevelIsShown() {
        assertShort("Default" to "Default", "0_Med" to "0_Med", "0_Med::ANZCA::2_Primary::05 Respiratory System" to "05 Respiratory System")
    }

    @Test
    fun equalNamesKeepTheParentThatTellsThemApart() {
        assertShort(
            "A::Primary::Suspended" to "Primary \u203a Suspended",
            "A::Final::Suspended" to "Final \u203a Suspended",
            "B::X::Notes" to "B \u203a X \u203a Notes",
            "C::X::Notes" to "C \u203a X \u203a Notes",
            "Renal" to "Renal",
            "A::Renal" to "A \u203a Renal"
        )
    }

    private fun assertShort(vararg expected: Pair<String, String>) =
        assertEquals(expected.toMap(), shortDeckNames(expected.map { it.first }))
}
