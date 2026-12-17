package app.simple.felicity.decorations.pager

import kotlin.math.abs

/**
 * Transitions for full-width album-art pages, used through [FelicityPager.pageTransformer].
 *
 * Every transformer gets the page and its distance from the center in page widths
 * (0 = centered, negative = leaving to the left, positive = coming from the right).
 * Pages one or more widths away are left alone, so pages at rest sit exactly where the
 * plain slide puts them and only the centered page can be touched.
 */
object PageTransitions {

    /** Both covers stay in place; the old one fades out while the new one fades in. */
    val fade: CarouselPageTransformer = CarouselPageTransformer { page, position ->
        if (position <= -1f || position >= 1f) return@CarouselPageTransformer
        page.translationX -= position * page.width
        page.alpha = 1f - abs(position)
    }

    /** Covers sit on the faces of a turning cube. */
    val cube: CarouselPageTransformer = CarouselPageTransformer { page, position ->
        if (position <= -1f || position >= 1f) return@CarouselPageTransformer
        page.cameraDistance = page.resources.displayMetrics.density * CAMERA_DISTANCE
        page.pivotX = if (position < 0f) page.width.toFloat() else 0f
        page.pivotY = page.height * 0.5f
        page.rotationY = 90f * position
    }

    /** The old cover slides away while the new one rises from behind it. */
    val depth: CarouselPageTransformer = CarouselPageTransformer { page, position ->
        if (position <= 0f || position >= 1f) return@CarouselPageTransformer
        // Drawn below the cover that is sliding away, so it is revealed rather than overlaid.
        page.translationZ = -1f
        page.translationX -= position * page.width
        page.alpha = 1f - position
        val scale = DEPTH_MIN_SCALE + (1f - DEPTH_MIN_SCALE) * (1f - position)
        page.scaleX = scale
        page.scaleY = scale
    }

    /** The cover turns over like a card to show the next one on its back. */
    val flip: CarouselPageTransformer = CarouselPageTransformer { page, position ->
        if (position <= -1f || position >= 1f) return@CarouselPageTransformer
        page.translationX -= position * page.width
        page.cameraDistance = page.resources.displayMetrics.density * CAMERA_DISTANCE * 1.5f
        page.rotationY = 180f * position
        page.alpha = if (abs(position) < 0.5f) 1f else 0f
    }

    private const val CAMERA_DISTANCE = 8000f
    private const val DEPTH_MIN_SCALE = 0.78f
}
