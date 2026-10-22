package com.suijian.notes.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** LinkPolicy parses via android.net.Uri, so these run under Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LinkPolicyTest {

    @Test
    fun `javascript and other dangerous schemes are rejected`() {
        listOf(
            "javascript:alert(1)",
            "JavaScript:alert(1)",
            " javascript:alert(1) ",
            "data:text/html;base64,PHNjcmlwdD4=",
            "file:///etc/passwd",
            "intent://evil#Intent;end",
            "vbscript:msgbox(1)",
            "content://com.other/secret",
            "",
        ).forEach { raw ->
            assertTrue("expected rejection for '$raw'", LinkPolicy.resolve(raw) is LinkPolicy.Result.Rejected)
        }
    }

    @Test
    fun `relative and malformed links are rejected`() {
        assertTrue(LinkPolicy.resolve("example.com") is LinkPolicy.Result.Rejected)
        assertTrue(LinkPolicy.resolve("https://") is LinkPolicy.Result.Rejected)
        assertTrue(LinkPolicy.resolve("http://") is LinkPolicy.Result.Rejected)
    }

    @Test
    fun `safe links are allowed`() {
        assertTrue(LinkPolicy.resolve("https://example.com/a?b=1") is LinkPolicy.Result.Open)
        assertTrue(LinkPolicy.resolve("http://example.com") is LinkPolicy.Result.Open)
        assertTrue(LinkPolicy.resolve("mailto:hello@example.com") is LinkPolicy.Result.Open)
    }

    @Test
    fun `attachment references resolve to internal ids`() {
        val result = LinkPolicy.resolve("attachment:abc-123")
        assertTrue(result is LinkPolicy.Result.InternalAttachment)
        assertEquals("abc-123", (result as LinkPolicy.Result.InternalAttachment).attachmentId)
        assertTrue(LinkPolicy.resolve("attachment:") is LinkPolicy.Result.Rejected)
    }
}
