package app.simple.felicity.glide.transformation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import java.security.MessageDigest
import kotlin.math.max

/**
 * Replaces the album cover with a smooth background made from its own colors, for the
 * player's gradient and radial-glow backgrounds.
 *
 * The cover is shrunk to a few pixels and the most vivid one becomes the main color.
 * The average color, darkened, becomes the deep color at the far end. A [radial]
 * backdrop glows from just above the center; otherwise the colors run diagonally
 * from the top-left corner to the bottom-right one.
 */
class AlbumColorBackdrop(private val radial: Boolean) : BitmapTransformation() {

    override fun transform(pool: BitmapPool, toTransform: Bitmap, outWidth: Int, outHeight: Int): Bitmap {
        val width = toTransform.width.coerceAtLeast(1)
        val height = toTransform.height.coerceAtLeast(1)

        val sample = Bitmap.createScaledBitmap(toTransform, SAMPLE_SIZE, SAMPLE_SIZE, true)
        val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
        sample.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        if (sample !== toTransform) sample.recycle()

        val hsv = FloatArray(3)
        var vivid = pixels[0]
        var bestScore = -1f
        var red = 0L
        var green = 0L
        var blue = 0L
        for (pixel in pixels) {
            Color.colorToHSV(pixel, hsv)
            val score = hsv[1] * hsv[2]
            if (score > bestScore) {
                bestScore = score
                vivid = pixel
            }
            red += Color.red(pixel)
            green += Color.green(pixel)
            blue += Color.blue(pixel)
        }
        val count = pixels.size
        val average = Color.rgb((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())

        val main = tune(vivid, minValue = 0.50f, maxValue = 0.82f)
        val middle = tune(ColorUtils.blendARGB(vivid, average, 0.45f), minValue = 0.28f, maxValue = 0.50f)
        val deep = tune(average, minValue = 0.08f, maxValue = 0.16f)

        val output = pool.get(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val colors = intArrayOf(main, middle, deep)

        if (radial) {
            // The backdrop is center-cropped onto a tall screen, so only the middle strip of
            // this square is visible. A tight glow centered on the album art shows as a halo
            // around the cover, fading to the deep color toward the top and bottom.
            canvas.drawColor(deep)
            paint.shader = RadialGradient(
                    width * 0.5f, height * 0.32f, max(width, height) * 0.42f,
                    colors, floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
        } else {
            paint.shader = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    colors, floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        return output
    }

    /**
     * Keeps a color's hue but moves its brightness into [minValue]..[maxValue] and gives
     * colored (not grey) pixels enough saturation to read as a color behind the scrim.
     */
    private fun tune(color: Int, minValue: Float, maxValue: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        if (hsv[1] > GREY_SATURATION) {
            hsv[1] = hsv[1].coerceIn(MIN_SATURATION, MAX_SATURATION)
        }
        hsv[2] = hsv[2].coerceIn(minValue, maxValue)
        return Color.HSVToColor(hsv)
    }

    override fun equals(other: Any?): Boolean {
        return other is AlbumColorBackdrop && other.radial == radial
    }

    override fun hashCode(): Int {
        return ID.hashCode() * 31 + if (radial) 1 else 0
    }

    override fun updateDiskCacheKey(messageDigest: MessageDigest) {
        messageDigest.update((ID + radial).toByteArray(CHARSET))
    }

    companion object {
        private const val ID = "app.simple.felicity.glide.transformation.AlbumColorBackdrop.v2"
        private const val SAMPLE_SIZE = 8
        private const val GREY_SATURATION = 0.08f
        private const val MIN_SATURATION = 0.45f
        private const val MAX_SATURATION = 0.85f
    }
}
