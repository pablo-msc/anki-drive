package com.ankidrive.app.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.ankidrive.app.R
import com.ankidrive.app.anki.DeckInfo
import com.ankidrive.app.databinding.DialogDecksBinding
import com.ankidrive.app.databinding.ItemDeckBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Lista de baralhos com busca. Sem busca, os sub-baralhos aparecem recuados abaixo do principal. */
internal object DeckPicker {

    private const val MAX_INDENT_LEVELS = 5

    fun show(activity: Activity, decks: List<DeckInfo>, selectedId: Long?, onPicked: (DeckInfo) -> Unit) {
        val binding = DialogDecksBinding.inflate(activity.layoutInflater)
        val adapter = DeckAdapter(activity, selectedId)
        adapter.addAll(decks)
        binding.listDecks.adapter = adapter
        binding.listDecks.emptyView = binding.tvNoDecks
        decks.indexOfFirst { it.id == selectedId }.takeIf { it > 0 }?.let { binding.listDecks.setSelection(it) }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.choose_deck)
            .setView(binding.root)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        binding.etSearchDeck.doAfterTextChanged { query ->
            adapter.searching = !query.isNullOrBlank()
            adapter.setNotifyOnChange(false)
            adapter.clear()
            adapter.addAll(DeckTree.search(decks, query?.toString().orEmpty()))
            adapter.notifyDataSetChanged()
        }
        binding.listDecks.setOnItemClickListener { _, _, position, _ ->
            adapter.getItem(position)?.let(onPicked)
            dialog.dismiss()
        }
        dialog.show()
    }

    private class DeckAdapter(private val activity: Activity, private val selectedId: Long?) :
        ArrayAdapter<DeckInfo>(activity, 0) {

        /** Na busca o recuo não ajuda, porque o baralho principal pode não estar na lista. */
        var searching = false

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView?.let(ItemDeckBinding::bind) ?: ItemDeckBinding.inflate(activity.layoutInflater, parent, false)
            val deck = getItem(position) ?: return row.root
            val density = activity.resources.displayMetrics.density
            val indent = if (searching) 0 else DeckTree.depth(deck).coerceAtMost(MAX_INDENT_LEVELS)
            row.root.setPaddingRelative(((16 + 16 * indent) * density).toInt(), row.root.paddingTop, row.root.paddingEnd, row.root.paddingBottom)

            row.tvDeckName.text = (if (deck.id == selectedId) "✓ " else "") + DeckTree.title(deck)
            val parents = DeckTree.parents(deck)
            row.tvDeckParents.text = parents
            row.tvDeckParents.isVisible = searching && parents.isNotEmpty()
            row.tvDeckDue.text = if (deck.totalDue > 0) deck.totalDue.toString() else ""
            row.root.contentDescription = listOf(DeckTree.title(deck), parents, "${deck.totalDue} para hoje")
                .filter { it.isNotEmpty() }.joinToString(", ")
            row.tvDeckName.alpha = if (deck.totalDue > 0) 1f else 0.6f
            return row.root
        }
    }
}
