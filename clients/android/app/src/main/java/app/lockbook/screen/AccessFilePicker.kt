@file:Suppress("ktlint:standard:function-naming")

package app.lockbook.screen

import android.view.LayoutInflater
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.lockbook.R
import app.lockbook.databinding.FileLocationPickerBinding
import app.lockbook.model.ShareTarget
import app.lockbook.model.accessPickerEntries
import app.lockbook.model.visiblePickerEntries
import app.lockbook.ui.CreateFolderAdapter

private fun Set<String>.toggle(id: String) = if (id in this) this - id else this + id

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccessFilePicker(
    targets: List<ShareTarget>,
    username: String,
    initial: Set<String>,
    dismiss: () -> Unit,
    confirm: (Set<String>) -> Unit,
) {
    val entries = remember(targets, username) { accessPickerEntries(targets, username) }
    var selected by rememberSaveable { mutableStateOf(initial) }
    var expanded by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var revealFolder by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val currentTargets by rememberUpdatedState(targets)
    val visible = remember(entries, expanded, query) { visiblePickerEntries(entries, expanded, query) }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = Dp.Unspecified,
        modifier = Modifier.fillMaxWidth(),
        dragHandle = null,
    ) {
        val context = LocalContext.current
        val keyboard = LocalSoftwareKeyboardController.current
        val adapter =
            remember {
                CreateFolderAdapter(
                    onClick = { selected = selected.toggle(it.file.id) },
                    onToggle = { choice ->
                        val id = choice.file.id
                        if (query.isBlank()) {
                            expanded = expanded.toggle(id)
                        } else {
                            val folder = currentTargets.firstOrNull { it.file.id == id }
                            expanded = expanded + folder?.ancestors.orEmpty().map { it.id } + id
                            query = ""
                            revealFolder = id
                            keyboard?.hide()
                        }
                    },
                    multiSelect = true,
                )
            }
        // Use the same search field, tree rows and confirmation area as Create file.
        AndroidView(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f).imePadding(),
            factory = {
                val picker = FileLocationPickerBinding.inflate(LayoutInflater.from(context))
                picker.pickerTitle.isVisible = true
                picker.searchLayout.hint = context.getString(R.string.key_filter)
                picker.folderSearch.setText(query)
                picker.folderSearch.doAfterTextChanged { query = it?.toString().orEmpty() }
                picker.folderList.layoutManager = LinearLayoutManager(context)
                picker.folderList.adapter = adapter
                picker.folderList.itemAnimator = null
                picker.folderList.addOnScrollListener(
                    object : RecyclerView.OnScrollListener() {
                        override fun onScrollStateChanged(
                            recyclerView: RecyclerView,
                            newState: Int,
                        ) {
                            if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                                keyboard?.hide()
                                picker.folderSearch.clearFocus()
                            }
                        }
                    },
                )
                picker.folderPickerError.setText(R.string.key_no_match)
                picker.root
            },
            update = { view ->
                val picker = FileLocationPickerBinding.bind(view)
                picker.selectFolder.setOnClickListener {
                    confirm(selected.intersect(entries.map { it.file.id }.toSet()))
                }
                adapter.showHierarchy = query.isBlank()
                adapter.selectedIds = selected
                val reveal = revealFolder
                if (reveal != null) {
                    picker.folderSearch.text?.clear()
                    picker.folderSearch.clearFocus()
                }
                adapter.submitList(visible) {
                    if (reveal != null && reveal == revealFolder) {
                        val index = visible.indexOfFirst { it.file.id == reveal }
                        if (index >= 0) (picker.folderList.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(index, 0)
                        revealFolder = null
                    }
                }
                picker.folderPickerError.isVisible = visible.isEmpty()
                picker.selectFolder.text = context.getString(R.string.key_confirm_selection, selected.size)
            },
        )
    }
}
