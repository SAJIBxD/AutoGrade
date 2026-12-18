package com.autograde.ui.theme

import androidx.compose.ui.graphics.Color

// --- Brand: indigo/violet (matches the Markwise mockup) ---
val Accent = Color(0xFF5B4BE0)
val AccentDark = Color(0xFF4A3ACF)
val AccentDeep = Color(0xFF3A2BB8)
val AccentSoft = Color(0xFFEDEBFD)
val AccentSubtle = Color(0xFFF4F3FE)
val Violet = Color(0xFF8B5CF6)
val Magenta = Color(0xFFE879F9)
val Mint = Color(0xFF34D399)
val Sky = Color(0xFF38BDF8)
val Coral = Color(0xFFFB7185)

// --- Neutrals ---
val Ink = Color(0xFF14141A)
val Muted = Color(0xFF6B6B76)
val MutedSoft = Color(0xFF9A9AA5)
val Bg = Color(0xFFFAFAFB)
val Surface = Color(0xFFFFFFFF)
val Line = Color(0xFFE8E8EE)
val Track = Color(0xFFEFEFF3)

// --- Status chips ---
val AmberBg = Color(0xFFFFF1DC)
val AmberText = Color(0xFFB45309)
val AmberBorder = Color(0xFFF7D9AE)
val GreenBg = Color(0xFFDCFCE7)
val GreenText = Color(0xFF15803D)
val GreenBorder = Color(0xFFB8E6CB)
val BlueBg = Color(0xFFDBEAFE)
val BlueText = Color(0xFF1D4ED8)
val RedBg = Color(0xFFFEE2E2)
val RedText = Color(0xFFB91C1C)
val RedBorder = Color(0xFFF6C6C6)

// Error text and destructive dialog actions.
val ErrorRed = Color(0xFFB3261E)

// Needs-review card (SheetReviewScreen).
val ReviewBg = Color(0xFFFFF3E6)
val ReviewBorder = Color(0xFFFFC46B)
val ReviewText = Color(0xFF8A5A00)

// --- Answer review (SheetReviewScreen option buttons) ---
// A stored answer that matches the key. Deeper than GreenText so "the student got
// this one" reads stronger than the key's own lighter green (GreenBg + GreenText).
val GreenDeep = Color(0xFF3E7B56)

val GreenKey = Color(0xFFD5E8DC)

// A stored answer that is *wrong*. Darker than RedText so the misread mark reads
// as filled-in rather than the pale RedBg hint the key's own bubble uses.
val RedDeep = Color(0xFFA94442)

// --- Camera / scan surface ---
val DarkBg = Color(0xFF12121C)
val DarkSurface = Color(0xFF1F1F2E)

// --- Legacy typography tokens (still referenced by Type.kt) ---
val AgText = Color(0xFF1B1B2F)
val AgTextDim = Color(0xFF6B7280)
