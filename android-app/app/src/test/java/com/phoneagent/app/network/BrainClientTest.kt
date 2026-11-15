package com.phoneagent.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrainClientTest {
    @Test
    fun errorDetailReadsTheServersReason() {
        assertEquals(
            "Anthropic rejected the API key",
            BrainClient.errorDetail("""{"detail": "Anthropic rejected the API key"}"""),
        )
    }

    @Test
    fun errorDetailIsNullWhenDetailIsNotAString() {
        // FastAPI's own request-validation errors carry a list here.
        assertNull(BrainClient.errorDetail("""{"detail": [{"msg": "field required"}]}"""))
    }

    @Test
    fun errorDetailIsNullForANonJsonBody() {
        assertNull(BrainClient.errorDetail("Internal Server Error"))
    }

    @Test
    fun errorDetailIsNullWhenBlankOrMissing() {
        assertNull(BrainClient.errorDetail("""{"detail": "  "}"""))
        assertNull(BrainClient.errorDetail("{}"))
    }
}
