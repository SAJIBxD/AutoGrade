package com.autograde.ui.theme

import androidx.compose.ui.graphics.Color

// --- Brand: indigo/violet (matches the Markwise mockup) ---
val Accent = Color(0xFF5B4BE0)
val AccentDark = Color(0xFF4A3ACF)
val AccentSoft = Color(0xFFEDEBFD)
val AccentSubtle = Color(0xFFF4F3FE)

// --- Neutrals ---
val Ink = Color(0xFF1B1B2F)
val Muted = Color(0xFF6B7280)
val MutedSoft = Color(0xFF9AA0AE)
val Bg = Color(0xFFF6F6FB)
val Surface = Color(0xFFFFFFFF)
val Line = Color(0xFFE6E6F2)
val Track = Color(0xFFE9E9F5)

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
