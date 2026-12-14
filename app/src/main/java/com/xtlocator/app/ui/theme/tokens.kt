package com.xtlocator.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * XT Locator design tokens (spec Phase 1).
 *
 * Single source of truth for color roles, spacing, shape, elevation, motion and
 * typography. Screens must consume these tokens (usually via MaterialTheme) instead
 * of raw dp/color literals.
 */

// ---------------------------------------------------------------------------
// Brand palette (raw values — themes map these onto semantic roles)
// ---------------------------------------------------------------------------

val XtBlue = Color(0xFF4F8CFF)
val XtMint = Color(0xFF7BE0C3)
val XtAmber = Color(0xFFFFC466)
val XtRed = Color(0xFFFF6B6B)
val XtInk = Color(0xFF0B1020)
val XtSurface = Color(0xFF141B31)
val XtSurfaceHigh = Color(0xFF1D2742)
val XtOutline = Color(0xFF33405F)
val XtTextDim = Color(0xFFA8B3CC)

// ---------------------------------------------------------------------------
// Semantic status colors (shared by both themes; tinted surfaces are theme-local)
// ---------------------------------------------------------------------------

object XtStatus {
    /** Success / "applied" / connected. */
    val Success = XtMint
    /** Warning / degraded / "local only" / unencrypted. */
    val Warning = XtAmber
    /** Error / failed / disconnected. */
    val Error = XtRed
    /** Neutral information. */
    val Info = XtBlue
    /** Offline / disabled. */
    val Offline = XtTextDim
}

// ---------------------------------------------------------------------------
// Spacing scale (4 dp base grid)
// ---------------------------------------------------------------------------

object XtSpacing {
    /** 2 dp — hairline inset. */
    val xxxs = 2.dp
    /** 4 dp — icon/label micro gap. */
    val xxs = 4.dp
    /** 8 dp — compact gap inside rows. */
    val xs = 8.dp
    /** 12 dp — standard internal padding. */
    val sm = 12.dp
    /** 16 dp — card padding / list item padding. */
    val md = 16.dp
    /** 24 dp — section spacing. */
    val lg = 24.dp
    /** 32 dp — screen-level separation. */
    val xl = 32.dp
    /** 48 dp — hero / empty-state breathing room. */
    val xxl = 48.dp
}

// ---------------------------------------------------------------------------
// Shape scale
// ---------------------------------------------------------------------------

object XtShape {
    /** Inputs, chips, small controls. */
    val sm = RoundedCornerShape(10.dp)
    /** Cards, sheets. */
    val md = RoundedCornerShape(14.dp)
    /** Large surfaces, dialogs. */
    val lg = RoundedCornerShape(20.dp)
    /** Pills, badges. */
    val full = RoundedCornerShape(50)
}

// ---------------------------------------------------------------------------
// Elevation scale (tonal first; shadow only where a surface floats)
// ---------------------------------------------------------------------------

object XtElevation {
    /** Resting card. */
    val none = 0.dp
    /** Raised card / bottom bar. */
    val raised = 2.dp
    /** Sheets, dialogs. */
    val overlay = 8.dp
    /** Floating action / popover. */
    val floating = 12.dp
}

// ---------------------------------------------------------------------------
// Motion scale
// ---------------------------------------------------------------------------

object XtMotion {
    /** Micro: toggle, pill, hover feedback. */
    val quickMs = 120
    /** Standard: screen content transitions. */
    val standardMs = 220
    /** Emphasis: sheet/dialog entrance. */
    val emphasisMs = 320
}

// ---------------------------------------------------------------------------
// Typography
// ---------------------------------------------------------------------------

private fun style(
    size: Int,
    weight: FontWeight,
    lineHeight: Int,
    letterSpacing: Double = 0.0
) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontSize = size.sp,
    fontWeight = weight,
    lineHeight = lineHeight.sp,
    letterSpacing = letterSpacing.sp
)

val XtTypography = Typography(
    displaySmall = style(36, FontWeight.SemiBold, 44, -0.2),
    headlineMedium = style(28, FontWeight.SemiBold, 36, -0.1),
    headlineSmall = style(24, FontWeight.SemiBold, 32),
    titleLarge = style(20, FontWeight.SemiBold, 28),
    titleMedium = style(16, FontWeight.SemiBold, 24),
    titleSmall = style(14, FontWeight.SemiBold, 20),
    bodyLarge = style(16, FontWeight.Normal, 24),
    bodyMedium = style(14, FontWeight.Normal, 20),
    bodySmall = style(12, FontWeight.Normal, 16),
    labelLarge = style(14, FontWeight.Medium, 20, 0.1),
    labelMedium = style(12, FontWeight.Medium, 16, 0.2),
    labelSmall = style(11, FontWeight.Medium, 14, 0.3)
)

// ---------------------------------------------------------------------------
// Touch targets (accessibility)
// ---------------------------------------------------------------------------

object XtTouch {
    /** Minimum tappable dimension per Material accessibility guidance. */
    val min = 48.dp
}
