@file:Suppress("ktlint:standard:no-wildcard-imports", "ktlint:standard:function-naming")

package app.lockbook.screen

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import app.lockbook.R
import app.lockbook.model.*

@Composable
internal fun <T> SettingsTransition(
    page: T,
    depth: (T) -> Int,
    content: @Composable ColumnScope.(T) -> Unit,
) {
    AnimatedContent(
        targetState = page,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            val direction = if (depth(targetState) > depth(initialState)) 1 else -1
            val enter = fadeIn(tween(160, delayMillis = 45)) + slideInHorizontally(tween(230)) { direction * it / 7 }
            val exit = fadeOut(tween(120)) + slideOutHorizontally(tween(180)) { -direction * it / 12 }
            enter togetherWith exit
        },
        label = "Settings navigation",
    ) { destination ->
        Column(Modifier.fillMaxSize()) { content(destination) }
    }
}

internal fun groupedShape(
    index: Int,
    lastIndex: Int,
): RoundedCornerShape {
    val top = if (index == 0) 22.dp else 4.dp
    val bottom = if (index == lastIndex) 22.dp else 4.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
internal fun PageTitle(
    title: String,
    back: () -> Unit,
) {
    BackHandler(onBack = back)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
        IconButton(onClick = back) { Icon(painterResource(R.drawable.ic_baseline_arrow_back_24), stringResource(R.string.back)) }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun SearchField(
    value: String,
    hint: Int,
    update: (String) -> Unit,
) {
    OutlinedTextField(
        value,
        update,
        Modifier.fillMaxWidth().heightIn(min = 66.dp),
        textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        singleLine = true,
        shape = CircleShape,
        placeholder = { Text(stringResource(hint), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_round_search_24), null) },
        colors =
            OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
    )
}

internal data class Setting(
    val title: String,
    val icon: Int,
    val summary: String = "",
    val enabled: Boolean = true,
    val toggle: Boolean? = null,
    val action: () -> Unit,
)

@Composable
internal fun Group(
    rows: List<Setting>,
    tint: Color?,
    query: String,
    avatar: Boolean = false,
    footer: (@Composable () -> Unit)? = null,
) {
    val visible = rows.filter { it.title.contains(query, true) || it.summary.contains(query, true) }
    if (visible.isEmpty()) return
    val last = if (footer == null) visible.lastIndex else visible.size
    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        visible.forEachIndexed { index, item ->
            Surface(shape = groupedShape(index, last), color = MaterialTheme.colorScheme.surface) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(
                            if (item.toggle == null) {
                                Modifier.clickable(enabled = item.enabled, onClick = item.action)
                            } else {
                                Modifier.toggleable(item.toggle, enabled = item.enabled, role = Role.Switch) { item.action() }
                            },
                        ).alpha(if (item.enabled) 1f else 0.55f)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (tint == null) {
                        Icon(painterResource(item.icon), null)
                    } else {
                        Box(Modifier.size(42.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                            val ink =
                                contentColorFor(tint)
                            if (avatar) {
                                Text(item.title.take(1).uppercase(), color = ink, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(painterResource(item.icon), null, tint = ink)
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (item.summary.isNotEmpty()) {
                            Text(
                                item.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item.toggle?.let { Switch(it, null, enabled = item.enabled) }
                }
            }
        }
        if (footer != null) Surface(shape = groupedShape(last, last), content = footer)
    }
}

@Composable
internal fun SettingsActivity.SettingsScreen(
    model: SettingsViewModel,
    username: String,
    info: SettingsInfo?,
    openKeys: () -> Unit,
) {
    var page by rememberSaveable { mutableIntStateOf(intent.getIntExtra(SettingsActivity.SCROLL_TO_PREFERENCE_KEY, 0)) }
    var query by rememberSaveable { mutableStateOf("") }
    var dialog by rememberSaveable { mutableIntStateOf(0) }
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(this) }
    var revision by remember { mutableIntStateOf(0) }
    val syncKey = getString(R.string.background_sync_enabled_key)
    val periodKey = getString(R.string.background_sync_period_key)
    val bioKey = getString(R.string.biometric_key)
    val names = resources.getStringArray(R.array.settings_biometric_names)
    val values = resources.getStringArray(R.array.settings_biometric_values)
    val biometricIndex = values.indexOf(prefs.getString(bioKey, values.first())).coerceAtLeast(0)
    val period = remember(revision) { prefs.getInt(periodKey, 15) }
    val account = '+' !in username

    fun toggle(
        key: Int,
        title: Int,
        icon: Int,
        summary: String = "",
        default: Boolean = true,
    ): Setting {
        val checked = prefs.getBoolean(getString(key), default)
        return Setting(getString(title), icon, summary, toggle = checked) {
            prefs.edit { putBoolean(getString(key), !checked) }
            revision++
        }
    }
    val primaryTint = MaterialTheme.colorScheme.primaryContainer
    val tertiaryTint = MaterialTheme.colorScheme.tertiaryContainer
    val secondaryTint = MaterialTheme.colorScheme.secondaryContainer
    val accountRows =
        listOf(
            Setting(getString(R.string.settings_export_account_raw), R.drawable.ic_access_key) { exportSecret() },
            Setting(
                getString(R.string.settings_export_account_phrase),
                R.drawable.ic_baseline_text_format_24,
            ) { exportSecret(phrase = true) },
            Setting(
                getString(R.string.settings_export_account_qr),
                R.drawable.ic_baseline_qr_code_scanner_24,
            ) { page = R.string.privacy_key },
            Setting(getString(R.string.logout), R.drawable.ic_baseline_import_export_24) { page = R.string.privacy_key },
            Setting(getString(R.string.delete_account), R.drawable.ic_outline_delete_24) { page = R.string.privacy_key },
        )
    val editorRows =
        listOf(
            toggle(
                R.string.open_new_doc_automatically_key,
                R.string.settings_open_new_document_automatically,
                R.drawable.ic_baseline_folder_add_24,
            ),
            toggle(
                R.string.spell_check_key,
                R.string.settings_spell_check,
                R.drawable.ic_outline_edit_24,
                getString(R.string.settings_spell_check_summary),
            ),
            toggle(
                R.string.contact_linked_sites_key,
                R.string.settings_contact_linked_sites,
                R.drawable.ic_baseline_link_24,
                getString(R.string.settings_contact_linked_sites_summary),
                false,
            ),
        )
    val groups =
        listOf(
            listOf(
                Setting(
                    username,
                    R.drawable.ic_outline_lock_person_24,
                    getString(R.string.account_options),
                ) { page = R.string.privacy_key },
            ) to
                primaryTint,
            buildList {
                if (account) {
                    add(
                        Setting(
                            getString(R.string.access_keys),
                            R.drawable.ic_access_key,
                            getString(R.string.key_summary),
                            action = openKeys,
                        ),
                    )
                }
                add(
                    Setting(
                        getString(R.string.settings_preference_title_biometrics),
                        R.drawable.ic_baseline_fingerprint_24,
                        names[biometricIndex],
                    ) { page = R.string.settings_preference_title_biometrics },
                )
            } to primaryTint,
            listOfNotNull(
                Setting(
                    getString(R.string.storage_title),
                    R.drawable.ic_baseline_data_usage_24,
                    info?.usage?.let { getString(R.string.usage_amount, it.local?.readable.orEmpty(), it.dataCap?.readable.orEmpty()) }
                        ?: getString(R.string.settings_preference_usage),
                ) { page = R.string.usage_bar_key },
                if (account) {
                    Setting(
                        getString(R.string.storage_subscription),
                        R.drawable.ic_baseline_paid_24,
                        getString(R.string.storage_billing),
                    ) { page = R.string.storage_subscription }
                } else {
                    null
                },
                toggle(
                    R.string.background_sync_enabled_key,
                    R.string.settings_preference_title_background_sync,
                    R.drawable.ic_baseline_sync_24,
                ),
                Setting(
                    getString(R.string.settings_preference_background_title_sync_period),
                    R.drawable.ic_baseline_miscellaneous_services_24,
                    getString(R.string.sync_interval, period / 1440, period / 60 % 24, period % 60),
                    prefs.getBoolean(syncKey, true),
                ) {
                    dialog =
                        R.string.background_sync_period_key
                },
            ) to tertiaryTint,
            listOf(
                Setting(getString(R.string.settings_editor), R.drawable.ic_outline_edit_24, getString(R.string.editor_summary)) {
                    page = R.string.settings_editor
                },
            ) to secondaryTint,
            listOf(
                Setting(getString(R.string.debug_info), R.drawable.ic_baseline_bug_report_24) {
                    startActivity(Intent(this, DebugInfoActivity::class.java))
                },
            ) to
                MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    val rootScroll = rememberScrollState()
    SettingsTransition(page, depth = { if (it == 0) 0 else 1 }) { destination ->
        if (destination == R.string.usage_bar_key) {
            StorageScreen(info) { page = 0 }
        } else if (destination != 0) {
            PageTitle(if (destination == R.string.privacy_key) username else getString(destination)) { page = 0 }
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement =
                    Arrangement.spacedBy(
                        if (destination ==
                            R.string.storage_subscription
                        ) {
                            16.dp
                        } else {
                            0.dp
                        },
                    ),
            ) {
                when (destination) {
                    R.string.privacy_key -> {
                        AccountSettings(accountRows.take(2)) { dialog = it }
                    }

                    R.string.settings_preference_title_biometrics -> {
                        BiometricSettings(names, biometricIndex) { index ->
                            BiometricModel.verify(this@SettingsScreen, VerificationItem.BiometricsSettingsChange, {
                                prefs.edit { putString(bioKey, values[index]) }
                                revision++
                            })
                        }
                    }

                    R.string.settings_editor -> {
                        Group(editorRows.dropLast(1), secondaryTint, "")
                        val preview = editorRows.last()
                        Group(listOf(preview), secondaryTint, "") { LinkPreviewExample(preview.toggle == true) }
                    }

                    R.string.storage_subscription -> {
                        Subscription(info, model::updateUsage) {
                            dialog =
                                R.string.settings_cancel_sub_confirmation_title
                        }
                    }
                }
            }
        } else {
            BackHandler(query.isNotEmpty()) { query = "" }
            Spacer(Modifier.height(12.dp))
            SearchField(query, R.string.search_settings) { query = it }
            val search = query.trim()
            Column(Modifier.padding(top = 16.dp).verticalScroll(rootScroll)) {
                groups.forEachIndexed { i, (items, tint) -> Group(items, tint, search, i == 0) }
                if (search.isNotEmpty()) {
                    Group(accountRows, primaryTint, search)
                    Group(editorRows, secondaryTint, search)
                    val all = groups.flatMap { it.first } + accountRows + editorRows
                    if (all.none { it.title.contains(search, true) || it.summary.contains(search, true) }) {
                        Text(getString(R.string.settings_empty))
                    }
                }
            }
        }
    }
    val close = { dialog = 0 }
    when (dialog) {
        0 -> {
            Unit
        }

        R.string.background_sync_period_key -> {
            DurationDialog(period, close) {
                prefs.edit { putInt(periodKey, it) }
                revision++
                close()
            }
        }

        else -> {
            val (message, confirm) =
                when (dialog) {
                    R.string.logout -> R.string.logout_confirmation_details to model::logout
                    R.string.delete_account -> R.string.delete_account_confirmation_details to model::deleteAccount
                    else -> R.string.settings_cancel_sub_confirmation_details to model::cancelSubscription
                }
            ConfirmDialog(getString(dialog), getString(message), close) {
                close()
                confirm()
            }
        }
    }
}

@Composable
internal fun ConfirmDialog(
    title: String,
    message: String,
    close: () -> Unit,
    confirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = { Text(message) },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            TextButton(
                onClick = confirm,
            ) { Text(stringResource(R.string.confirm), color = MaterialTheme.colorScheme.error) }
        },
    )
}

@Composable
private fun DurationDialog(
    period: Int,
    close: () -> Unit,
    save: (Int) -> Unit,
) {
    var parts by remember { mutableStateOf(listOf(period / 1440, period / 60 % 24, period % 60).map { it.toString() }) }
    val numbers = parts.map { it.toIntOrNull() ?: 0 }
    val total = numbers[0] * 1440 + numbers[1] * 60 + numbers[2]
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.settings_preference_background_title_sync_period)) },
        text = {
            Column {
                listOf(R.string.sync_days, R.string.sync_hours, R.string.sync_minutes).forEachIndexed { i, label ->
                    OutlinedTextField(parts[i], { value ->
                        if (value.length <= 3 && value.all(Char::isDigit)) parts = parts.toMutableList().apply { set(i, value) }
                    }, label = {
                        Text(
                            stringResource(label),
                        )
                    }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
                if (total < 15) Text(stringResource(R.string.sync_min))
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { TextButton(enabled = total >= 15, onClick = { save(total) }) { Text(stringResource(R.string.confirm)) } },
    )
}
