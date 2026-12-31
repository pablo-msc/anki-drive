package com.ankidrive.app

import com.ankidrive.app.anki.DeckInfo
import com.ankidrive.app.ui.DeckTree
import org.junit.Assert.assertEquals
import org.junit.Test

class DeckTreeTest {

    private fun decks(vararg names: String) = names.mapIndexed { i, name -> DeckInfo(i.toLong(), name, 0, 0, 0) }

    @Test
    fun parentsComeBeforeTheirSubdecksAndNumbersCount() {
        val expected = listOf("P", "P::Civil", "P::Civil::2 Intr", "P::Civil::2 Intr::Lei", "P::Civil::10 Prazos", "P::Civil 2", "Z")
        assertEquals(expected, DeckTree.sorted(decks(*expected.reversed().toTypedArray())).map { it.name })
    }

    @Test
    fun searchIgnoresAccentsAndUsesTheFullPath() {
        val all = decks("PROCURADORIA::Processual Civil::3 Jurisdição", "PROCURADORIA::Penal::3 Jurisdição")
        assertEquals(listOf(all[0]), DeckTree.search(all, "civil jurisdicao"))
        assertEquals(all, DeckTree.search(all, " "))
    }

    @Test
    fun titleIsTheLastLevel() {
        val deck = decks("A::B::C").single()
        assertEquals(listOf("C", "A › B", 2), listOf(DeckTree.title(deck), DeckTree.parents(deck), DeckTree.depth(deck)))
    }
}
