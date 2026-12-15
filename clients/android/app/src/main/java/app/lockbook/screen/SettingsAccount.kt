@file:Suppress("ktlint:standard:no-wildcard-imports", "ktlint:standard:function-naming")

package app.lockbook.screen

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.lockbook.R
import app.lockbook.model.BiometricModel
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsActivity.AccountSettings(
    copyRows: List<Setting>,
    confirm: (Int) -> Unit,
) {
    Group(copyRows, null, "") { AccountQr() }
    Text(
        getString(R.string.account_actions),
        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalButton(onClick = { confirm(R.string.logout) }, modifier = Modifier.weight(1f)) {
            Text(getString(R.string.logout))
        }
        Button(
            onClick = { confirm(R.string.delete_account) },
            modifier = Modifier.weight(1.5f),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
        ) {
            Icon(painterResource(R.drawable.ic_outline_delete_24), null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(getString(R.string.delete_account))
        }
    }
}

@Composable
private fun SettingsActivity.AccountQr() {
    val scope = rememberCoroutineScope()
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var prompt by remember { mutableStateOf(false) }
    // The concealed image is unrelated to account data, even on devices without RenderEffect.
    val placeholder =
        remember {
            val code = BarcodeEncoder().encodeBitmap("Lockbook preview", BarcodeFormat.QR_CODE, 120, 120)
            Bitmap.createScaledBitmap(code, 28, 28, true).asImageBitmap()
        }
    DisposableEffect(lifecycle) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) {
                    image = null
                    prompt = false
                }
            }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val reveal by animateFloatAsState(
        if (image == null) 0f else 1f,
        tween(420),
        label = "Reveal account QR",
    )
    val action = if (image == null) R.string.account_qr_reveal else R.string.account_qr_hide
    val label = getString(action)
    val toggle: () -> Unit = { if (image != null) image = null else prompt = true }
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .clickable(role = Role.Button, onClickLabel = label, onClick = toggle),
            contentAlignment = Alignment.Center,
        ) {
            Image(placeholder, null, Modifier.fillMaxSize().blur(8.dp), alpha = 0.28f, filterQuality = FilterQuality.Low)
            image?.let {
                Image(
                    it,
                    null,
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = reveal
                            scaleX = 0.96f + 0.04f * reveal
                            scaleY = scaleX
                        }.blur((1f - reveal).coerceAtLeast(0f).times(12f).dp),
                    filterQuality = FilterQuality.None,
                )
            }
            if (image == null) {
                Button(onClick = toggle, elevation = ButtonDefaults.buttonElevation(defaultElevation = 3.dp)) {
                    Icon(painterResource(R.drawable.ic_baseline_qr_code_scanner_24), null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(label)
                }
            }
        }
        if (image != null) TextButton(onClick = toggle) { Text(label) }
    }
    if (prompt) {
        AlertDialog(
            onDismissRequest = { prompt = false },
            title = { Text(getString(R.string.account_qr_question)) },
            text = { Text(getString(R.string.settings_qr_hint)) },
            dismissButton = { TextButton(onClick = { prompt = false }) { Text(getString(R.string.cancel)) } },
            confirmButton = {
                Button(onClick = {
                    prompt = false
                    exportSecret { secret ->
                        scope.launch {
                            val qr =
                                withContext(Dispatchers.Default) {
                                    BarcodeEncoder().encodeBitmap(secret, BarcodeFormat.QR_CODE, 768, 768).asImageBitmap()
                                }
                            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) image = qr
                        }
                    }
                }) { Text(getString(R.string.account_qr_reveal)) }
            },
        )
    }
}

@Composable
internal fun SettingsActivity.BiometricSettings(
    names: Array<String>,
    selected: Int,
    select: (Int) -> Unit,
) {
    val available = BiometricModel.isBiometricVerificationAvailable(this)
    val details = listOf(R.string.biometric_off_detail, R.string.biometric_export_detail, R.string.biometric_app_detail)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!available) Text(getString(R.string.biometric_unavailable), Modifier.padding(16.dp))
        names.forEachIndexed { index, name ->
            val checked = selected == index
            Surface(
                shape = groupedShape(index, names.lastIndex),
                color = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(checked, enabled = available, role = Role.RadioButton) {
                            if (!checked) select(index)
                        }.padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    RadioButton(checked, onClick = null, enabled = available)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(name, style = MaterialTheme.typography.titleMedium)
                        Text(getString(details[index]), style = MaterialTheme.typography.bodyMedium)
                        if (index == 1) {
                            Text(
                                getString(R.string.biometric_suggested),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LinkPreviewExample(enabled: Boolean) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.editor_preview_example),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.editor_preview_site),
                color = MaterialTheme.colorScheme.primary,
                textDecoration = TextDecoration.Underline,
                fontWeight = FontWeight.Medium,
            )
            if (enabled) Icon(painterResource(R.drawable.ic_baseline_arrow_down_24), null, Modifier.size(16.dp))
        }
        AnimatedVisibility(visible = enabled) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(78.dp).background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_launcher_monochrome_foreground),
                            null,
                            Modifier.fillMaxSize(),
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                    Column(Modifier.padding(horizontal = 14.dp)) {
                        Text(stringResource(R.string.editor_preview_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.editor_preview_site), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
