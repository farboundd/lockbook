@file:Suppress("ktlint:standard:no-wildcard-imports", "ktlint:standard:function-naming")

package app.lockbook.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lockbook.R
import app.lockbook.model.*
import app.lockbook.util.getIconResource
import net.lockbook.File.ShareMode

@Composable
internal fun SettingsActivity.AccessKeysScreen(
    model: AccessKeysViewModel,
    parent: String,
    shareId: String?,
    info: SettingsInfo?,
    close: () -> Unit,
) {
    val snapshot by FileMetadataStore.snapshots.collectAsState()
    LaunchedEffect(snapshot, model.loaded) {
        if (model.loaded) snapshot?.let { model.updateTargets(it) }
    }
    SettingsTransition(model.page, depth = {
        when (it) {
            KeyPage.List -> 0
            KeyPage.Create, KeyPage.Details -> 1
            KeyPage.Add, KeyPage.Created -> 2
        }
    }) { page ->
        val title =
            when (page) {
                KeyPage.List -> getString(R.string.access_keys)
                KeyPage.Create -> getString(R.string.key_create)
                KeyPage.Created -> getString(R.string.key_created)
                KeyPage.Add -> getString(R.string.key_share_more)
                KeyPage.Details -> model.name
            }
        PageTitle(title) {
            if (!model.busy) {
                when {
                    page == KeyPage.Add -> model.details(model.name)
                    shareId != null || page == KeyPage.List -> close()
                    else -> model.list()
                }
            }
        }
        if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        model.pendingSync?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = model::retrySync, enabled = !model.busy) { Text(getString(R.string.key_retry)) }
        }
        model.loadError?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { model.load(shareId) }) { Text(getString(R.string.key_retry)) }
        }
        val premium =
            info
                ?.usage
                ?.dataCap
                ?.exact
                ?.let { it == PAID_TIER_USAGE_BYTES }
        when (page) {
            KeyPage.List -> {
                if (shareId == null) KeyOverview(model, parent, premium)
            }

            KeyPage.Create -> {
                if (premium == false) {
                    UpgradeKeys()
                } else {
                    if (premium == null && !loadingUsage) {
                        TextButton(onClick = ::refreshUsage) { Text(getString(R.string.key_retry)) }
                    }
                    GrantForm(model, parent, shareId, premium == true)
                }
            }

            KeyPage.Add -> {
                GrantForm(model, parent, shareId)
            }

            KeyPage.Created, KeyPage.Details -> {
                KeyDetails(model, parent, shareId, page == KeyPage.Created, close)
            }
        }
    }
}

@Composable
private fun SettingsActivity.UpgradeKeys() {
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(R.drawable.ic_access_key), null, Modifier.size(32.dp))
            Text(getString(R.string.key_plan), style = MaterialTheme.typography.titleLarge)
            Text(getString(R.string.key_explain))
            Button(onClick = ::upgradeAccount) { Text(getString(R.string.upgrade_now)) }
        }
    }
}

@Composable
private fun SectionTitle(label: Int) {
    Text(
        stringResource(label),
        Modifier.padding(start = 6.dp, top = 12.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SettingsActivity.KeyOverview(
    model: AccessKeysViewModel,
    parent: String,
    premium: Boolean?,
) {
    val byName =
        remember(model.targets, parent) {
            model.targets
                .flatMap { target ->
                    target.file.shares
                        .filter { it.sharedBy == parent }
                        .map { it.sharedWith to target }
                }.groupBy({ it.first }, { it.second })
        }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (model.names.isNotEmpty()) {
            item { SectionTitle(R.string.key_yours) }
            items(model.names, key = { it }) { name ->
                val shares = byName[name].orEmpty()
                Surface(onClick = { model.details(name) }, enabled = !model.busy, shape = RoundedCornerShape(18.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.ic_access_key), null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                when (shares.size) {
                                    0 -> getString(R.string.key_none)
                                    1 -> shares.first().path + " · " + modeText(shares.first().direct(name)!!.mode)
                                    else -> getString(R.string.key_count, shares.size)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(painterResource(R.drawable.ic_baseline_keyboard_arrow_right_24), null)
                    }
                }
            }
        }
        item { SectionTitle(R.string.key_setup) }
        item { AgentCard { model.create("agent") } }
        item {
            Group(
                listOf(
                    Setting(
                        getString(R.string.key_script),
                        R.drawable.ic_md_code_24,
                        getString(R.string.key_script_summary),
                    ) { model.create("automation") },
                    Setting(
                        getString(R.string.key_device),
                        R.drawable.ic_outline_lock_person_24,
                        getString(R.string.key_device_summary),
                    ) { model.create("work") },
                ),
                null,
                "",
            )
            if (premium == false) {
                Text(getString(R.string.key_premium), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = ::upgradeAccount, modifier = Modifier.fillMaxWidth()) { Text(getString(R.string.upgrade_now)) }
            } else {
                Button(onClick = { model.create() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(painterResource(R.drawable.ic_access_key), null)
                    Spacer(Modifier.width(10.dp))
                    Text(getString(R.string.key_create))
                }
            }
        }
    }
}

@Composable
private fun GrantForm(
    model: AccessKeysViewModel,
    parent: String,
    shareId: String?,
    canCreate: Boolean = true,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val new = model.page == KeyPage.Create && model.name.isEmpty()
    val username = if (new) "$parent+${model.label}" else model.name
    val existing = new && username in model.names
    val valid = username.length <= 32 && model.label.matches(Regex("[a-z0-9_.@-]+"))
    val selected = remember(model.targets, model.selected) { model.targets.filter { it.file.id in model.selected } }
    if (picking) {
        AccessFilePicker(model.targets, username, model.selected, dismiss = { picking = false }) {
            model.selected = it
            picking = false
        }
    }
    Column {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (new) {
                if (shareId != null && model.names.isNotEmpty()) {
                    item {
                        SectionTitle(R.string.key_use_existing)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            model.names.forEach { candidate ->
                                AssistChip(onClick = { model.details(candidate) }, enabled = !model.busy, label = { Text(candidate) })
                            }
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        model.label,
                        { model.label = it.lowercase() },
                        Modifier.fillMaxWidth(),
                        enabled = !model.busy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.key_label)) },
                        prefix = { Text("$parent+") },
                        isError = model.label.isNotEmpty() && !valid,
                        supportingText = {
                            Text(
                                stringResource(
                                    if (model.label.isNotEmpty() &&
                                        !valid
                                    ) {
                                        R.string.key_invalid
                                    } else {
                                        R.string.key_hint
                                    },
                                ),
                            )
                        },
                    )
                }
            } else {
                item { Text(username, style = MaterialTheme.typography.titleMedium) }
            }
            if (existing) {
                item {
                    OutlinedButton(onClick = { model.details(username) }) { Text(stringResource(R.string.key_existing, username)) }
                }
            } else {
                item {
                    SectionTitle(R.string.key_access)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(false, true).forEach { edit ->
                            FilterChip(
                                selected = model.write == edit,
                                onClick = { model.write = edit },
                                enabled = !model.busy,
                                label = { Text(stringResource(if (edit) R.string.key_edit else R.string.key_view)) },
                            )
                        }
                    }
                }
                if (shareId == null) {
                    item {
                        OutlinedButton(
                            onClick = { picking = true },
                            enabled = !model.busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(painterResource(R.drawable.ic_baseline_folder_24), null)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.key_select))
                        }
                    }
                }
                items(selected, key = { it.file.id }) { item ->
                    val inherited = item.inherited(username)
                    Surface(shape = RoundedCornerShape(14.dp)) {
                        ListItem(
                            headlineContent = { Text(item.file.name) },
                            leadingContent = { Icon(painterResource(item.file.getIconResource()), null) },
                            supportingContent = {
                                Column {
                                    Text(item.path.substringBeforeLast('/').ifEmpty { "/" })
                                    inherited?.let { Text(stringResource(R.string.key_inherited, modeText(it.second), it.first)) }
                                }
                            },
                            trailingContent = {
                                if (shareId == null) {
                                    IconButton(onClick = { model.selected = model.selected - item.file.id }, enabled = !model.busy) {
                                        Icon(
                                            painterResource(R.drawable.ic_outline_clear_24),
                                            stringResource(R.string.key_unselect, item.file.name),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
        if (!existing) {
            if (shareId == null && model.selected.isNotEmpty()) {
                Text(stringResource(R.string.key_selected, model.selected.size), style = MaterialTheme.typography.labelLarge)
            }
            Button(
                onClick = model::submit,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                enabled = !model.busy && model.loaded && model.selected.isNotEmpty() && (!new || (valid && canCreate)),
            ) {
                Text(
                    stringResource(
                        when {
                            new -> R.string.key_create
                            model.error != null -> R.string.key_retry
                            else -> R.string.key_share
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun modeText(mode: ShareMode) = stringResource(if (mode == ShareMode.Write) R.string.key_edit else R.string.key_view)

@Composable
private fun SettingsActivity.KeyDetails(
    model: AccessKeysViewModel,
    parent: String,
    shareId: String?,
    created: Boolean,
    close: () -> Unit,
) {
    val name = model.name
    var reveal by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<ShareTarget?>(null) }
    val shares = remember(model.targets, name) { model.targets.filter { it.direct(name)?.sharedBy == parent } }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (created) {
            item {
                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(painterResource(R.drawable.ic_access_key), null)
                        Text(name, style = MaterialTheme.typography.titleLarge)
                        Text(getString(R.string.key_credentials, name))
                        Button(onClick = { exportSecret(name) }, enabled = !model.busy) { Text(getString(R.string.key_copy)) }
                        TextButton(
                            onClick = { exportSecret(name) { reveal = it } },
                            enabled = !model.busy,
                        ) { Text(getString(R.string.key_reveal)) }
                    }
                }
            }
        }
        item {
            SectionTitle(R.string.key_shared)
            if (shares.isEmpty() && !model.busy) Text(getString(R.string.key_none), Modifier.padding(8.dp))
        }
        items(shares, key = { it.file.id }) { item ->
            val inherited = item.inherited(name)
            val direct = modeText(item.direct(name)!!.mode)
            Surface(shape = RoundedCornerShape(16.dp)) {
                ListItem(
                    leadingContent = {
                        Icon(painterResource(item.file.getIconResource()), null)
                    },
                    headlineContent = { Text(item.path) },
                    supportingContent = {
                        Column {
                            Text(direct)
                            inherited?.let { Text(getString(R.string.key_inherited, modeText(it.second), it.first)) }
                        }
                    },
                    trailingContent = { if (!created) Icon(painterResource(R.drawable.ic_outline_edit_24), null) },
                    modifier = Modifier.clickable(enabled = !created && !model.busy) { edit = item },
                )
            }
        }
        if (created) {
            item { Button(onClick = close, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) { Text(getString(R.string.done)) } }
        } else {
            if (shareId == null || shares.none { it.file.id == shareId }) {
                item {
                    OutlinedButton(onClick = { model.add(shareId) }, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) {
                        Text(getString(if (shareId == null) R.string.key_share_more else R.string.key_add_current))
                    }
                }
            }
            item {
                SectionTitle(R.string.key_sign_in)
                Group(
                    listOf(
                        Setting(
                            getString(R.string.key_copy),
                            R.drawable.baseline_content_copy_24,
                            enabled = !model.busy,
                        ) { exportSecret(name) },
                        Setting(getString(R.string.key_reveal), R.drawable.ic_access_key, enabled = !model.busy) {
                            exportSecret(name) {
                                reveal =
                                    it
                            }
                        },
                        Setting(
                            getString(R.string.key_phrase),
                            R.drawable.ic_baseline_text_format_24,
                            enabled = !model.busy,
                        ) { exportSecret(name, phrase = true) },
                    ),
                    null,
                    "",
                )
                TextButton(onClick = { deleting = true }, enabled = !model.busy) {
                    Text(getString(R.string.key_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    reveal?.let { secret ->
        AlertDialog(
            onDismissRequest = { reveal = null },
            title = { Text(name) },
            text = { Text(secret) },
            confirmButton = { TextButton(onClick = { reveal = null }) { Text(getString(R.string.done)) } },
        )
    }
    if (deleting) {
        ConfirmDialog(getString(R.string.key_delete), getString(R.string.key_delete_details, name), { deleting = false }) {
            deleting = false
            model.delete()
        }
    }
    edit?.let { target ->
        val next = if (target.direct(name)?.mode == ShareMode.Read) ShareMode.Write else ShareMode.Read
        AlertDialog(
            onDismissRequest = { edit = null },
            title = { Text(target.path) },
            text = {
                Column {
                    TextButton(onClick = {
                        edit = null
                        model.change(target.file.id, next)
                    }) { Text(getString(R.string.key_changed, modeText(next))) }
                    Text(getString(R.string.key_remove_details, target.path))
                    TextButton(onClick = {
                        edit = null
                        model.change(target.file.id, null)
                    }) { Text(getString(R.string.key_remove), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(onClick = { edit = null }) { Text(getString(R.string.cancel)) } },
        )
    }
}

@Composable
private fun AgentCard(connect: () -> Unit) {
    val colors = listOf(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.primaryContainer)
    ElevatedCard(
        onClick = connect,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = RoundedCornerShape(22.dp),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp),
        colors = CardDefaults.elevatedCardColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(colors)).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (icon in listOf(R.drawable.ic_claude_code, R.drawable.ic_codex, R.drawable.ic_cursor, R.drawable.ic_antigravity)) {
                    Box(Modifier.size(42.dp).background(Color.White, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Image(
                            painterResource(icon),
                            when (icon) {
                                R.drawable.ic_cursor -> "Cursor"
                                R.drawable.ic_antigravity -> "Antigravity"
                                else -> null
                            },
                            Modifier.size(26.dp),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Icon(painterResource(R.drawable.ic_baseline_arrow_forward_24), null)
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.key_ai_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.key_ai_detail), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
