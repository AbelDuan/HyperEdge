package com.ziadzero.hyperedge.core.ipc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostIpcContractTest {

    @Test
    fun constantTimeEquals_acceptsExactAndRejectsMismatchOrBlank() {
        assertTrue(HostIpcContract.constantTimeEquals("abc123def", "abc123def"))
        assertFalse(HostIpcContract.constantTimeEquals("abc123def", "abc123deg"))
        assertFalse(HostIpcContract.constantTimeEquals("abc123def", "abc123"))
        assertFalse(HostIpcContract.constantTimeEquals(null, "abc"))
        assertFalse(HostIpcContract.constantTimeEquals("abc", null))
        assertFalse(HostIpcContract.constantTimeEquals("", ""))
        assertFalse(HostIpcContract.constantTimeEquals("   ", "   "))
    }
}
