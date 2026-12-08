package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import com.example.ui.tokens.AurevaRadii

val AurevaShapes = Shapes(
    small = RoundedCornerShape(AurevaRadii.sm),
    medium = RoundedCornerShape(AurevaRadii.md),
    large = RoundedCornerShape(AurevaRadii.lg),
    extraLarge = RoundedCornerShape(AurevaRadii.xl)
)
