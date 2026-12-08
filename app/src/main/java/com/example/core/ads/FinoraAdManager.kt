package com.example.core.ads

import android.app.Activity
import android.content.Context
import android.os.Bundle
import com.example.BuildConfig
import com.example.core.config.FinoraFeatureFlags
import com.google.ads.mediation.admob.AdMobAdapter
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Centralized Google AdMob configuration and privacy-first consent/request helper for FINORA.
 *
 * Security & Policy invariants:
 * - Production App ID is strictly declared in AndroidManifest.xml (ca-app-pub-2255916819367878~9805121566).
 * - Production Ad Unit ID (ca-app-pub-2255916819367878/4152680494) is used only in non-debug builds
 *   and strictly in approved passive browsing placements (Overview, Khata Overview bottom, More bottom).
 * - Debug builds automatically use Google's official test adaptive banner Ad Unit ID to prevent
 *   accidental clicks or invalid traffic on production inventory during development/QA.
 * - First 24 hours after first launch remain completely ad-free ([isAdFreeWindowActive]).
 * - Never attaches financial records, workspace data, AI prompts, Khata details, location, or PII to ad requests.
 */
object FinoraAdConfig {
    const val ADMOB_APP_ID = "ca-app-pub-2255916819367878~9805121566"
    const val PRODUCTION_OVERVIEW_BANNER_AD_UNIT_ID = "ca-app-pub-2255916819367878/4152680494"
    const val DEBUG_TEST_BANNER_AD_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"
    const val FIRST_24H_AD_FREE_WINDOW_MS = FinoraFeatureFlags.FIRST_24H_AD_FREE_WINDOW_MS

    /**
     * Strict allowlist of passive browsing screens where adaptive banners may appear.
     * Sprint 3 optimization: consolidated to ONE consistent, visible, non-intrusive mid-content
     * banner slot on the primary Personal Overview dashboard (removed bottom-of-page banners on
     * Khata and More). Auth, Onboarding, PIN/Biometric App Lock, Account Deletion, Khata,
     * Transaction entry/confirmation, Security settings, and Reports/PDF screens are strictly excluded.
     */
    val APPROVED_BANNER_ROUTES: Set<String> = setOf(
        com.example.core.model.FinoraRoutes.PERSONAL_OVERVIEW
    )

    fun isApprovedBannerRoute(route: String?): Boolean =
        !route.isNullOrBlank() && APPROVED_BANNER_ROUTES.contains(route)

    fun bannerAdUnitId(isDebugBuild: Boolean = BuildConfig.DEBUG): String {
        return if (isDebugBuild) DEBUG_TEST_BANNER_AD_UNIT_ID else PRODUCTION_OVERVIEW_BANNER_AD_UNIT_ID
    }

    fun isAdFreeWindowActive(
        firstLaunchEpochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis(),
        lastObservedEpochMs: Long = 0L
    ): Boolean {
        if (firstLaunchEpochMs <= 0L) return true
        // Use the highest observed clock timestamp so rolling device time backward cannot extend the 24h window.
        val effectiveNowMs = maxOf(nowEpochMs, lastObservedEpochMs)
        // If current wall clock is set earlier than the recorded registration timestamp, treat as clock skew and do not extend grace indefinitely.
        if (effectiveNowMs < firstLaunchEpochMs) return false
        return (effectiveNowMs - firstLaunchEpochMs) < FIRST_24H_AD_FREE_WINDOW_MS
    }
}

enum class AdPersonalizationMode {
    FOLLOW_CONSENT,
    NON_PERSONALIZED_ONLY
}

data class FinoraAdConsentUiState(
    val consentChecked: Boolean = false,
    val canRequestAds: Boolean = false,
    val sdkInitialized: Boolean = false,
    val privacyOptionsRequired: Boolean = false,
    val nonPersonalizedOnly: Boolean = false,
    val lastError: String? = null
)

/**
 * Pure request builder separating privacy rules from Android Activity lifecycle for deterministic testing.
 */
object FinoraAdRequestFactory {
    fun buildPrivacySafeAdRequest(
        nonPersonalizedOnly: Boolean,
        extraBundleRecorder: ((Bundle) -> Unit)? = null
    ): AdRequest {
        val builder = AdRequest.Builder()
        if (nonPersonalizedOnly) {
            val extras = Bundle().apply {
                putString("npa", "1")
            }
            extraBundleRecorder?.invoke(extras)
            builder.addNetworkExtrasBundle(AdMobAdapter::class.java, extras)
        } else {
            extraBundleRecorder?.invoke(Bundle())
        }
        return builder.build()
    }
}

/**
 * Asynchronous non-blocking AdMob & UMP Consent Coordinator.
 * Must NEVER block cold startup, logo reveal, authentication, or financial entry flows.
 */
object FinoraAdManager {
    private val sdkInitStarted = AtomicBoolean(false)
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(FinoraAdConsentUiState())
    val state: StateFlow<FinoraAdConsentUiState> = _state.asStateFlow()

    fun refreshConsentAndInitializeAsync(
        activity: Activity,
        userOptedOutPersonalizedAds: Boolean = false
    ) {
        val appContext = activity.applicationContext
        val params = ConsentRequestParameters.Builder()
            .setTagForUnderAgeOfConsent(false)
            .build()

        runCatching {
            val consentInfo = UserMessagingPlatform.getConsentInformation(appContext)
            syncStateFromConsentInfo(consentInfo, userOptedOutPersonalizedAds)

            if (consentInfo.canRequestAds()) {
                initializeMobileAdsAsync(appContext)
            }

            consentInfo.requestConsentInfoUpdate(
                activity,
                params,
                {
                    syncStateFromConsentInfo(consentInfo, userOptedOutPersonalizedAds)
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                        val privacyRequired = consentInfo.privacyOptionsRequirementStatus ==
                            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                        val canRequest = consentInfo.canRequestAds()
                        _state.value = _state.value.copy(
                            consentChecked = true,
                            canRequestAds = canRequest,
                            privacyOptionsRequired = privacyRequired,
                            nonPersonalizedOnly = userOptedOutPersonalizedAds || !isFullPersonalizedConsentGranted(consentInfo),
                            lastError = formError?.message
                        )
                        if (canRequest) {
                            initializeMobileAdsAsync(appContext)
                        }
                    }
                },
                { requestError ->
                    // Offline or UMP fetch error must degrade gracefully; check previously cached consent status
                    val cachedCanRequest = consentInfo.canRequestAds()
                    _state.value = _state.value.copy(
                        consentChecked = true,
                        canRequestAds = cachedCanRequest,
                        nonPersonalizedOnly = true,
                        lastError = requestError.message
                    )
                    if (cachedCanRequest) {
                        initializeMobileAdsAsync(appContext)
                    }
                }
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(
                consentChecked = true,
                canRequestAds = false,
                nonPersonalizedOnly = true,
                lastError = err.message
            )
        }
    }

    fun showPrivacyOptionsForm(activity: Activity, onDismissed: (String?) -> Unit = {}) {
        runCatching {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
                val consentInfo = UserMessagingPlatform.getConsentInformation(activity.applicationContext)
                syncStateFromConsentInfo(consentInfo, _state.value.nonPersonalizedOnly)
                onDismissed(formError?.message)
            }
        }.onFailure {
            onDismissed(it.message ?: "Privacy options form is currently unavailable.")
        }
    }

    fun setNonPersonalizedPreference(nonPersonalizedOnly: Boolean) {
        _state.value = _state.value.copy(nonPersonalizedOnly = nonPersonalizedOnly)
    }

    internal fun resetForTesting() {
        sdkInitStarted.set(false)
        _state.value = FinoraAdConsentUiState()
    }

    internal fun setStateForTesting(newState: FinoraAdConsentUiState) {
        _state.value = newState
    }

    private fun syncStateFromConsentInfo(
        consentInfo: ConsentInformation,
        userOptedOutPersonalizedAds: Boolean
    ) {
        val privacyRequired = consentInfo.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        val canRequest = consentInfo.canRequestAds()
        _state.value = _state.value.copy(
            consentChecked = true,
            canRequestAds = canRequest,
            privacyOptionsRequired = privacyRequired,
            nonPersonalizedOnly = userOptedOutPersonalizedAds || !isFullPersonalizedConsentGranted(consentInfo)
        )
    }

    private fun isFullPersonalizedConsentGranted(consentInfo: ConsentInformation): Boolean {
        return consentInfo.consentStatus == ConsentInformation.ConsentStatus.OBTAINED ||
            consentInfo.consentStatus == ConsentInformation.ConsentStatus.NOT_REQUIRED
    }

    private fun initializeMobileAdsAsync(appContext: Context) {
        if (!sdkInitStarted.compareAndSet(false, true)) return
        bgScope.launch {
            runCatching {
                val requestConfig = RequestConfiguration.Builder()
                    .setTagForChildDirectedTreatment(RequestConfiguration.TAG_FOR_CHILD_DIRECTED_TREATMENT_FALSE)
                    .setTagForUnderAgeOfConsent(RequestConfiguration.TAG_FOR_UNDER_AGE_OF_CONSENT_FALSE)
                    .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_PG)
                    .build()
                MobileAds.setRequestConfiguration(requestConfig)
                MobileAds.initialize(appContext) {
                    _state.value = _state.value.copy(sdkInitialized = true)
                }
            }.onFailure { err ->
                sdkInitStarted.set(false)
                _state.value = _state.value.copy(
                    sdkInitialized = false,
                    lastError = err.message
                )
            }
        }
    }
}
