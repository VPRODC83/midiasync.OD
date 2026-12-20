package app.midiasync.od.core

import java.io.InputStream
import java.util.Base64

/**
 * QuickXorHash — o mesmo algoritmo que o OneDrive usa para calcular a "impressão digital"
 * de cada arquivo no servidor (campo file.hashes.quickXorHash da Microsoft Graph).
 *
 * Portado da implementação de referência publicada pela Microsoft.
 * Resultado: 20 bytes. A Graph devolve em Base64; o rclone mostra em hexadecimal.
 */
class QuickXorHash {
    private val data = LongArray(CELLS)
    private var lengthSoFar = 0L
    private var shiftSoFar = 0

    fun update(array: ByteArray, offset: Int = 0, count: Int = array.size) {
        var vectorArrayIndex = shiftSoFar / 64
        var vectorOffset = shiftSoFar % 64
        val iterations = minOf(count, WIDTH_IN_BITS)

        for (i in 0 until iterations) {
            val isLastCell = vectorArrayIndex == CELLS - 1
            val bitsInVectorCell = if (isLastCell) BITS_IN_LAST_CELL else 64

            if (vectorOffset <= bitsInVectorCell - 8) {
                var j = offset + i
                while (j < count + offset) {
                    data[vectorArrayIndex] = data[vectorArrayIndex] xor
                        ((array[j].toLong() and 0xFF) shl vectorOffset)
                    j += WIDTH_IN_BITS
                }
            } else {
                val index1 = vectorArrayIndex
                val index2 = if (isLastCell) 0 else vectorArrayIndex + 1
                val low = bitsInVectorCell - vectorOffset
                var xored = 0
                var j = offset + i
                while (j < count + offset) {
                    xored = xored xor (array[j].toInt() and 0xFF)
                    j += WIDTH_IN_BITS
                }
                data[index1] = data[index1] xor (xored.toLong() shl vectorOffset)
                data[index2] = data[index2] xor (xored.toLong() ushr low)
            }

            vectorOffset += SHIFT
            while (vectorOffset >= bitsInVectorCell) {
                vectorArrayIndex = if (isLastCell) 0 else vectorArrayIndex + 1
                vectorOffset -= bitsInVectorCell
            }
        }
        shiftSoFar = ((shiftSoFar + SHIFT.toLong() * (count % WIDTH_IN_BITS)) % WIDTH_IN_BITS).toInt()
        lengthSoFar += count
    }

    fun digest(): ByteArray {
        val out = ByteArray(SIZE_BYTES)
        for (cell in 0 until CELLS) {
            val v = data[cell]
            for (b in 0 until 8) {
                val pos = cell * 8 + b
                if (pos < SIZE_BYTES) out[pos] = (v ushr (8 * b)).toByte()
            }
        }
        // XOR do tamanho total (little-endian, 8 bytes) nos últimos 8 bytes
        for (b in 0 until 8) {
            val pos = SIZE_BYTES - 8 + b
            out[pos] = (out[pos].toInt() xor ((lengthSoFar ushr (8 * b)).toInt() and 0xFF)).toByte()
        }
        return out
    }

    companion object {
        private const val BITS_IN_LAST_CELL = 32
        private const val SHIFT = 11
        private const val WIDTH_IN_BITS = 160
        private const val SIZE_BYTES = WIDTH_IN_BITS / 8
        private const val CELLS = (WIDTH_IN_BITS - 1) / 64 + 1

        /** Lê o fluxo até o fim. Retorna o hash em Base64 (formato da Graph) e quantos bytes foram lidos. */
        fun ofStream(input: InputStream, onBytes: (Int) -> Unit = {}): Pair<String, Long> {
            val h = QuickXorHash()
            val buf = ByteArray(256 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0) {
                    h.update(buf, 0, n); total += n; onBytes(n)
                }
            }
            return Base64.getEncoder().encodeToString(h.digest()) to total
        }

        fun toHex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    }
}
