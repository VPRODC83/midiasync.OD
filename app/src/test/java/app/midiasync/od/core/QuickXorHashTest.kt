package app.midiasync.od.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Base64

class QuickXorHashTest {
    private fun content(n: Int) = ByteArray(n) { i -> (((i * 31 + 7) xor (i shr 8)) and 0xFF).toByte() }

    /** Valores de referência calculados com `rclone hashsum quickxor` (implementação independente). */
    private val expected = mapOf(
        0 to "0000000000000000000000000000000000000000",
        1 to "0700000000000000000000000100000000000000",
        5 to "07304111c8300800000000000500000000000000",
        20 to "052bb6a1883da05104031cffe4400fb8b0074de4",
        159 to "183f8a1826e727e9570ab4b4d315634a95a682f2",
        160 to "183f8a1826e727e9570ab4b4ec15634a95a682fb",
        161 to "7f3f8a1826e727e9570ab4b4ed15634a95a682fb",
        1000 to "245a00aeda5946e5e629a5995c7c01cef6f59049",
        65537 to "9087946487f0f45f217796fe3e7329ed0e73de28",
        1048577 to "9087946487f0f45f217796fe3e7338ed0e73de28",
    )

    @Test fun matchesRcloneInOneShot() {
        for ((n, hex) in expected) {
            val h = QuickXorHash().apply { update(content(n)) }
            assertEquals("tamanho $n", hex, QuickXorHash.toHex(h.digest()))
        }
    }

    @Test fun matchesRcloneWithOddChunks() {
        for ((n, hex) in expected) {
            val data = content(n)
            val h = QuickXorHash()
            var pos = 0; var step = 1
            while (pos < n) { val c = minOf(step, n - pos); h.update(data, pos, c); pos += c; step = step * 3 % 977 + 1 }
            assertEquals("tamanho $n em pedaços", hex, QuickXorHash.toHex(h.digest()))
        }
    }

    @Test fun streamGivesBase64LikeGraph() {
        val (b64, len) = QuickXorHash.ofStream(ByteArrayInputStream(content(1000)))
        assertEquals(1000L, len)
        assertEquals(expected[1000], QuickXorHash.toHex(Base64.getDecoder().decode(b64)))
    }
}
