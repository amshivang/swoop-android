// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test fun comparesSemanticVersionsCleanly() {
        assertTrue(UpdateChecker.isNewerVersion("v1.0.2", "1.0.1"))
        assertTrue(UpdateChecker.isNewerVersion("1.2.0", "1.1.9"))
        assertTrue(UpdateChecker.isNewerVersion("1.0.1", "1.0"))
        assertFalse(UpdateChecker.isNewerVersion("1.0.1", "1.0.1"))
        assertFalse(UpdateChecker.isNewerVersion("v1.0.0", "1.0.1"))
        assertFalse(UpdateChecker.isNewerVersion("invalid", "1.0.1"))
    }

    @Test fun parsesLatestReleaseApkAndRejectsForeignHosts() {
        val valid = """
            {
              "tag_name": "v1.2.0",
              "html_url": "https://github.com/amshivang/swoop-android/releases/tag/v1.2.0",
              "assets": [
                {"name": "Swoop-Muse-Pair.exe", "browser_download_url": "https://github.com/amshivang/swoop-android/releases/download/v1.2.0/Swoop-Muse-Pair.exe"},
                {"name": "swoop-android-v1.2.0.apk", "browser_download_url": "https://github.com/amshivang/swoop-android/releases/download/v1.2.0/swoop-android-v1.2.0.apk"}
              ]
            }
        """.trimIndent()
        val state = UpdateChecker.parseRelease(valid, "1.0.1") as UpdateState.Available
        assertEquals("1.2.0", state.version)
        assertTrue(state.downloadUrl.endsWith("swoop-android-v1.2.0.apk"))

        val upToDate = UpdateChecker.parseRelease(valid, "1.2.0")
        assertTrue(upToDate is UpdateState.UpToDate)

        val evil = """
            {
              "tag_name": "v9.9.9",
              "html_url": "https://evil.example/release",
              "assets": [
                {"name": "swoop.apk", "browser_download_url": "https://evil.example/swoop.apk"}
              ]
            }
        """.trimIndent()
        val fallback = UpdateChecker.parseRelease(evil, "1.0.1") as UpdateState.Available
        assertEquals(UpdateChecker.RELEASES_URL, fallback.downloadUrl)
        assertEquals(UpdateChecker.RELEASES_URL, fallback.releaseUrl)
    }
}
