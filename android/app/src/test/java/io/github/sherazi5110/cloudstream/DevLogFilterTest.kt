package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only the app's own errors start a Sentry report, not the phone's (lines as Sentry received them). */
class DevLogFilterTest {
    @Test fun systemNoiseIsNotReported() {
        listOf(
            "12-16 09:36:36.286 E/VibratorHalWrapper( 1234): Invalid frequency profile received from HAL. resonantFrequencyHz=NaN",
            "12-16 09:36:36.286 E/libc    ( 1234): Access denied finding property \"ro.vendor.sys.NVRM_GPU_DEFAULT_DEVICE_INDEX\"",
            "12-16 09:36:36.286 E/ResourceType( 1234): Invalid resource ID 0x00000000.",
            "12-16 09:36:36.286 E/ExoPlayerImplInternal( 1234): Playback error",
            "12-16 09:36:36.286 E/cr_VariationsSeedLoader( 1234): variations_seed_loader.cc:36",
            "12-16 09:36:36.286 E/stremio ( 1234): https://x/meta.json: kotlinx.coroutines.JobCancellationException: StandaloneCoroutine was cancelled",
            "12-16 09:36:36.286 W/player  ( 1234): a warning only",
            // The phone's services naming the app, and a phone maker's own diagnostic trace (Sentry, December 2026).
            "12-27 06:59:01.000 E/clearcut( 1234): Config package com.google.android.gms.clearcut_client#io.github.sherazi5110.cloudstream cannot use FILE backing",
            "12-27 03:30:01.000 E/libprocessgroup( 1234): failed to find setSchedAffinity method io.github.sherazi5110.cloudstream",
            "12-27 08:16:01.000 E/OplusAppStartup( 1234):  task mode===1task pkg name ==io.github.sherazi5110.cloudstream",
            "12-25 16:15:11.466 E/ViewRootImplExtImpl(21124): \tat io.github.sherazi5110.cloudstream.CrashReport.guardMainThread\$lambda\$0(CrashReport.kt:64)",
        ).forEach { assertFalse(it, DevLog.isAppError(it)) }
    }

    @Test fun appErrorsAreReported() {
        assertTrue(DevLog.isAppError("12-16 09:36:36.286 E/player  ( 1234): ExoPlayer: Source error"))
        assertTrue(DevLog.isAppError("12-16 09:36:36.286 E/AndroidRuntime( 1234): FATAL EXCEPTION: main"))
        assertTrue(DevLog.isAppError("12-16 09:36:36.286 E/Compose ( 1234): \tat io.github.sherazi5110.cloudstream.ui.HomeScreen"))
    }
}
