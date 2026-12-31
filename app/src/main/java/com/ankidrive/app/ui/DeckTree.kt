package com.ankidrive.app.ui

import com.ankidrive.app.anki.DeckInfo
import java.text.Normalizer

/** Ordem, recuo e busca da lista de baralhos do celular. */
internal object DeckTree {

    private const val SEPARATOR = "::"
    private val NUMBERS = Regex("""\d+""")
    private val ACCENTS = Regex("""\p{Mn}+""")

    fun levels(name: String): List<String> = name.split(SEPARATOR)

    fun title(deck: DeckInfo): String = levels(deck.name).last()

    fun parents(deck: DeckInfo): String = levels(deck.name).dropLast(1).joinToString(" › ")

    fun depth(deck: DeckInfo): Int = levels(deck.name).size - 1

    /** Cada baralho logo antes dos seus sub-baralhos, com "2" antes de "10". */
    fun sorted(decks: List<DeckInfo>): List<DeckInfo> =
        decks.map { deck -> levels(deck.name).map(::sortKey) to deck }
            .sortedWith { a, b -> compareLevels(a.first, b.first) }
            .map { it.second }

    /** Baralhos que têm todas as palavras de [query] no caminho, sem diferenciar acentos. */
    fun search(decks: List<DeckInfo>, query: String): List<DeckInfo> {
        val words = plain(query).split(' ').filter { it.isNotBlank() }
        return if (words.isEmpty()) decks else decks.filter { deck -> plain(deck.name).let { name -> words.all { it in name } } }
    }

    private fun plain(text: String): String =
        ACCENTS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase()

    private fun sortKey(level: String): String = NUMBERS.replace(plain(level)) { it.value.trimStart('0').padStart(12, '0') }

    private fun compareLevels(a: List<String>, b: List<String>): Int {
        for (i in 0 until minOf(a.size, b.size)) a[i].compareTo(b[i]).let { if (it != 0) return it }
        return a.size - b.size
    }
}
