package app.simple.felicity.decorations.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import app.simple.felicity.decorations.typeface.TypeFace
import app.simple.felicity.shared.utils.ColorUtils.toHalfAlpha
import app.simple.felicity.shared.utils.ColorUtils.toQuarterAlpha
import app.simple.felicity.theme.interfaces.ThemeChangedListener
import app.simple.felicity.theme.managers.ThemeManager
import app.simple.felicity.theme.models.Accent
import app.simple.felicity.theme.models.Theme
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * A static line chart of an averaged magnitude spectrum, drawn on a logarithmic
 * frequency axis (20 Hz to Nyquist) with a fixed dB scale.
 *
 * It's meant for the audio analysis dialog: feed it the dB value of every FFT bin with
 * [setSpectrum] and it draws the curve, a light grid, a few frequency/dB labels, and
 * optionally a dashed marker at the estimated bandwidth of the track.
 */
class SpectrumGraphView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), ThemeChangedListener {

    private var spectrumDb: FloatArray = FloatArray(0)
    private var sampleRate = 44_100
    private var markerHz = -1f

    private val density = resources.displayMetrics.density

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }

    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 4f * density), 0f)
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 9f, resources.displayMetrics)
    }

    private val linePath = Path()
    private val fillPath = Path()

    init {
        if (!isInEditMode) {
            textPaint.typeface = TypeFace.getRegularTypeFace(context)
        }

        updateColors()
    }

    /**
     * Sets the spectrum to draw.
     *
     * @param levelsDb dB level of every FFT bin, evenly spaced from 0 Hz to Nyquist.
     * @param sampleRate sample rate the spectrum was computed at.
     * @param markerHz frequency to highlight with a dashed line, or a negative value for none.
     */
    fun setSpectrum(levelsDb: FloatArray, sampleRate: Int, markerHz: Float = -1f) {
        this.spectrumDb = levelsDb
        this.sampleRate = sampleRate
        this.markerHz = markerHz
        invalidate()
    }

    private fun updateColors() {
        if (!isInEditMode) {
            linePaint.color = ThemeManager.accent.primaryAccentColor
            fillPaint.color = ThemeManager.accent.primaryAccentColor.toQuarterAlpha()
            markerPaint.color = ThemeManager.theme.textViewTheme.secondaryTextColor
            gridPaint.color = ThemeManager.theme.viewGroupTheme.dividerColor.toHalfAlpha()
            textPaint.color = ThemeManager.theme.textViewTheme.tertiaryTextColor
        } else {
            linePaint.color = 0xFF2980B9.toInt()
            fillPaint.color = 0x402980B9
            markerPaint.color = 0x88000000.toInt()
            gridPaint.color = 0x40000000
            textPaint.color = 0x88000000.toInt()
        }
    }

    private val nyquist: Float
        get() = sampleRate / 2f

    /** Maps a frequency to an x coordinate on the logarithmic axis. */
    private fun xForHz(hz: Float, left: Float, chartWidth: Float): Float {
        val minLog = ln(MIN_HZ)
        val maxLog = ln(nyquist)
        val clamped = hz.coerceIn(MIN_HZ, nyquist)
        return left + (ln(clamped) - minLog) / (maxLog - minLog) * chartWidth
    }

    /** Maps a dB level to a y coordinate. */
    private fun yForDb(db: Float, top: Float, chartHeight: Float): Float {
        val clamped = db.coerceIn(DB_FLOOR, DB_CEIL)
        return top + (DB_CEIL - clamped) / (DB_CEIL - DB_FLOOR) * chartHeight
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val labelHeight = textPaint.textSize + 4f * density
        val left = paddingLeft.toFloat() + textPaint.measureText("-120") + 4f * density
        val top = paddingTop.toFloat()
        val right = (width - paddingRight).toFloat()
        val bottom = (height - paddingBottom).toFloat() - labelHeight
        val chartWidth = right - left
        val chartHeight = bottom - top

        if (chartWidth <= 0f || chartHeight <= 0f) return

        // Horizontal dB grid
        textPaint.textAlign = Paint.Align.RIGHT
        var db = DB_CEIL
        while (db >= DB_FLOOR) {
            val y = yForDb(db, top, chartHeight)
            canvas.drawLine(left, y, right, y, gridPaint)
            canvas.drawText(db.toInt().toString(), left - 4f * density, y + textPaint.textSize / 3f, textPaint)
            db -= DB_STEP
        }

        // Vertical frequency grid
        textPaint.textAlign = Paint.Align.CENTER
        for (hz in GRID_FREQUENCIES) {
            if (hz >= nyquist) continue
            val x = xForHz(hz, left, chartWidth)
            canvas.drawLine(x, top, x, bottom, gridPaint)
            if (LABELED_FREQUENCIES.any { it == hz }) {
                canvas.drawText(formatHz(hz), x, bottom + labelHeight - 2f * density, textPaint)
            }
        }

        if (spectrumDb.size < 2) return

        // Spectrum curve: skip bins below 20 Hz, and when several bins land on the same
        // pixel (plenty of them up high on a log axis) keep only the loudest one.
        val binHz = nyquist / (spectrumDb.size - 1)
        linePath.rewind()
        fillPath.rewind()

        var started = false
        var lastPixel = Int.MIN_VALUE
        var pixelMax = DB_FLOOR
        var firstX = left
        var lastX = left

        for (k in 1 until spectrumDb.size) {
            val hz = k * binHz
            if (hz < MIN_HZ) continue

            val x = xForHz(hz, left, chartWidth)
            val pixel = x.toInt()

            if (pixel == lastPixel && k != spectrumDb.size - 1) {
                pixelMax = max(pixelMax, spectrumDb[k])
                continue
            }

            val level = if (pixel == lastPixel) max(pixelMax, spectrumDb[k]) else spectrumDb[k]
            val y = yForDb(level, top, chartHeight)

            if (!started) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, bottom)
                fillPath.lineTo(x, y)
                firstX = x
                started = true
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }

            lastX = x
            lastPixel = pixel
            pixelMax = spectrumDb[k]
        }

        if (started) {
            fillPath.lineTo(lastX, bottom)
            fillPath.lineTo(firstX, bottom)
            fillPath.close()
            canvas.drawPath(fillPath, fillPaint)
            canvas.drawPath(linePath, linePaint)
        }

        if (markerHz > MIN_HZ && markerHz < nyquist) {
            val x = xForHz(markerHz, left, chartWidth)
            canvas.drawLine(x, top, x, bottom, markerPaint)
        }
    }

    private fun formatHz(hz: Float): String {
        return if (hz >= 1000f) "${(hz / 1000f).toInt()}k" else hz.toInt().toString()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        // Default to a pleasant aspect ratio when the height is left to wrap_content
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.EXACTLY) {
            val desired = (measuredWidth * 0.45f).toInt()
            val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.AT_MOST) {
                min(desired, MeasureSpec.getSize(heightMeasureSpec))
            } else {
                desired
            }
            setMeasuredDimension(measuredWidth, height)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!isInEditMode) {
            ThemeManager.addListener(this)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (!isInEditMode) {
            ThemeManager.removeListener(this)
        }
    }

    override fun onAccentChanged(accent: Accent) {
        super.onAccentChanged(accent)
        updateColors()
        invalidate()
    }

    override fun onThemeChanged(theme: Theme, animate: Boolean) {
        super.onThemeChanged(theme, animate)
        updateColors()
        invalidate()
    }

    companion object {
        private const val MIN_HZ = 20f
        private const val DB_CEIL = 0f
        private const val DB_FLOOR = -120f
        private const val DB_STEP = 20f

        private val GRID_FREQUENCIES = floatArrayOf(
                50f, 100f, 200f, 500f, 1_000f, 2_000f, 5_000f,
                10_000f, 16_000f, 20_000f, 40_000f, 80_000f)

        private val LABELED_FREQUENCIES = floatArrayOf(
                100f, 1_000f, 10_000f, 20_000f, 40_000f, 80_000f)
    }
}
