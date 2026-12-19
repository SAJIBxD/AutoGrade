package com.autograde.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// Corner scale. Three radii cover the app: cards, form fields and buttons,
// and small controls (chips, tiles, thumbnails).
val Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

val CardCorner = RoundedCornerShape(16.dp)
val FieldCorner = RoundedCornerShape(12.dp)
val TileCorner = RoundedCornerShape(8.dp)
