package com.zhangbin1027.earphoneannouncer.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundServiceLifecyclePolicyTest {
    @Test
    fun firstAcquireCreatesResources_butRepeatedAcquireDoesNot() {
        val initial = ServiceLeaseState()
        val first = ForegroundServiceLifecyclePolicy.acquire(initial)
        val second = ForegroundServiceLifecyclePolicy.acquire(first)

        assertTrue(ForegroundServiceLifecyclePolicy.shouldCreateResources(initial))
        assertFalse(ForegroundServiceLifecyclePolicy.shouldCreateResources(first))
        assertFalse(ForegroundServiceLifecyclePolicy.shouldCreateResources(second))
        assertEquals(2, second.references)
    }

    @Test
    fun onlyLastReleaseClosesResources_andExtraReleaseIsNoOp() {
        val twoLeases = ServiceLeaseState(2)
        val oneLease = ForegroundServiceLifecyclePolicy.release(twoLeases)
        val none = ForegroundServiceLifecyclePolicy.release(oneLease)
        val stillNone = ForegroundServiceLifecyclePolicy.release(none)

        assertFalse(ForegroundServiceLifecyclePolicy.shouldCloseResources(twoLeases))
        assertTrue(ForegroundServiceLifecyclePolicy.shouldCloseResources(oneLease))
        assertEquals(ServiceLeaseState(), none)
        assertEquals(ServiceLeaseState(), stillNone)
    }
}
