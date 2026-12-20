package com.serenity.vpn.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionFetcherSsrfTest {
    @Test
    fun blocksLocalAndPrivateHosts() {
        assertTrue(SubscriptionFetcher.isBlockedSsrfHost("localhost"))
        assertTrue(SubscriptionFetcher.isBlockedSsrfHost("sub.localhost"))
        assertTrue(SubscriptionFetcher.isBlockedSsrfHost("127.0.0.1"))
        assertTrue(SubscriptionFetcher.isBlockedSsrfHost("10.0.0.1"))
        assertTrue(SubscriptionFetcher.isBlockedSsrfHost("172.16.5.4"))
        assertTrue(SubscriptionFetcher.isBlockedSsrfHost("192.168.1.1"))
        assertTrue(SubscriptionFetcher.isBlockedSsrfHost("169.254.169.254"))
        assertTrue(SubscriptionFetcher.isBlockedSsrfHost("0.0.0.0"))
        assertTrue(SubscriptionFetcher.isBlockedSsrfHost("[::1]"))
        assertTrue(SubscriptionFetcher.isBlockedSsrfHost(""))
    }

    @Test
    fun allowsPublicHosts() {
        assertFalse(SubscriptionFetcher.isBlockedSsrfHost("1.1.1.1"))
        assertFalse(SubscriptionFetcher.isBlockedSsrfHost("8.8.8.8"))
        assertFalse(SubscriptionFetcher.isBlockedSsrfHost("172.32.0.1"))
    }
}
