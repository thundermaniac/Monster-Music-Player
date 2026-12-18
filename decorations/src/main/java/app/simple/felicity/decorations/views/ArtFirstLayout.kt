package app.simple.felicity.decorations.views

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import kotlin.math.min

/**
 * Stacks a square album-art view on top of a controls view.
 *
 * The art is as wide as the layout allows, and only shrinks when the controls would otherwise
 * not fit below it (short screens, split screen). The controls always get all the height that
 * is left, so weighted spacers inside them spread the rows out on tall screens.
 *
 * Expects exactly two children: the art first, then the controls.
 */
class ArtFirstLayout @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0
) : ViewGroup(context, attrs, defStyleAttr) {

    private val art: View get() = getChildAt(0)
    private val controls: View get() = getChildAt(1)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        check(childCount == 2) { "ArtFirstLayout needs an art view and a controls view" }
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val lp = art.layoutParams as MarginLayoutParams
        val verticalMargins = lp.topMargin + lp.bottomMargin
        val exactWidth = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)

        // The least the controls need, with their spacers collapsed
        controls.measure(exactWidth, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val artSize = min(w - lp.leftMargin - lp.rightMargin, h - verticalMargins - controls.measuredHeight)
            .coerceAtLeast(0)

        val artSpec = MeasureSpec.makeMeasureSpec(artSize, MeasureSpec.EXACTLY)
        art.measure(artSpec, artSpec)
        val controlsHeight = (h - verticalMargins - artSize).coerceAtLeast(0)
        controls.measure(exactWidth, MeasureSpec.makeMeasureSpec(controlsHeight, MeasureSpec.EXACTLY))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val lp = art.layoutParams as MarginLayoutParams
        val artLeft = (r - l - art.measuredWidth) / 2
        art.layout(artLeft, lp.topMargin, artLeft + art.measuredWidth, lp.topMargin + art.measuredHeight)
        val controlsTop = lp.topMargin + art.measuredHeight + lp.bottomMargin
        controls.layout(0, controlsTop, controls.measuredWidth, controlsTop + controls.measuredHeight)
    }

    override fun generateLayoutParams(attrs: AttributeSet?): LayoutParams = MarginLayoutParams(context, attrs)
    override fun generateLayoutParams(p: LayoutParams?): LayoutParams = MarginLayoutParams(p)
    override fun generateDefaultLayoutParams(): LayoutParams =
        MarginLayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)

    override fun checkLayoutParams(p: LayoutParams?): Boolean = p is MarginLayoutParams
}
