package app.lockbook.model

import net.lockbook.SubscriptionInfo.AppStore
import net.lockbook.SubscriptionInfo.GooglePlay
import net.lockbook.SubscriptionInfo.PaymentPlatform
import net.lockbook.SubscriptionInfo.Stripe
import net.lockbook.SubscriptionInfo.AppStore.AppStoreAccountState as AppleState
import net.lockbook.SubscriptionInfo.GooglePlay.GooglePlayAccountState as PlayState

// Older Stripe subscriptions stored Unix seconds. Current providers use milliseconds.
internal fun periodMillis(end: Long): Long? =
    when {
        end <= 0 -> null
        end < 1_000_000_000_000L -> end * 1000
        else -> end
    }

internal enum class PlanStatus(
    val premium: Boolean,
) {
    Free(false),
    Active(true),
    PaidThrough(true),
    Renews(true),
    Ends(true),
    Grace(true),
    Canceled(false),
    Hold(false),
    Failed(false),
    Expired(false),
}

internal fun planStatus(
    platform: PaymentPlatform?,
    paid: Boolean,
): PlanStatus {
    val active = if (paid) PlanStatus.Active else PlanStatus.Free
    val renewing = if (paid) PlanStatus.Renews else PlanStatus.Canceled
    return when (platform) {
        is Stripe -> {
            if (paid) PlanStatus.PaidThrough else PlanStatus.Canceled
        }

        is GooglePlay -> {
            when (platform.accountState) {
                PlayState.Ok -> renewing
                PlayState.GracePeriod -> PlanStatus.Grace
                PlayState.Canceled -> if (paid) PlanStatus.Ends else PlanStatus.Canceled
                PlayState.OnHold -> PlanStatus.Hold
                null -> active
            }
        }

        is AppStore -> {
            when (platform.accountState) {
                AppleState.Ok -> renewing
                AppleState.GracePeriod -> PlanStatus.Grace
                AppleState.FailedToRenew -> PlanStatus.Failed
                AppleState.Expired -> PlanStatus.Expired
                null -> active
            }
        }

        else -> {
            active
        }
    }
}
