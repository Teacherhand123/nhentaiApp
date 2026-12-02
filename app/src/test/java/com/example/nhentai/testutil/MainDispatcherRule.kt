package com.example.nhentai.testutil

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Replaces `Dispatchers.Main` for the duration of a test.
 *
 * `viewModelScope` is built on `Dispatchers.Main.immediate`, which does not exist
 * in a plain JVM test -- touching a view model without this rule throws
 * "Module with the Main dispatcher had failed to initialize" rather than failing
 * an assertion.
 *
 * [StandardTestDispatcher] rather than `UnconfinedTestDispatcher` on purpose: the
 * coroutines should *not* run eagerly. Several of the behaviours under test are
 * about ordering and cancellation -- whether a job was cancelled before its
 * result landed, whether a second submit interleaved with the first -- and an
 * unconfined dispatcher runs each coroutine to completion at the point it is
 * launched, which hides exactly those races.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val testDispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {

    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
