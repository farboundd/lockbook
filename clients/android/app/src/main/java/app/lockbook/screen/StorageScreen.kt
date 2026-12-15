@file:Suppress("ktlint:standard:no-wildcard-imports", "ktlint:standard:function-naming")

package app.lockbook.screen

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lockbook.R
import app.lockbook.model.*
import app.lockbook.ui.DeleteFilesDialogFragment
import app.lockbook.util.getIconResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lockbook.File
import net.lockbook.Lb
import net.lockbook.LbError
import net.lockbook.Usage
import kotlin.math.abs

private enum class Breakdown(
    val title: Int,
) {
    Folders(R.string.storage_folders),
    Types(R.string.storage_types),
    Largest(R.string.storage_largest),
    Unsynced(R.string.storage_unsynced),
}

private fun bytes(value: Long) = Lb.bytesToHuman(value)

private fun signed(value: Long) = (if (value < 0) "−" else "+") + bytes(abs(value))

@Composable
internal fun SettingsActivity.StorageScreen(
    info: SettingsInfo?,
    close: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Breakdown.Folders) }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<StorageReport?>(null) }
    var local by remember { mutableStateOf<Usage?>(null) }
    val snapshot by FileMetadataStore.snapshots.collectAsState()
    LaunchedEffect(snapshot, retry, info) {
        error = null
        try {
            val tree = snapshot ?: FileMetadataStore.awaitLoaded()
            val result =
                withContext(Dispatchers.IO) {
                    StorageReport(tree.root.id, tree.files, Lb.getUsageBreakdown()) to Lb.getUsage()
                }
            report = result.first
            local = result.second
        } catch (e: LbError) {
            error = e.msg
        }
    }
    val data = report
    val focus = folder?.let { data?.row(it)?.file }
    val nested = tab == Breakdown.Folders && focus != null && !focus.isRoot
    val back: () -> Unit = { if (nested) folder = focus?.parent else close() }
    PageTitle(getString(R.string.storage_title), back)
    val state = rememberLazyListState()
    var lastLocation by remember { mutableStateOf(tab to folder) }
    LaunchedEffect(tab, folder) {
        val location = tab to folder
        if (location != lastLocation) state.scrollToItem(0)
        lastLocation = location
    }
    val rows =
        remember(data, tab, focus) {
            when (tab) {
                Breakdown.Folders -> data?.children(focus?.id ?: data.root)
                Breakdown.Types -> data?.types
                Breakdown.Largest -> data?.largest
                Breakdown.Unsynced -> data?.changes
            }.orEmpty()
        }
    val changes = tab == Breakdown.Unsynced
    val max =
        rows
            .firstOrNull()
            ?.size
            ?.let { if (changes) abs(it.delta) else it.local }
            ?.coerceAtLeast(1) ?: 1L
    LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(3.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
        item { (local ?: info?.usage)?.let { StorageSummary(it) } }
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Breakdown.entries.forEach { option ->
                    FilterChip(tab == option, { tab = option }, label = { Text(getString(option.title)) }, shape = CircleShape)
                }
            }
        }
        error?.let { message ->
            item {
                Text(message)
                TextButton(onClick = { retry++ }) { Text(getString(R.string.key_retry)) }
            }
        }
        if (data == null) {
            if (error == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            return@LazyColumn
        }
        if (nested) {
            item {
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = back).padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_baseline_arrow_back_24), getString(R.string.back))
                    Text(data.path(focus.id), Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmall)
                    Text(bytes(data.row(focus.id)?.size?.local ?: 0L))
                }
            }
        }
        if (rows.isEmpty()) {
            item {
                Text(
                    getString(if (changes) R.string.storage_done else R.string.storage_empty),
                    Modifier.padding(16.dp),
                )
            }
        }
        itemsIndexed(rows, key = { _, row -> row.file?.id ?: row.kind.name }) { index, row ->
            StorageItem(row, data, tab, max, groupedShape(index, rows.lastIndex), delete = { file ->
                if (supportFragmentManager.findFragmentByTag(DeleteFilesDialogFragment.DELETE_FILES_DIALOG_FRAGMENT) == null) {
                    DeleteFilesDialogFragment.newInstance(listOf(file)).show(
                        supportFragmentManager,
                        DeleteFilesDialogFragment.DELETE_FILES_DIALOG_FRAGMENT,
                    )
                }
            }) { file ->
                if (file.type == File.FileType.Folder) {
                    folder = file.id
                    tab = Breakdown.Folders
                } else {
                    startActivity(
                        Intent(this@StorageScreen, MainScreenActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                            .putExtra(MainScreenActivity.STORAGE_DOCUMENT, file.id),
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageSummary(usage: Usage) {
    val used = usage.local.exact
    val cap = usage.dataCap?.exact
    val added = usage.added.exact
    val freed = usage.freed.exact
    val scale = maxOf(used + freed, cap ?: 0L, 1L)
    val primary = MaterialTheme.colorScheme.primary
    val addedColor = MaterialTheme.colorScheme.onSurface
    val freedColor = MaterialTheme.colorScheme.outline
    val over = MaterialTheme.colorScheme.error
    Surface(shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (cap == null) {
                    stringResource(R.string.storage_used, usage.local.readable)
                } else {
                    stringResource(R.string.usage_amount, usage.local.readable, usage.dataCap.readable)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            val track = MaterialTheme.colorScheme.surfaceContainerHighest
            Canvas(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape)) {
                drawRect(track)

                fun segment(
                    from: Long,
                    to: Long,
                    color: Color,
                ) {
                    if (to <= from) return
                    drawRect(
                        color,
                        androidx.compose.ui.geometry
                            .Offset(size.width * from / scale, 0f),
                        androidx.compose.ui.geometry
                            .Size(size.width * (to - from) / scale, size.height),
                    )
                }
                segment(0, used - added, primary)
                segment(used - added, used, addedColor)
                segment(used, used + freed, freedColor)
                if (cap != null) segment(cap, used, over)
            }
            StorageLegend(primary, R.string.storage_synced, usage.synced.readable)
            if (added > 0) StorageLegend(addedColor, R.string.storage_unsynced, signed(added))
            if (freed > 0) StorageLegend(freedColor, R.string.storage_freed, signed(-freed))
            if (cap != null) {
                Text(
                    stringResource(if (used > cap) R.string.storage_over else R.string.storage_free, bytes(abs(cap - used))),
                    color = if (used > cap) over else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StorageLegend(
    color: Color,
    label: Int,
    amount: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(amount, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun StorageItem(
    row: StorageRow,
    report: StorageReport,
    tab: Breakdown,
    max: Long,
    shape: RoundedCornerShape,
    delete: (File) -> Unit,
    open: (File) -> Unit,
) {
    val file = row.file
    val size = row.size
    val changes = tab == Breakdown.Unsynced
    val count = if (file?.type == File.FileType.Folder) (size.count - 1).coerceAtLeast(0) else size.count
    val detail =
        when {
            file == null -> {
                pluralStringResource(R.plurals.storage_items, count, count)
            }

            changes -> {
                val label =
                    when {
                        size.local == 0L -> R.string.storage_moved
                        size.synced == 0L || (file.type != File.FileType.Folder && size.synced <= 1000L) -> R.string.storage_new
                        else -> R.string.storage_edited
                    }
                stringResource(label) + " · " + report.path(file.parent)
            }

            tab == Breakdown.Largest -> {
                report.path(file.parent)
            }

            file.type == File.FileType.Folder -> {
                pluralStringResource(R.plurals.storage_items, count, count)
            }

            else -> {
                null
            }
        }
    val amount = if (changes) abs(size.delta) else size.local
    Surface(shape = shape) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = file != null) {
                    file?.let(open)
                }.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(file?.getIconResource() ?: if (changes) R.drawable.ic_outline_delete_24 else row.kind.icon),
                null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    file?.name ?: stringResource(if (changes) R.string.storage_deleted else row.kind.label),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium,
                )
                if (detail !=
                    null
                ) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(Modifier.fillMaxWidth().height(4.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
                    Box(
                        Modifier
                            .fillMaxWidth(
                                amount.toFloat() / max,
                            ).fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                if (!changes) Text(bytes(amount), style = MaterialTheme.typography.labelLarge)
                if (size.delta !=
                    0L
                ) {
                    Text(signed(size.delta), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (file != null && !file.isRoot && size.local > 0 && file.owner == AccountStore.username) {
                IconButton(onClick = { delete(file) }) {
                    Icon(
                        painterResource(R.drawable.ic_outline_delete_24),
                        stringResource(R.string.storage_delete, file.name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
