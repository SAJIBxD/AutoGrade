package com.autograde.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Modern gradient definitions for enhanced visual appeal
object EnhancedGradients {
    // Primary gradient for hero sections and CTAs
    val Primary = Brush.linearGradient(
        0f to Color(0xFF5B4BE0),
        0.5f to Color(0xFF8B5CF6),
        1f to Color(0xFFE879F9)
    )

    // Deep hero used on the home card — stays readable under white text.
    val Hero = Brush.linearGradient(
        0f to Color(0xFF3E2FC4),
        0.55f to Color(0xFF6B4FF0),
        1f to Color(0xFF9C6BFF)
    )

    // Calmer two-stop gradient for filled buttons.
    val Button = Brush.linearGradient(
        0f to Color(0xFF5B4BE0),
        1f to Color(0xFF7C5CFF)
    )

    // Soft tinted card surfaces.
    val IndigoTint = Brush.linearGradient(
        0f to Color(0xFFE9E6FF),
        1f to Color(0xFFF6F4FF)
    )
    val MintTint = Brush.linearGradient(
        0f to Color(0xFFDCFCE7),
        1f to Color(0xFFF1FDF6)
    )
    val AmberTint = Brush.linearGradient(
        0f to Color(0xFFFFF1DC),
        1f to Color(0xFFFFFAF2)
    )
    val RoseTint = Brush.linearGradient(
        0f to Color(0xFFFFE4E6),
        1f to Color(0xFFFFF5F6)
    )

    // Subtle accent gradient for subtle elements
    val AccentSoft = Brush.linearGradient(
        0f to Color(0xFFEDEBFD),
        1f to Color(0xFFF4F3FE)
    )
    
    // Success gradient for positive states
    val Success = Brush.linearGradient(
        0f to Color(0xFF10B981),
        1f to Color(0xFF34D399)
    )
    
    // Warning gradient for attention states
    val Warning = Brush.linearGradient(
        0f to Color(0xFFF59E0B),
        1f to Color(0xFFFBBF24)
    )
    
    // Error gradient for error states
    val Error = Brush.linearGradient(
        0f to Color(0xFFEF4444),
        1f to Color(0xFFF87171)
    )
    
    // Background gradients
    val Background = Brush.radialGradient(
        0f to Color(0xFFF6F6FB),
        1f to Color(0xFFF9FAFB)
    )
    
    val SurfaceGradient = Brush.linearGradient(
        0f to Color(0xFFFFFFFF),
        1f to Color(0xFFF8FAFC)
    )
}
