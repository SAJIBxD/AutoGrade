package com.autograde.ui.theme

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier

/**
 * Screen background. Kept as a modifier so screens don't need to change if the
 * backdrop treatment does; currently a flat neutral for a minimal look.
 */
fun Modifier.auroraBackground(): Modifier = this.background(Bg)
