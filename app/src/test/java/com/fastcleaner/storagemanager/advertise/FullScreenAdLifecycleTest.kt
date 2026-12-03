package com.fastcleaner.storagemanager.advertise

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullScreenAdLifecycleTest {
    private class Host : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply {
            currentState = Lifecycle.State.RESUMED
        }
    }

    @Test
    fun businessActionContinuesOnlyAfterAdActivityReturns() = runBlocking {
        val host = Host()
        var continuations = 0
        val request = launch(start = CoroutineStart.UNDISPATCHED) {
            awaitAdActivityReturn(host.lifecycle, launchAd = { true })
            continuations++
        }
        assertEquals(0, continuations)
        host.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        assertEquals(0, continuations)
        host.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        request.join()
        assertEquals(1, continuations)
        assertEquals(0, host.lifecycle.observerCount)
    }

    @Test
    fun rejectedAdContinuesAndDestroyedHostCancelsNavigation() = runBlocking {
        val host = Host()
        var continuations = 0
        awaitAdActivityReturn(host.lifecycle, launchAd = { false })
        assertEquals(0, host.lifecycle.observerCount)
        val request = launch(start = CoroutineStart.UNDISPATCHED) {
            awaitAdActivityReturn(host.lifecycle, launchAd = { true })
            continuations++
        }
        host.lifecycle.currentState = Lifecycle.State.DESTROYED
        request.join()
        assertTrue(request.isCancelled)
        assertEquals(0, continuations)
        assertEquals(0, host.lifecycle.observerCount)
    }

    @Test
    fun foregroundOpenRequiresOneEligibleReturnAndSkipsExternalOrAdReturns() {
        val opportunity = ForegroundAdOpportunity()
        opportunity.onForeground(isShowingAd = false)
        assertFalse(opportunity.take(eligible = true))

        opportunity.suppressNextReturn()
        opportunity.onBackground(isShowingAd = false)
        opportunity.onForeground(isShowingAd = false)
        assertFalse(opportunity.take(eligible = true))

        opportunity.onBackground(isShowingAd = true)
        opportunity.onForeground(isShowingAd = false)
        assertFalse(opportunity.take(eligible = true))

        opportunity.onBackground(isShowingAd = false)
        opportunity.onForeground(isShowingAd = false)
        assertFalse(opportunity.take(eligible = false))
        assertTrue(opportunity.take(eligible = true))
        assertFalse(opportunity.take(eligible = true))
    }
}
