package app.simple.felicity.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A small, allocation-free iterative radix-2 FFT used by the audio analyzer.
 *
 * All the expensive bits (twiddle factors, bit-reversal table and the Hann window)
 * are computed once in the constructor, so [transform] can be called thousands of
 * times on a single song without creating any garbage.
 *
 * @param size number of points, must be a power of two.
 */
class Fft(val size: Int) {

    private val cosTable = FloatArray(size / 2)
    private val sinTable = FloatArray(size / 2)
    private val bitReverse = IntArray(size)

    /**
     * Precomputed Hann window. Applied by the caller before [transform]; exposed here
     * so the window and the FFT size can never drift apart.
     */
    val hannWindow = FloatArray(size)

    init {
        require(size >= 2 && (size and (size - 1)) == 0) { "FFT size must be a power of two" }

        for (i in 0 until size / 2) {
            val angle = -2.0 * PI * i / size
            cosTable[i] = cos(angle).toFloat()
            sinTable[i] = sin(angle).toFloat()
        }

        val bits = Integer.numberOfTrailingZeros(size)
        for (i in 0 until size) {
            bitReverse[i] = Integer.reverse(i) ushr (32 - bits)
        }

        for (i in 0 until size) {
            hannWindow[i] = (0.5 - 0.5 * cos(2.0 * PI * i / (size - 1))).toFloat()
        }
    }

    /**
     * Performs an in-place forward FFT.
     *
     * @param re real parts, length [size]
     * @param im imaginary parts, length [size]
     */
    fun transform(re: FloatArray, im: FloatArray) {
        // Bit-reversal permutation
        for (i in 0 until size) {
            val j = bitReverse[i]
            if (j > i) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }

        // Cooley-Tukey butterflies
        var half = 1
        while (half < size) {
            val step = size / (half * 2)
            var start = 0
            while (start < size) {
                var k = 0
                for (j in start until start + half) {
                    val wr = cosTable[k]
                    val wi = sinTable[k]
                    val l = j + half
                    val xr = re[l] * wr - im[l] * wi
                    val xi = re[l] * wi + im[l] * wr
                    re[l] = re[j] - xr
                    im[l] = im[j] - xi
                    re[j] += xr
                    im[j] += xi
                    k += step
                }
                start += half * 2
            }
            half *= 2
        }
    }
}
