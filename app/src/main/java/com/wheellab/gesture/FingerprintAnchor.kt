package com.wheellab.gesture

/** The grey fingerprint target in the supplied 943 × 2048 portrait screenshot. */
object FingerprintAnchor {
    const val HIT_RADIUS_DP=46.0
    const val SCREEN_X = 471.5f / 943f
    const val SCREEN_Y = 1555f / 2048f

    data class Fractions(val x: Float, val y: Float)

    /** Translate a full-display point into the actual, inset-aware gesture canvas. */
    fun inCanvas(screenLeft: Int, screenTop: Int, screenWidth: Int, screenHeight: Int,
                 canvasLeft: Int, canvasTop: Int, canvasWidth: Int, canvasHeight: Int): Fractions? {
        if (screenWidth <= 0 || screenHeight <= 0 || canvasWidth <= 0 || canvasHeight <= 0) return null
        val x = (screenLeft + screenWidth * SCREEN_X - canvasLeft) / canvasWidth
        val y = (screenTop + screenHeight * SCREEN_Y - canvasTop) / canvasHeight
        // Keep the trigger reachable if the app is in a small/non-fullscreen window.
        return Fractions(x.coerceIn(.10f, .90f), y.coerceIn(.30f, .97f))
    }

    /** 0.1.0 saved its default even when the user had changed unrelated settings. */
    fun isLegacyManual(x: Float, y: Float): Boolean =
        x.isFinite() && y.isFinite() && (x != .50f || y != .82f)
}
