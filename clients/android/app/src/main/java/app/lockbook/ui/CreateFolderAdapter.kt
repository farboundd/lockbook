package app.lockbook.ui

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import app.lockbook.R
import app.lockbook.databinding.CreateFileFolderItemBinding
import app.lockbook.model.FolderChoice
import app.lockbook.util.getIconResource
import com.google.android.material.color.MaterialColors

class CreateFolderAdapter(
    private val onClick: (FolderChoice) -> Unit,
    private val onToggle: (FolderChoice) -> Unit,
    private val multiSelect: Boolean = false,
) : ListAdapter<FolderChoice, CreateFolderAdapter.ViewHolder>(Diff) {
    var selectedIds: Set<String> = emptySet()
        set(value) {
            if (field == value) return
            val changed = (field - value) + (value - field)
            field = value
            currentList.forEachIndexed { index, item -> if (item.file.id in changed) notifyItemChanged(index) }
        }

    var showHierarchy: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            notifyItemRangeChanged(0, itemCount)
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): ViewHolder =
        ViewHolder(
            CreateFileFolderItemBinding.inflate(LayoutInflater.from(parent.context), parent, false),
        )

    override fun onBindViewHolder(
        holder: ViewHolder,
        position: Int,
    ) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: CreateFileFolderItemBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(choice: FolderChoice) {
            val selected = choice.file.id in selectedIds
            binding.itemSelected.isVisible = multiSelect
            if (multiSelect) {
                binding.itemSelected.contentDescription = choice.file.name
                binding.itemSelected.isChecked = selected
                binding.itemSelected.setOnClickListener { onClick(choice) }
            }
            binding.root.isSelected = selected
            binding.folderName.text = if (choice.file.isRoot) binding.root.context.getString(R.string.home) else choice.file.name
            binding.folderPath.text = choice.path
            binding.folderPath.isVisible = !showHierarchy
            binding.folderIcon.setImageResource(choice.file.getIconResource())
            val density = binding.root.resources.displayMetrics.density
            binding.folderContent.setPadding(
                ((16 + if (showHierarchy) minOf(choice.depth, MAX_INDENT_DEPTH) * (if (multiSelect) 12 else 20) else 0) * density).toInt(),
                binding.folderContent.paddingTop,
                binding.folderContent.paddingRight,
                binding.folderContent.paddingBottom,
            )
            val isFolder = choice.file.type == net.lockbook.File.FileType.Folder
            binding.folderExpand.isVisible = (showHierarchy || multiSelect) && isFolder && choice.hasChildren
            binding.folderExpand.rotation = if (choice.isExpanded) 90f else 0f
            binding.folderExpand.setOnClickListener(
                if (isFolder && choice.hasChildren) View.OnClickListener { onToggle(choice) } else null,
            )
            val selectable = multiSelect || isFolder
            binding.root.alpha = if (selectable) 1f else 0.4f
            binding.root.isClickable = selectable
            binding.root.isFocusable = selectable
            binding.root.setCardBackgroundColor(
                ColorStateList.valueOf(
                    MaterialColors.getColor(
                        binding.root,
                        if (selected) {
                            com.google.android.material.R.attr.colorSecondaryContainer
                        } else {
                            com.google.android.material.R.attr.colorSurfaceContainerLow
                        },
                    ),
                ),
            )
            // Opening a folder to inspect its contents must not grant access to the whole subtree.
            binding.root.setOnClickListener(
                when {
                    !selectable -> null
                    multiSelect && binding.folderExpand.isVisible -> View.OnClickListener { onToggle(choice) }
                    else -> View.OnClickListener { onClick(choice) }
                },
            )
        }
    }

    private object Diff : DiffUtil.ItemCallback<FolderChoice>() {
        override fun areItemsTheSame(
            oldItem: FolderChoice,
            newItem: FolderChoice,
        ): Boolean = oldItem.file.id == newItem.file.id

        override fun areContentsTheSame(
            oldItem: FolderChoice,
            newItem: FolderChoice,
        ): Boolean = oldItem == newItem
    }

    private companion object {
        const val MAX_INDENT_DEPTH = 3
    }
}
