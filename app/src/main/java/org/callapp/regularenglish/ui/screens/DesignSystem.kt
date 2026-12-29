package org.callapp.regularenglish.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import org.callapp.regularenglish.R
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import org.callapp.regularenglish.ads.AdMobBanner
import org.callapp.regularenglish.config.AppBrandPalette
import org.callapp.regularenglish.BuildConfig

/**
 * Stitch design system for the ADV subsystem (2026-12-28), mirroring the
 * FPMI ui/screens/DesignSystem.kt: off-white lavender background, violet
 * primary, pastel feature tints, white/pastel cards at 24dp radius, pill
 * chips, slim stats strip, full-width bottom bar. Palette tokens live in
 * advmobile/config/AppConfig.kt (AppBrandPalette).
 */

@Composable
internal fun Modifier.roundClick(onClick: () -> Unit): Modifier = clickable(
    interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick
)

internal val Emerald = AppBrandPalette.accent
internal val Primary = AppBrandPalette.primary
internal val TealDark = AppBrandPalette.accentDark
internal val Forest = AppBrandPalette.accentDeep
internal val Mint = AppBrandPalette.background
internal val Ink = AppBrandPalette.onBackground
internal val MutedInk = AppBrandPalette.mutedText
internal val SurfaceWhite = AppBrandPalette.surface
internal val SurfaceContainer = AppBrandPalette.surfaceContainer
internal val SoftAccent = AppBrandPalette.softAccent
internal val Gold = AppBrandPalette.secondary
internal val AmberSoft = AppBrandPalette.secondarySoft
internal val AmberText = AppBrandPalette.secondaryText
internal val AmberContainer = AppBrandPalette.secondaryContainer
internal val Error = AppBrandPalette.error
internal val ErrorSoft = AppBrandPalette.errorSoft
internal val AppCardShape = RoundedCornerShape(24.dp)
internal val PastelLavender = AppBrandPalette.pastelLavender
internal val PastelRose = AppBrandPalette.pastelRose
internal val PastelMint = AppBrandPalette.pastelMint
internal val PastelPeach = AppBrandPalette.pastelPeach
internal val PastelSky = AppBrandPalette.pastelSky
internal val PastelButter = AppBrandPalette.pastelButter
internal val Success = AppBrandPalette.success
internal val Pastels = listOf(PastelLavender, PastelRose, PastelMint, PastelPeach, PastelSky, PastelButter)
internal val ControlShape = RoundedCornerShape(16.dp)
internal val PillShape = RoundedCornerShape(50)

@Composable
internal fun AppPage(showBanner: Boolean = true, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(containerColor = Mint) { padding ->
        Box(Modifier.fillMaxSize().background(Mint)) { content(padding) }
    }
}

/**
 * Stitch back pill: minimum 48dp touch target (Material guideline),
 * comfortable horizontal padding, pastel surface — never bare low text.
 */
@Composable
internal fun StitchBackButton(label: String = "Back", modifier: Modifier = Modifier, onBack: () -> Unit) {
    Surface(
        onClick = onBack, shape = PillShape, color = PastelLavender,
        shadowElevation = 2.dp, modifier = modifier.heightIn(min = 48.dp)
    ) {
        Box(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (label.isBlank()) "‹" else "‹  $label",
                color = Primary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

/**
 * Inline anchored adaptive banner: full content width (screen padding
 * supplies the margin), exact adaptive height reserved while loading so
 * layout never jumps, collapses entirely if the ad fails.
 * AdMob policy: no "ADVERTISEMENT" label, and never clip/round/shadow
 * the ad creative itself — plain rectangular banner only. Built-in
 * 16dp clearance above and below so the ad never sits against buttons
 * or other interactive elements (accidental-click policy).
 */
@Composable
internal fun InlineAdBanner(modifier: Modifier = Modifier) {
    if (!BuildConfig.SHOW_ADS) return
    var failed by remember { mutableStateOf(false) }
    if (failed) return
    val context = androidx.compose.ui.platform.LocalContext.current
    BoxWithConstraints(modifier.fillMaxWidth().padding(vertical = 16.dp)) {
        val widthDp = maxWidth.value.toInt()
        val adSize = remember(widthDp) {
            com.google.android.gms.ads.AdSize
                .getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp)
        }
        Box(Modifier.fillMaxWidth().height(adSize.height.dp)) {
            AdMobBanner(
                Modifier.fillMaxSize(),
                adSize = adSize,
                onFailed = { failed = true }
            )
        }
    }
}

@Composable
internal fun WhiteCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.shadow(12.dp, AppCardShape, ambientColor = Emerald.copy(alpha = .16f), spotColor = Color.Black.copy(alpha = .08f)),
        shape = AppCardShape,
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, Emerald.copy(alpha = .14f))
    ) { content() }
}

/** Stitch pill chip (e.g. "+20 XP", "A2", "Sentence 3/10"). */
@Composable
internal fun StitchPill(text: String, container: Color = SurfaceWhite, content: Color = Ink) {
    Surface(shape = PillShape, color = container) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = content, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
    }
}

/** Stitch thin rounded progress bar. */
@Composable
internal fun StitchProgress(fraction: Float, color: Color = Primary, track: Color = Color.White.copy(alpha = .65f)) {
    Box(Modifier.fillMaxWidth().height(7.dp).background(track, PillShape)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(7.dp).background(color, PillShape))
    }
}

/** Stitch pastel quick-action tile (2x2 grids). Min-height matches FPMI. */
@Composable
internal fun QuickTile(modifier: Modifier, icon: String, title: String, subtitle: String, tint: Color, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 132.dp), shape = AppCardShape, color = tint) {
        Column(Modifier.padding(16.dp)) {
            Surface(shape = ControlShape, color = SurfaceWhite, modifier = Modifier.size(38.dp)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(icon, fontSize = 18.sp) }
            }
            Spacer(Modifier.height(10.dp))
            Text(title, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp, maxLines = 1)
            Text(subtitle, color = MutedInk, fontSize = 11.5.sp, lineHeight = 15.sp, maxLines = 2)
        }
    }
}

/**
 * Stitch bottom navigation, replacing the old floating dock.
 * Signature and call sites are unchanged: Home / Practice / Review /
 * Profile. Full-width white bar, light-violet pill behind the selected
 * icon, icon + label always visible, system navigation-bar inset spacer
 * so labels stay clear of the phone's navigation bar.
 */
@Composable
internal fun FloatingBottomDock(active: String, onHome: () -> Unit, onLearn: () -> Unit, onPractice: () -> Unit, onReview: () -> Unit, onProfile: () -> Unit) {
    Surface(color = SurfaceWhite, shadowElevation = 10.dp) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StitchTab("⌂", stringResource(R.string.home), active == "home", onHome)
                StitchTab("▤", stringResource(R.string.learn), active == "learn", onLearn)
                StitchTab("◉", stringResource(R.string.practice), active == "practice", onPractice)
                StitchTab("↻", stringResource(R.string.review), active == "review", onReview)
                StitchTab("profile", "Me", active == "profile", onProfile)
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.StitchTab(icon: String, label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.weight(1f).roundClick(onClick).padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(shape = PillShape, color = if (selected) PastelLavender else Color.Transparent) {
            Box(Modifier.width(52.dp).height(28.dp), contentAlignment = Alignment.Center) {
                if (icon == "profile") ProfileGlyph(if (selected) Primary else MutedInk)
                else Text(icon, color = if (selected) Primary else MutedInk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(label, color = if (selected) Primary else MutedInk, fontSize = 10.5.sp, fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium, modifier = Modifier.padding(top = 2.dp), maxLines = 1)
    }
}

@Composable
internal fun ProfileGlyph(color: Color, modifier: Modifier = Modifier.width(20.dp).height(20.dp)) {
    Canvas(modifier) {
        drawCircle(color = color, radius = size.minDimension * .22f, center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * .31f))
        drawRoundRect(color = color, topLeft = androidx.compose.ui.geometry.Offset(size.width * .22f, size.height * .55f), size = androidx.compose.ui.geometry.Size(size.width * .56f, size.height * .33f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * .22f), style = Fill)
    }
}
