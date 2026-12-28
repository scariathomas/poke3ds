// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.ui

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object SearchablePickerDialog {
    data class Option(val id: Int, val label: String)

    fun show(
        context: Context,
        title: String,
        options: List<Option>,
        onSelected: (Option) -> Unit
    ) {
        val pad = (16 * context.resources.displayMetrics.density).toInt()
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val search = EditText(context).apply {
            hint = "Search by name or #ID…"
            isSingleLine = true
        }
        val listView = ListView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (380 * context.resources.displayMetrics.density).toInt()
            )
        }
        var filtered = options
        val adapter = ArrayAdapter(
            context,
            android.R.layout.simple_list_item_1,
            filtered.map { "${it.label}  (#${it.id})" }.toMutableList()
        )
        listView.adapter = adapter
        container.addView(search)
        container.addView(listView)

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                filtered = if (q.isEmpty()) options else options.filter {
                    it.label.lowercase().contains(q) || it.id.toString() == q || "#${it.id}".contains(q)
                }
                adapter.clear()
                adapter.addAll(filtered.map { "${it.label}  (#${it.id})" })
                adapter.notifyDataSetChanged()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        listView.setOnItemClickListener { _, _, position, _ ->
            filtered.getOrNull(position)?.let {
                onSelected(it)
                dialog.dismiss()
            }
        }
        dialog.show()
    }
}
