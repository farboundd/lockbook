@file:Suppress("ktlint:standard:no-wildcard-imports", "ktlint:standard:function-naming")

package app.lockbook.screen

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.lockbook.R
import app.lockbook.billing.GOOGLE_PLAY_SUBSCRIPTION_URI
import app.lockbook.model.*
import net.lockbook.SubscriptionInfo.AppStore
import net.lockbook.SubscriptionInfo.GooglePlay
import net.lockbook.SubscriptionInfo.Stripe
import java.text.DateFormat
import java.util.Date

@Composable
internal fun SettingsActivity.Subscription(
    info: SettingsInfo?,
    retry: () -> Unit,
    cancel: () -> Unit,
) {
    if (info == null) {
        if (loadingUsage) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            TextButton(onClick = retry) { Text(getString(R.string.key_retry)) }
        }
        return
    }
    val platform = info.subscriptionInfo?.paymentPlatform
    val cap = info.usage.dataCap
    val used = info.usage.local
    val status = planStatus(platform, cap?.exact == PAID_TIER_USAGE_BYTES)
    val provider =
        when (platform) {
            is Stripe -> "Stripe"
            is GooglePlay -> "Google Play"
            is AppStore -> "App Store"
            else -> null
        }
    PlanCard(status, info.subscriptionInfo?.periodEnd ?: 0)
    Surface(shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (provider != null) {
                Text(
                    getString(R.string.plan_billed_by),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(provider, style = MaterialTheme.typography.titleMedium)
                if (platform is Stripe && !platform.cardLast4Digits.isNullOrBlank()) {
                    Text(getString(R.string.plan_card, platform.cardLast4Digits), style = MaterialTheme.typography.bodyMedium)
                }
                HorizontalDivider()
            }
            if (used != null && cap != null && cap.exact > 0) {
                Text(
                    getString(R.string.premium_space),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("${used.readable} / ${cap.readable}", style = MaterialTheme.typography.titleMedium)
                LinearProgressIndicator(
                    progress = { (used.exact.toFloat() / cap.exact).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    when {
        platform is GooglePlay && (status == PlanStatus.Grace || status == PlanStatus.Hold) -> {
            Text(getString(R.string.payment_issue))
            Button(
                onClick = { startActivity(Intent(Intent.ACTION_VIEW, GOOGLE_PLAY_SUBSCRIPTION_URI.toUri())) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(getString(R.string.update_payment_method))
            }
        }

        !status.premium -> {
            Text(getString(R.string.plan_perks), Modifier.padding(horizontal = 8.dp))
            Button(onClick = ::upgradeAccount, modifier = Modifier.fillMaxWidth()) { Text(getString(R.string.update_to_premium)) }
        }

        platform is Stripe && billing.supportsExternalBillingPortal -> {
            Button(onClick = { billing.launchBillingPortal(this@Subscription) }, modifier = Modifier.fillMaxWidth()) {
                Text(getString(R.string.settings_manage_billing))
            }
        }

        status == PlanStatus.PaidThrough || status == PlanStatus.Renews -> {
            TextButton(onClick = cancel) { Text(getString(R.string.settings_cancel_subscription)) }
        }
    }
}

@Composable
private fun PlanCard(
    status: PlanStatus,
    end: Long,
) {
    val detail =
        when (status) {
            PlanStatus.PaidThrough -> R.string.plan_paid
            PlanStatus.Renews -> R.string.plan_renews
            PlanStatus.Ends -> R.string.plan_ends
            PlanStatus.Grace -> R.string.plan_grace
            PlanStatus.Hold -> R.string.plan_hold
            PlanStatus.Failed -> R.string.plan_failed
            PlanStatus.Expired -> R.string.plan_expired
            PlanStatus.Canceled -> R.string.plan_canceled
            PlanStatus.Active, PlanStatus.Free -> R.string.plan_active
        }
    val palette = MaterialTheme.colorScheme
    val mark = painterResource(R.drawable.ic_launcher_monochrome_foreground)
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(containerColor = palette.primaryContainer, contentColor = palette.onPrimaryContainer),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(palette.primaryContainer, palette.secondaryContainer)))
                .drawBehind {
                    val step = 46.dp.toPx()
                    val tint = ColorFilter.tint(palette.onPrimaryContainer)
                    // The adaptive launcher artwork has a generous transparent inset.
                    val tile = Size(step * 1.45f, step * 1.45f)
                    for (row in 0..(size.height / step).toInt()) {
                        repeat(4) { column ->
                            val x = size.width - (column + 1 + (row % 2) * 0.5f) * step
                            translate(x, row * step - step * 0.28f) {
                                with(mark) { draw(tile, alpha = 0.14f - 0.035f * column, colorFilter = tint) }
                            }
                        }
                    }
                }.padding(24.dp),
        ) {
            Text(
                stringResource(if (status.premium) R.string.plan_name else R.string.plan_free),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(36.dp))
            Text(stringResource(detail), color = palette.onPrimaryContainer, style = MaterialTheme.typography.labelLarge)
            if (status.premium && status != PlanStatus.Active) {
                val date = periodMillis(end)?.let { DateFormat.getDateInstance(DateFormat.LONG).format(Date(it)) }
                Text(date ?: stringResource(R.string.plan_end_fallback), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}
