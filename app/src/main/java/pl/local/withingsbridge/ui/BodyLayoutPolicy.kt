package pl.local.withingsbridge.ui

/**
 * Pure width/count policy for the Body composition layout. The three-column layout needs at least four tiles and
 * enough width for two readable side columns plus the proportional silhouette. Anything narrower falls back to a
 * stacked/grid layout instead of squeezing or clipping card content.
 */
internal object BodyLayoutPolicy {
    const val MIN_SIDE_CARDS = 4
    const val MIN_SIDE_WIDTH_DP = 300f
    const val MIN_TWO_COLUMN_WIDTH_DP = 280f

    fun useSideColumns(cardCount: Int, availableWidthDp: Float, largeText: Boolean): Boolean =
        cardCount >= MIN_SIDE_CARDS &&
            availableWidthDp >= MIN_SIDE_WIDTH_DP &&
            !largeText

    fun fallbackGridColumns(availableWidthDp: Float, largeText: Boolean): Int =
        if (largeText || availableWidthDp < MIN_TWO_COLUMN_WIDTH_DP) 1 else 2
}
