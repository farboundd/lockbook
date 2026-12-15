package app.lockbook.model

import net.lockbook.SubscriptionInfo.AppStore
import net.lockbook.SubscriptionInfo.GooglePlay
import net.lockbook.SubscriptionInfo.Stripe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsPlanTest {
    @Test
    fun normalizesLegacyStripeDates() {
        assertEquals(1_800_000_000_000L, periodMillis(1_800_000_000))
        assertEquals(1_800_000_000_123L, periodMillis(1_800_000_000_123))
        assertNull(periodMillis(0))
    }

    @Test
    fun stripeDoesNotPromiseRenewal() {
        assertEquals(PlanStatus.PaidThrough, planStatus(Stripe(), true))
        assertEquals(PlanStatus.Canceled, planStatus(Stripe(), false))
    }

    @Test
    fun playRetainsAccessAfterCancellationUntilCapDrops() {
        val play = GooglePlay()
        play.accountState = GooglePlay.GooglePlayAccountState.Ok
        assertEquals(PlanStatus.Renews, planStatus(play, true))
        play.accountState = GooglePlay.GooglePlayAccountState.Canceled
        assertEquals(PlanStatus.Ends, planStatus(play, true))
        assertEquals(PlanStatus.Canceled, planStatus(play, false))
        play.accountState = GooglePlay.GooglePlayAccountState.OnHold
        assertEquals(PlanStatus.Hold, planStatus(play, false))
    }

    @Test
    fun appleGracePeriodDoesNotPromiseRenewal() {
        val apple = AppStore()
        apple.accountState = AppStore.AppStoreAccountState.GracePeriod
        assertEquals(PlanStatus.Grace, planStatus(apple, true))
        apple.accountState = AppStore.AppStoreAccountState.Expired
        assertEquals(PlanStatus.Expired, planStatus(apple, false))
    }
}
