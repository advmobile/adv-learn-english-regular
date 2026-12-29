package org.callapp.regularenglish.config

import androidx.compose.ui.graphics.Color

/** The only app-specific configuration required when cloning an AdvMobile app. */
object AppConfig {
    const val APP_ID = "learn-english-regular"
    const val APP_NAME = "Learn English Regular"
    const val APP_TYPE = "adv"
    const val CONTENT_LANGUAGE = "vi"
    const val API_BASE_URL = "https://api.speakhub.org/api/apps/learn-english-regular/"
    const val API_SCHEMA_VERSION = 1
}

/** Stitch palette (flagship standard), violet primary + pastels. */
object AppBrandPalette {
    // Stitch design system (2026-12-28): violet primary, lavender-tinted
    // off-white background, pastel feature tints, dark ink text.
    val primary = Color(0xFF6D28D9)
    val accent = Color(0xFF7C3AED)
    val accentDark = Color(0xFF5B21B6)
    val accentDeep = Color(0xFF2E1065)
    val background = Color(0xFFFBF9FF)
    val onBackground = Color(0xFF1F2430)
    val mutedText = Color(0xFF6B7280)
    val surface = Color.White
    val surfaceContainer = Color(0xFFEDE9FE)
    val softAccent = Color(0xFFEDE9FE)
    val secondary = Color(0xFFF59E0B)
    val secondarySoft = Color(0xFFFEF3C7)
    val secondaryText = Color(0xFF92400E)
    val secondaryContainer = Color(0xFFFEF3C7)
    val error = Color(0xFFDC2626)
    val errorSoft = Color(0xFFFFE4E6)
    // Pastel feature/topic tints (Stitch)
    val pastelLavender = Color(0xFFEDE9FE)
    val pastelRose = Color(0xFFFFE4E6)
    val pastelMint = Color(0xFFD1FAE5)
    val pastelPeach = Color(0xFFFFEDD5)
    val pastelSky = Color(0xFFDBEAFE)
    val pastelButter = Color(0xFFFEF3C7)
    val success = Color(0xFF059669)
    val successSoft = Color(0xFFD1FAE5)
}
