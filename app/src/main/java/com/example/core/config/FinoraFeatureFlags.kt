package com.example.core.config

/**
 * Centralized feature toggles and operational policy constants for FINORA.
 * Preserves underlying implementations intact while cleanly controlling rollout state.
 */
object FinoraFeatureFlags {
    /**
     * AI Assistant is temporarily gated behind a polished Coming Soon experience
     * while live Gemini / Firebase AI Logic remains intact for future activation.
     */
    const val AI_ASSISTANT_LIVE: Boolean = false

    /**
     * Honest non-fabricated response returned when a user submits a prompt while AI is Coming Soon.
     */
    const val AI_COMING_SOON_REPLY: String = "AI is coming soon. This feature is not live yet."

    /**
     * All newly installed FINORA users receive a full 24-hour ad-free window starting at first launch.
     */
    const val FIRST_24H_AD_FREE_WINDOW_MS: Long = 24L * 60L * 60L * 1000L
}
