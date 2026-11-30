package com.moonglish.app.media

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign

/**
 * Decodificador de BlurHash, o código curto da imagem borrada do primeiro quadro do trecho (P31,
 * `LessonSummary.poster_blurhash`). Segue o algoritmo de referência (github.com/woltapp/blurhash,
 * licença MIT, `Algorithm.md` e o decodificador TypeScript oficial): base 83, componente DC em sRGB,
 * componentes AC quantizados e a soma de cossenos em sRGB linear.
 *
 * Implementado aqui em vez de uma biblioteca: são poucas linhas, sem dependência nova, e o mesmo
 * algoritmo do `internal/blurhash` do backend.
 *
 * Valor inválido (tamanho, caractere fora da base 83 ou componentes fora de 1 a 9) devolve `null`,
 * sem exceção: a página fica com o fundo de mídia de hoje.
 */
object BlurHash {
    /** Os 83 dígitos da base 83 do BlurHash, em ordem de valor. */
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#$%*+,-.:;=?@[]^_{|}~"

    private const val MAX_SIZE_FLAG = 80
    private const val MAX_COMPONENTS = 9
    private const val MIN_LENGTH = 6
    private const val HEADER_LENGTH = 4
    private const val QUANT_LEVELS = 19
    private const val QUANT_MIDDLE = 9.0
    private const val MAX_VALUE_DIVISOR = 166.0
    private const val CHANNEL_MAX = 255
    private const val OPAQUE = 0xFF shl 24

    /**
     * Desenha [hash] em [width] x [height] pixels ARGB opacos, linha a linha. [punch] reforça o
     * contraste como na referência (1 = sem mudança). `null` quando o código é inválido.
     */
    fun decode(
        hash: String?,
        width: Int,
        height: Int,
        punch: Double = 1.0,
    ): IntArray? {
        if (hash == null || width < 1 || height < 1 || hash.length < MIN_LENGTH) return null
        val digits = IntArray(hash.length)
        for (index in hash.indices) {
            val digit = ALPHABET.indexOf(hash[index])
            if (digit < 0) return null
            digits[index] = digit
        }
        val sizeFlag = digits[0]
        if (sizeFlag > MAX_SIZE_FLAG) return null
        val numY = sizeFlag / MAX_COMPONENTS + 1
        val numX = sizeFlag % MAX_COMPONENTS + 1
        if (hash.length != HEADER_LENGTH + 2 * numX * numY) return null

        val maximumValue = (digits[1] + 1) / MAX_VALUE_DIVISOR * punch
        val colors =
            Array(numX * numY) { component ->
                if (component == 0) {
                    decodeDc(valueOf(digits, 2, HEADER_LENGTH + 2))
                } else {
                    decodeAc(valueOf(digits, HEADER_LENGTH + component * 2, HEADER_LENGTH + 2 + component * 2), maximumValue)
                }
            }

        // Mesma expressão da referência (PI * x * i / largura), calculada uma vez por eixo.
        val cosX = DoubleArray(width * numX) { cos(PI * (it / numX) * (it % numX) / width) }
        val cosY = DoubleArray(height * numY) { cos(PI * (it / numY) * (it % numY) / height) }
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var r = 0.0
                var g = 0.0
                var b = 0.0
                for (j in 0 until numY) {
                    for (i in 0 until numX) {
                        val basis = cosX[x * numX + i] * cosY[y * numY + j]
                        val color = colors[i + j * numX]
                        r += color[0] * basis
                        g += color[1] * basis
                        b += color[2] * basis
                    }
                }
                pixels[y * width + x] = OPAQUE or (linearToSrgb(r) shl 16) or (linearToSrgb(g) shl 8) or linearToSrgb(b)
            }
        }
        return pixels
    }

    private fun valueOf(
        digits: IntArray,
        from: Int,
        to: Int,
    ): Int {
        var value = 0
        for (index in from until to) value = value * ALPHABET.length + digits[index]
        return value
    }

    private fun decodeDc(value: Int): DoubleArray =
        doubleArrayOf(
            srgbToLinear(value shr 16),
            srgbToLinear((value shr 8) and CHANNEL_MAX),
            srgbToLinear(value and CHANNEL_MAX),
        )

    private fun decodeAc(
        value: Int,
        maximumValue: Double,
    ): DoubleArray =
        doubleArrayOf(
            signPow((value / (QUANT_LEVELS * QUANT_LEVELS) - QUANT_MIDDLE) / QUANT_MIDDLE) * maximumValue,
            signPow((value / QUANT_LEVELS % QUANT_LEVELS - QUANT_MIDDLE) / QUANT_MIDDLE) * maximumValue,
            signPow((value % QUANT_LEVELS - QUANT_MIDDLE) / QUANT_MIDDLE) * maximumValue,
        )

    private fun signPow(value: Double): Double = sign(value) * abs(value).pow(2.0)

    private fun srgbToLinear(channel: Int): Double {
        val value = channel / CHANNEL_MAX.toDouble()
        return if (value <= SRGB_LINEAR_LIMIT) value / SRGB_LINEAR_SLOPE else ((value + SRGB_OFFSET) / (1 + SRGB_OFFSET)).pow(SRGB_GAMMA)
    }

    private fun linearToSrgb(linear: Double): Int {
        val value = linear.coerceIn(0.0, 1.0)
        return if (value <= LINEAR_SRGB_LIMIT) {
            (value * SRGB_LINEAR_SLOPE * CHANNEL_MAX + ROUNDING).toInt()
        } else {
            (((1 + SRGB_OFFSET) * value.pow(1 / SRGB_GAMMA) - SRGB_OFFSET) * CHANNEL_MAX + ROUNDING).toInt()
        }
    }

    private const val SRGB_LINEAR_LIMIT = 0.04045
    private const val LINEAR_SRGB_LIMIT = 0.0031308
    private const val SRGB_LINEAR_SLOPE = 12.92
    private const val SRGB_OFFSET = 0.055
    private const val SRGB_GAMMA = 2.4
    private const val ROUNDING = 0.5
}
