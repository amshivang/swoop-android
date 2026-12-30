// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Corner radius hierarchy for Meta Design System surfaces, cards, inputs, and pills. */
object MetaRadius {
    val xs = 2.dp
    val sm = 4.dp
    val md = 6.dp
    val lg = 8.dp
    val xl = 16.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    val feature = 40.dp
    val full = 100.dp
}

/** Spatial rhythm tokens on a clean 4/8 dp scale. */
object MetaSpace {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 10.dp
    val md = 12.dp
    val base = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 40.dp
}

/** Shared Compose shapes built from [MetaRadius]. */
object MetaShapes {
    val pill = RoundedCornerShape(MetaRadius.full)
    val input = RoundedCornerShape(MetaRadius.lg)
    val card = RoundedCornerShape(MetaRadius.xl)
    val softCard = RoundedCornerShape(MetaRadius.xxl)
    val hero = RoundedCornerShape(MetaRadius.xxxl)
    val feature = RoundedCornerShape(MetaRadius.feature)
    val chip = RoundedCornerShape(MetaRadius.sm)
}
