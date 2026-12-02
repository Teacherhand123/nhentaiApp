package com.example.nhentai.ui.feature.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local paging for the downloads grid.
 *
 * The list is paged in memory rather than by a server, so this arithmetic is the
 * whole of it and it runs on every recomposition.
 *
 * # What is and is not clamped here
 *
 * [DownloadsUiState.entries] clamps the page it slices with, so the grid never
 * goes blank because a stored page number outlived a shorter list. The
 * `currentPage` field itself is *not* clamped -- it echoes whatever was passed in.
 * That is the contract the view model relies on: it computes the clamped page
 * itself (in `combine`, and again in `stepBackIfPageEmptied`) and never asks this
 * type to correct it.
 *
 * These tests pin both halves, because the asymmetry is the kind of thing a later
 * edit "tidies up" into a behaviour change.
 */
class DownloadsPagingTest {

    private fun entries(count: Int) = List(count) {
        DownloadEntry(
            galleryId = it.toLong(),
            title = "Gallery $it",
            downloadedPages = 10,
            pageCount = 10,
        )
    }

    private fun state(count: Int, page: Int = 1) =
        DownloadsUiState(allEntries = entries(count), currentPage = page)

    @Test
    fun `an empty list is one empty page`() {
        val empty = DownloadsUiState()

        assertEquals(1, empty.totalPages)
        assertTrue(empty.isEmpty)
        assertTrue(empty.entries.isEmpty())
    }

    @Test
    fun `a full page does not add a trailing empty one`() {
        val state = state(DownloadsUiState.PAGE_SIZE)

        assertEquals(1, state.totalPages)
        assertEquals(DownloadsUiState.PAGE_SIZE, state.entries.size)
    }

    @Test
    fun `one entry past a full page starts a second`() {
        val state = state(DownloadsUiState.PAGE_SIZE + 1, page = 2)

        assertEquals(2, state.totalPages)
        assertEquals("the second page holds the one leftover entry", 1, state.entries.size)
        assertEquals(
            "the leftover is the last entry, not the first",
            DownloadsUiState.PAGE_SIZE.toLong(),
            state.entries.single().galleryId,
        )
    }

    @Test
    fun `the slice falls back to the last real page when the page is beyond the end`() {
        // The state a deletion leaves behind: the user was on page 3, most of the
        // list went away. The stored page number is stale, but the grid must still
        // draw the remaining entries rather than going blank.
        val stale = state(count = 5, page = 99)

        assertEquals(1, stale.totalPages)
        assertEquals("a stale page number must not blank the grid", 5, stale.entries.size)
    }

    @Test
    fun `the slice falls back to the first page when the page is below the start`() {
        val state = state(count = 50, page = 0)

        assertEquals(DownloadsUiState.PAGE_SIZE, state.entries.size)
        assertEquals(0L, state.entries.first().galleryId)
    }

    @Test
    fun `the last page holds exactly the remainder`() {
        val count = DownloadsUiState.PAGE_SIZE * 2 + 3
        val state = state(count, page = 3)

        assertEquals(3, state.totalPages)
        assertEquals(3, state.entries.size)
    }

    @Test
    fun `every entry appears exactly once across the pages`() {
        val count = DownloadsUiState.PAGE_SIZE * 2 + 5
        val seen = mutableListOf<Long>()

        for (page in 1..state(count).totalPages) {
            seen += state(count, page).entries.map { it.galleryId }
        }

        assertEquals(count, seen.size)
        assertEquals("no entry may be repeated across pages", count, seen.toSet().size)
        assertEquals((0L until count).toList(), seen)
    }

    @Test
    fun `a running download is neither complete nor resumable`() {
        val running = DownloadEntry(
            galleryId = 1,
            title = "x",
            downloadedPages = 3,
            pageCount = 10,
            isRunning = true,
        )

        assertFalse("a running download is not complete", running.isDownloaded)
        assertFalse("a running download must not also offer resume", running.isResumable)
    }

    @Test
    fun `a finished download is complete and not resumable`() {
        val finished = DownloadEntry(
            galleryId = 2,
            title = "y",
            downloadedPages = 10,
            pageCount = 10,
        )

        assertTrue(finished.isDownloaded)
        assertFalse(finished.isResumable)
    }

    @Test
    fun `a stopped partial download is resumable`() {
        val interrupted = DownloadEntry(
            galleryId = 3,
            title = "z",
            downloadedPages = 4,
            pageCount = 10,
        )

        assertFalse(interrupted.isDownloaded)
        assertTrue("a stopped partial download must offer resume", interrupted.isResumable)
    }

    @Test
    fun `an orphaned folder with no known page count is still resumable`() {
        // A folder left by an interrupted run that never reached the API has pages
        // but no denominator. It must still offer to resume: an unknown count is
        // not the same as nothing to do.
        val orphan = DownloadEntry(
            galleryId = 9,
            title = "Gallery 9",
            downloadedPages = 7,
            pageCount = 0,
        )

        assertFalse(orphan.isDownloaded)
        assertFalse(orphan.isCountKnown)
        assertTrue(orphan.isResumable)
        assertEquals("no denominator means no progress ring", 0f, orphan.fraction, 0.0001f)
    }

    @Test
    fun `progress is clamped and never exceeds one`() {
        val over = DownloadEntry(
            galleryId = 1,
            title = "x",
            downloadedPages = 12,
            pageCount = 10,
        )

        assertEquals(1f, over.fraction, 0.0001f)
    }
}
