package org.callapp.regularenglish.ads

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView

/**
 * Anchored adaptive banner: full container width, height optimized by
 * AdMob for the device/orientation (standard replacement for the fixed
 * 320x50 BANNER). Callers reserve [AdSize.height] while loading and may
 * collapse on [onFailed] so no empty gap remains. Mirrors the FPMI
 * ads/AdMobBanner.kt contract.
 */
@Composable
fun AdMobBanner(
    modifier: Modifier = Modifier,
    adSize: AdSize? = null,
    onLoaded: () -> Unit = {},
    onFailed: () -> Unit = {}
) {
    var adLoaded by remember { mutableStateOf(false) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            val size = adSize ?: AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(
                context,
                (context.resources.displayMetrics.widthPixels /
                    context.resources.displayMetrics.density).toInt()
            )
            AdView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                adUnitId = AdMobConfig.BANNER_AD_UNIT_ID
                setAdSize(size)
                alpha = 0f
                adListener = object : AdListener() {
                    override fun onAdLoaded() { adLoaded = true; onLoaded() }
                    override fun onAdFailedToLoad(error: com.google.android.gms.ads.LoadAdError) { adLoaded = false; onFailed() }
                }
                loadAd(AdRequest.Builder().build())
            }
        },
        update = { adView -> adView.alpha = if (adLoaded) 1f else 0f }
    )
}
