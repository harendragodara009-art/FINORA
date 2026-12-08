package com.example.ui.components

import android.content.Context
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.core.ads.FinoraAdConfig
import com.example.core.ads.FinoraAdManager
import com.example.core.ads.FinoraAdRequestFactory
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

/**
 * Separated, non-intrusive Adaptive Banner ad placement for FINORA's approved passive browsing screens
 * (Overview, Digital Khata bottom, More directory bottom).
 * - Uses [FinoraAdConfig.bannerAdUnitId] (test ID in debug builds, ca-app-pub-2255916819367878/4152680494 in release).
 * - Enforces the first 24 hours ad-free period ([isAdFreePeriod]).
 * - Respects UMP consent and attaches `npa=1` when personalized ads are declined.
 * - Never renders a visible empty frame or "Loading" label before `onAdLoaded()` succeeds;
 *   collapses cleanly on load failure or unconsented state.
 */
@Composable
fun FinoraOverviewAdBanner(
    modifier: Modifier = Modifier,
    isAdFreePeriod: Boolean = false,
    adLoader: ((Context, Int, Boolean, onLoaded: () -> Unit, onFailed: () -> Unit) -> AdView?)? = null
) {
    val consentState by FinoraAdManager.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val extended = LocalAurevaColors.current

    // Suppress ads during the initial 24-hour ad-free window or before UMP consent permits requests.
    if (isAdFreePeriod || !consentState.canRequestAds) return

    var adFailed by remember { mutableStateOf(false) }
    var adLoaded by remember { mutableStateOf(false) }

    if (adFailed) return

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .testTag("overview_ad_banner_container")
    ) {
        val adWidthDp = maxWidth.value.toInt().coerceAtLeast(320)
        val unitId = remember { FinoraAdConfig.bannerAdUnitId(BuildConfig.DEBUG) }

        val adView = remember(unitId, adWidthDp, consentState.nonPersonalizedOnly) {
            adFailed = false
            adLoaded = false
            runCatching {
                if (adLoader != null) {
                    adLoader(
                        context,
                        adWidthDp,
                        consentState.nonPersonalizedOnly,
                        { adLoaded = true },
                        {
                            adFailed = true
                            adLoaded = false
                        }
                    )
                } else {
                    AdView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                        adUnitId = unitId
                        setAdSize(
                            AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, adWidthDp)
                        )
                        adListener = object : AdListener() {
                            override fun onAdLoaded() {
                                adLoaded = true
                                adFailed = false
                            }

                            override fun onAdFailedToLoad(error: LoadAdError) {
                                adFailed = true
                                adLoaded = false
                            }
                        }
                        loadAd(
                            FinoraAdRequestFactory.buildPrivacySafeAdRequest(
                                nonPersonalizedOnly = consentState.nonPersonalizedOnly
                            )
                        )
                    }
                }
            }.getOrNull().also { created ->
                if (created == null) adFailed = true
            }
        }

        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(adView, lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> runCatching { adView?.pause() }
                    Lifecycle.Event.ON_RESUME -> runCatching { adView?.resume() }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                runCatching { adView?.destroy() }
            }
        }

        if (adView != null && !adFailed) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (adLoaded) Modifier.testTag("overview_ad_banner_surface")
                        else Modifier.height(0.dp)
                    ),
                shape = RoundedCornerShape(AurevaRadii.lg),
                color = if (adLoaded) extended.elevatedSurface.copy(alpha = 0.72f) else Color.Transparent,
                border = if (adLoaded) BorderStroke(1.dp, extended.subtleBorder.copy(alpha = 0.7f)) else null
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (adLoaded) Modifier.padding(horizontal = AurevaSpacing.sm, vertical = AurevaSpacing.xs)
                            else Modifier
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = if (adLoaded) Arrangement.spacedBy(4.dp) else Arrangement.Top
                ) {
                    AnimatedVisibility(
                        visible = adLoaded,
                        enter = fadeIn()
                    ) {
                        Text(
                            text = "Sponsored",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.textMuted,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    AndroidView(
                        factory = {
                            (adView.parent as? ViewGroup)?.removeView(adView)
                            adView
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
