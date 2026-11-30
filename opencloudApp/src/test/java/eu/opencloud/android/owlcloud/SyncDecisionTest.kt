// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import eu.opencloud.android.owlcloud.SyncDecision.Action.*

class SyncDecisionTest {
    @Test fun `new local file uploads`() = assertEquals(UPLOAD, SyncDecision.decide("a", null, null, null))
    @Test fun `new remote file downloads`() = assertEquals(DOWNLOAD, SyncDecision.decide(null, "1", null, null))
    @Test fun `first sync with both copies requires content comparison`() =
        assertEquals(CONFLICT, SyncDecision.decide("a", "1", null, null))
    @Test fun `unchanged pair does not transfer`() = assertEquals(NONE, SyncDecision.decide("a", "1", "a", "1"))
    @Test fun `local edit uploads`() = assertEquals(UPLOAD, SyncDecision.decide("b", "1", "a", "1"))
    @Test fun `remote edit downloads`() = assertEquals(DOWNLOAD, SyncDecision.decide("a", "2", "a", "1"))
    @Test fun `competing edits preserve both sides`() = assertEquals(CONFLICT, SyncDecision.decide("b", "2", "a", "1"))
    @Test fun `local deletion restores remote copy`() = assertEquals(DOWNLOAD, SyncDecision.decide(null, "1", "a", "1"))
    @Test fun `remote deletion restores local copy`() = assertEquals(UPLOAD, SyncDecision.decide("a", null, "a", "1"))
    @Test fun `both absent do nothing`() = assertEquals(NONE, SyncDecision.decide(null, null, "a", "1"))
    @Test fun `reject path traversal and invalid document names`() {
        listOf("", ".", "..", "../secret", "a/b", "a\\b", "a\u0000b").forEach { name ->
            assertThrows(IllegalArgumentException::class.java) { SyncDecision.safeName(name) }
        }
        assertEquals("ảnh 2026.jpg", SyncDecision.safeName("ảnh 2026.jpg"))
    }
}
