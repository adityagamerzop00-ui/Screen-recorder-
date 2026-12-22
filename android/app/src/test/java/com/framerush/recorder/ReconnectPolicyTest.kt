package com.framerush.recorder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReconnectPolicyTest {
    @Test fun backoffIsBounded() {
        val retry = ReconnectPolicy()
        assertEquals(2000L, retry.nextDelay("connection lost")!!)
        assertEquals(4000L, retry.nextDelay("connection lost")!!)
        assertEquals(8000L, retry.nextDelay("connection lost")!!)
        assertNull(retry.nextDelay("connection lost"))
    }
    @Test fun malformedAndAuthorizationErrorsDoNotRetry() {
        assertNull(ReconnectPolicy().nextDelay("Endpoint malformed"))
        assertNull(ReconnectPolicy().nextDelay("NetStream.Publish.BadName"))
        assertNull(ReconnectPolicy().nextDelay("Auth error"))
    }
}
