package com.serenity.vpn.core.subgroup

import com.serenity.vpn.core.model.NodeGroupRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyChainValidatorTest {
    @Test
    fun allowsLinearChainAndRejectsCycles() {
        val gA = NodeGroupRule(id = "a", name = "A", chainDetourGroupId = "b")
        val gB = NodeGroupRule(id = "b", name = "B", chainDetourGroupId = null)
        assertTrue(ProxyChainValidator.isAcyclic(listOf(gA, gB)))
        assertTrue(ProxyChainValidator.canSetDetour(listOf(gA, gB), "a", "b"))
        assertFalse(ProxyChainValidator.canSetDetour(listOf(gA, gB), "b", "a"))
        assertFalse(ProxyChainValidator.canSetDetour(listOf(gA, gB), "a", "a"))

        val cyclic = listOf(gA, gB.copy(chainDetourGroupId = "a"))
        assertFalse(ProxyChainValidator.isAcyclic(cyclic))
    }
}
