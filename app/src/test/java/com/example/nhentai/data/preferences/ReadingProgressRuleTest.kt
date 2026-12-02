package com.example.nhentai.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The rule deciding what a reading position is worth remembering.
 *
 * Pure on purpose -- [pageToStore] is separated from the store precisely so this can
 * be asserted without an Android context or a file on disk.
 */
class ReadingProgressRuleTest {

    @Test
    fun `a one page gallery is finished as soon as it is opened`() {
        assertEquals(1, pageToStore(page = 1, pageCount = 1))
    }

    @Test
    fun `a three page gallery is finished even on its first page`() {
        // The whole thing fits on a screen or two; "1 of 3" is less useful than
        // knowing it is done.
        assertEquals(3, pageToStore(page = 1, pageCount = 3))
        assertEquals(3, pageToStore(page = 2, pageCount = 3))
        assertEquals(3, pageToStore(page = 3, pageCount = 3))
    }

    @Test
    fun `a four page gallery at page three is not progress`() {
        // One page over the short-gallery line, and still inside the early-page
        // window: nothing has been read yet.
        assertNull(pageToStore(page = 3, pageCount = 4))
    }

    @Test
    fun `a four page gallery at page four is remembered`() {
        assertEquals(4, pageToStore(page = 4, pageCount = 4))
    }

    @Test
    fun `opening a long gallery and leaving does not record anything`() {
        assertNull(pageToStore(page = 1, pageCount = 180))
        assertNull(pageToStore(page = 2, pageCount = 180))
        assertNull(pageToStore(page = 3, pageCount = 180))
    }

    @Test
    fun `the first page past the window is remembered`() {
        assertEquals(4, pageToStore(page = 4, pageCount = 180))
    }

    @Test
    fun `a position deep in a long gallery is remembered verbatim`() {
        assertEquals(97, pageToStore(page = 97, pageCount = 180))
    }

    @Test
    fun `the last page of a long gallery is recorded as itself`() {
        // Not rewritten to anything: `ReadingProgress.isFinished` compares the page
        // against the count, so storing the true page is what marks it finished.
        assertEquals(180, pageToStore(page = 180, pageCount = 180))
    }
}
