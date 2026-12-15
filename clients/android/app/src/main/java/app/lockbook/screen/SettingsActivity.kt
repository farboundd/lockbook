@file:Suppress("ktlint:standard:no-wildcard-imports")

package app.lockbook.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.lockbook.App
import app.lockbook.R
import app.lockbook.billing.BillingEvent
import app.lockbook.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.lockbook.Lb
import net.lockbook.LbError
import java.lang.ref.WeakReference
import kotlin.system.exitProcess

class SettingsActivity : AppCompatActivity() {
    companion object {
        const val SCROLL_TO_PREFERENCE_KEY = "scroll_to_item_key"
        const val UPGRADE_NOW = "upgrade_now_key"
        const val SHARE_ID = "share_id"
    }

    private val model by viewModels<SettingsViewModel>()
    private val keys by viewModels<AccessKeysViewModel>()
    private val alerts by lazy { AlertModel(WeakReference(this)) }
    internal val billing get() = (application as App).billingClientLifecycle
    private var info by mutableStateOf<SettingsInfo?>(null)
    internal var loadingUsage by mutableStateOf(true)
        private set
    private var resumed = false
    private val upgrade =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == SUCCESSFUL_SUBSCRIPTION_PURCHASE) model.updateUsage()
        }

    internal fun refreshUsage() = model.updateUsage()

    internal fun upgradeAccount() = upgrade.launch(Intent(this, UpgradeAccountActivity::class.java))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        val username = AccountStore.load().username
        val shareId = intent.getStringExtra(SHARE_ID)?.takeUnless { '+' in username }
        if ('+' !in username) keys.load(shareId)
        setContent {
            val dark = isSystemInDarkTheme()
            val colors =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    com.google.android.material.color.DynamicColors
                        .isDynamicColorAvailable()
                ) {
                    if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
                } else {
                    val base = if (dark) darkColorScheme() else lightColorScheme()
                    base.copy(
                        primary = colorResource(R.color.md_theme_primary),
                        onPrimary = colorResource(R.color.md_theme_onPrimary),
                        primaryContainer = colorResource(R.color.md_theme_primaryContainer),
                        onPrimaryContainer = colorResource(R.color.md_theme_onPrimaryContainer),
                        secondary = colorResource(R.color.md_theme_secondary),
                        onSecondary = colorResource(R.color.md_theme_onSecondary),
                        secondaryContainer = colorResource(R.color.md_theme_secondaryContainer),
                        onSecondaryContainer = colorResource(R.color.md_theme_onSecondaryContainer),
                        tertiary = colorResource(R.color.md_theme_tertiary),
                        onTertiary = colorResource(R.color.md_theme_onTertiary),
                        tertiaryContainer = colorResource(R.color.md_theme_tertiaryContainer),
                        onTertiaryContainer = colorResource(R.color.md_theme_onTertiaryContainer),
                        error = colorResource(R.color.md_theme_error),
                        onError = colorResource(R.color.md_theme_onError),
                        errorContainer = colorResource(R.color.md_theme_errorContainer),
                        onErrorContainer = colorResource(R.color.md_theme_onErrorContainer),
                        surface = colorResource(R.color.md_theme_surface),
                        onSurface = colorResource(R.color.md_theme_onSurface),
                        surfaceVariant = colorResource(R.color.md_theme_surfaceVariant),
                        onSurfaceVariant = colorResource(R.color.md_theme_onSurfaceVariant),
                        outline = colorResource(R.color.md_theme_outline),
                        inversePrimary = colorResource(R.color.md_theme_inversePrimary),
                        inverseSurface = colorResource(R.color.md_theme_inverseSurface),
                        inverseOnSurface = colorResource(R.color.md_theme_inverseOnSurface),
                        background = colorResource(R.color.md_theme_background),
                        onBackground = colorResource(R.color.md_theme_onBackground),
                        surfaceTint = colorResource(R.color.md_theme_primary),
                    )
                }
            MaterialTheme(colorScheme = colors) {
                Surface(Modifier.fillMaxSize(), color = colors.surfaceContainer) {
                    Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                        Column(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                            var showKeys by rememberSaveable { mutableStateOf(shareId != null) }
                            SettingsTransition(showKeys, depth = { if (it) 1 else 0 }) { showingKeys ->
                                if (showingKeys) {
                                    AccessKeysScreen(keys, username, shareId, info) {
                                        if (shareId != null) {
                                            finish()
                                        } else {
                                            keys.list()
                                            showKeys = false
                                        }
                                    }
                                } else {
                                    SettingsScreen(model, username, info) { showKeys = true }
                                }
                            }
                        }
                    }
                }
            }
        }
        model.loading.observe(this) { loadingUsage = it }
        model.sendBreadcrumb.observe(this) { alerts.notify(it) }
        model.determineSettingsInfo.observe(this) { info = it }
        model.notifyError.observe(this) { alerts.notifyError(it) }
        model.exit.observe(this) {
            finishAffinity()
            exitProcess(0)
        }
        billing.billingEvent.observe(this) { event ->
            when (event) {
                BillingEvent.SuccessfulPurchase -> model.updateUsage()
                is BillingEvent.NotifyError -> alerts.notifyError(event.error)
                is BillingEvent.NotifyErrorMsg -> alerts.notifyWithToast(event.error)
                BillingEvent.NotifyUnrecoverableError -> alerts.notify(getString(R.string.unrecoverable_billing_error))
                is BillingEvent.GooglePlayPurchase -> Unit
            }
        }
        if (savedInstanceState == null && intent.getBooleanExtra(UPGRADE_NOW, false)) upgradeAccount()
    }

    override fun onResume() {
        super.onResume()
        if (resumed) model.updateUsage()
        resumed = true
    }

    // Never put credentials in saved state, navigation arguments or the access-key list.
    internal fun exportSecret(
        username: String? = null,
        phrase: Boolean = false,
        reveal: ((String) -> Unit)? = null,
    ) {
        BiometricModel.verify(this, VerificationItem.ViewPrivateKey, {
            lifecycleScope.launch {
                try {
                    val secret =
                        withContext(Dispatchers.IO) {
                            when {
                                username == null && phrase -> Lb.exportAccountPhrase()
                                username == null -> Lb.exportAccountPrivateKey()
                                phrase -> Lb.exportSubAccountPhrase(username)
                                else -> Lb.exportSubAccountPrivateKey(username)
                            }
                        }
                    if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@launch
                    if (reveal != null) {
                        reveal(secret)
                    } else {
                        val clip = ClipData.newPlainText("Lockbook", secret)
                        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                        Toast.makeText(this@SettingsActivity, R.string.key_copied, Toast.LENGTH_SHORT).show()
                    }
                } catch (err: LbError) {
                    alerts.notifyError(err)
                }
            }
        })
    }
}
