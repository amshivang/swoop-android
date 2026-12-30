// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.core

import kotlin.test.Test
import kotlin.test.assertEquals

class GadgetIdentityTest {
    @Test
    fun museListsThePhoneUnderTheAndroidName() {
        assertEquals("Swoop Android", GadgetIdentity.DISPLAY_NAME)
        assertEquals("swoop-android", GadgetIdentity.MODEL_ID)
    }
}
