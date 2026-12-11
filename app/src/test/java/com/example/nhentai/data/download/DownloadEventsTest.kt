package com.example.nhentai.data.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Verifies observer reference counting on [DownloadEvents], which governs whether
 * [MangaDownloadWorker] publishes intermediate WorkManager progress updates.
 */
class DownloadEventsTest {

    @Test
    fun `hasActiveObservers defaults to false`() {
        val events = DownloadEvents()
        assertFalse(events.hasActiveObservers)
    }

    @Test
    fun `tracks nested register and unregister transitions accurately`() {
        val events = DownloadEvents()

        events.registerObserver()
        assertTrue(events.hasActiveObservers)

        events.registerObserver()
        assertTrue(events.hasActiveObservers)

        events.unregisterObserver()
        assertTrue("second observer is still active", events.hasActiveObservers)

        events.unregisterObserver()
        assertFalse("all observers have unregistered", events.hasActiveObservers)
    }

    @Test
    fun `extra unregister calls clamp at zero without underflowing`() {
        val events = DownloadEvents()

        events.unregisterObserver()
        events.unregisterObserver()
        assertFalse(events.hasActiveObservers)

        events.registerObserver()
        assertTrue("first real registration must flip active flag immediately", events.hasActiveObservers)

        events.unregisterObserver()
        assertFalse(events.hasActiveObservers)
    }

    @Test
    fun `concurrent register and unregister calls balance back to zero`() {
        val events = DownloadEvents()
        val threadCount = 16
        val iterations = 200
        val startGate = CountDownLatch(1)
        val doneGate = CountDownLatch(threadCount)

        repeat(threadCount) { idx ->
            thread(name = "observer-count-$idx") {
                startGate.await()
                repeat(iterations) {
                    events.registerObserver()
                    events.unregisterObserver()
                }
                doneGate.countDown()
            }
        }

        startGate.countDown()
        assertTrue("all worker threads should finish", doneGate.await(5, TimeUnit.SECONDS))
        assertFalse("balanced register/unregister pairs must leave zero active observers", events.hasActiveObservers)
    }
}
