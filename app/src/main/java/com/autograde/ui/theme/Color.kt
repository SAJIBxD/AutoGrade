package com.autograde.ui.theme

import androidx.compose.ui.graphics.Color

// Design tokens for AutoGrade. The look is deliberately quiet: neutral surfaces,
// ink text, hairline borders, and one indigo accent reserved for what needs it —
// the primary action, the current selection, focus, and key figures.

// --- Accent (indigo) ---
/** Primary accent. Main actions, selected tab, focus rings, active step, key figures. */
val Accent = Color(0xFF5B4BE0)

/** Pressed state for accent-filled surfaces. */
val AccentPressed = Color(0xFF4A3ACF)

/** Faint accent ground for avatar initials and selected pills; pairs with [Accent] text or icons. */
val AccentSoft = Color(0xFFF1EFFE)

// --- Neutrals ---
val Ink = Color(0xFF14141A)
/** Secondary text. 5.4:1 on [Bg], AA for body copy. */
val Muted = Color(0xFF6B6B76)
val Bg = Color(0xFFFAFAFB)
val Surface = Color(0xFFFFFFFF)
/** Border for inputs and cards. */
val Line = Color(0xFFE8E8EE)
/** Hairline between rows, the bottom bar, and disabled fills. */
val Track = Color(0xFFF0F0F4)

// --- Status ---
// Text colours for state labels; each is ≥ 4.5:1 on its own tinted fill.
val AmberBg = Color(0xFFFFF1DC)
val AmberText = Color(0xFFB45309)
val GreenBg = Color(0xFFDCFCE7)
val GreenText = Color(0xFF15803D)
val BlueText = Color(0xFF1D4ED8)
val RedBg = Color(0xFFFEE2E2)
val RedText = Color(0xFFB91C1C)

// --- Answer review (SheetReviewScreen option buttons) ---
// A stored answer that matches the key. Deeper than GreenText so "the student got
// this one" reads stronger than the key's own lighter green (GreenKey).
val GreenDeep = Color(0xFF3E7B56)
val GreenKey = Color(0xFFD5E8DC)

// A stored answer that is *wrong*. Darker than RedText so the misread mark reads
// as filled-in rather than the pale RedBg hint the key's own bubble uses.
val RedDeep = Color(0xFFA94442)

// Needs-review marker (SheetReviewScreen).
val ReviewBorder = Color(0xFFFFC46B)
