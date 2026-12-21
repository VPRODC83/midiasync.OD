package app.midiasync.od.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import kotlin.random.Random

class VerifierTest {
    private fun bytes(seed: Int, n: Int = 5000) = Random(seed).nextBytes(n)
    private fun hash(b: ByteArray) = QuickXorHash.ofStream(ByteArrayInputStream(b)).first

    private fun local(id: Long, name: String, data: ByteArray, size: Long = data.size.toLong()) =
        LocalFile(id, "content://$id", name, "DCIM/Camera/", size, 1L, 100L, false)

    private class FakeSource(
        val locals: Map<Long, ByteArray>,
        val remotes: Map<String, ByteArray>,
        val failRemote: Boolean = false,
    ) : ByteSource {
        var downloads = 0
        override fun openLocal(file: LocalFile): InputStream = ByteArrayInputStream(locals.getValue(file.id))
        override fun openRemote(file: RemoteFile): InputStream {
            downloads++
            if (failRemote) throw IOException("sem rede")
            // entrega em pedaços pequenos, como uma conexão de rede
            val data = remotes.getValue(file.id)
            return object : InputStream() {
                var p = 0
                override fun read(): Int = if (p < data.size) data[p++].toInt() and 0xFF else -1
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (p >= data.size) return -1
                    val n = minOf(len, 777, data.size - p); System.arraycopy(data, p, b, off, n); p += n; return n
                }
            }
        }
    }

    @Test fun renamedFileWithOtherDateInSubfolderIsConfirmed() {
        val a = bytes(1)
        val remote = listOf(RemoteFile("r1", "Álbum/2025/06/OUTRO_NOME.jpg", "OUTRO_NOME.jpg", a.size.toLong(), hash(a)))
        for (mode in VerificationMode.values()) {
            val v = Verifier(remote, mode, FakeSource(mapOf(1L to a), mapOf("r1" to a))).verify(local(1, "IMG_1.jpg", a))
            assertEquals(mode.name, Status.CONFIRMED, v.status)
        }
    }

    @Test fun sameNameAndSizeButDifferentContentIsNotConfirmed() {
        val a = bytes(1); val b = bytes(2)
        val remote = listOf(RemoteFile("r1", "x/IMG_1.jpg", "IMG_1.jpg", b.size.toLong(), hash(b)))
        for (mode in VerificationMode.values()) {
            val v = Verifier(remote, mode, FakeSource(mapOf(1L to a), mapOf("r1" to b))).verify(local(1, "IMG_1.jpg", a))
            assertEquals(Status.NOT_FOUND, v.status)
        }
    }

    @Test fun byteModeCatchesHashCollision() {
        // Simula um arquivo remoto que "diz" ter o mesmo hash e tamanho, mas cujo conteúdo é outro.
        val a = bytes(1); val fake = bytes(3)
        val remote = listOf(RemoteFile("r1", "x/a.jpg", "a.jpg", a.size.toLong(), hash(a)))
        val hashOnly = Verifier(remote, VerificationMode.HASH, FakeSource(mapOf(1L to a), mapOf("r1" to fake))).verify(local(1, "a.jpg", a))
        assertEquals(Status.CONFIRMED, hashOnly.status)
        val bytesMode = Verifier(remote, VerificationMode.BYTES, FakeSource(mapOf(1L to a), mapOf("r1" to fake))).verify(local(1, "a.jpg", a))
        assertEquals(Status.CONTENT_DIFFERS, bytesMode.status)
    }

    @Test fun byteModeTriesOtherCandidates() {
        val a = bytes(1); val fake = bytes(3)
        val remote = listOf(
            RemoteFile("bad", "x/a.jpg", "a.jpg", a.size.toLong(), hash(a)),
            RemoteFile("good", "y/a.jpg", "a.jpg", a.size.toLong(), hash(a)),
        )
        val v = Verifier(remote, VerificationMode.BYTES, FakeSource(mapOf(1L to a), mapOf("bad" to fake, "good" to a))).verify(local(1, "a.jpg", a))
        assertEquals(Status.CONFIRMED, v.status)
        assertEquals("y/a.jpg", v.remotePath)
    }

    @Test fun networkErrorIsNeverConfirmed() {
        val a = bytes(1)
        val remote = listOf(RemoteFile("r1", "x/a.jpg", "a.jpg", a.size.toLong(), hash(a)))
        val v = Verifier(remote, VerificationMode.BYTES, FakeSource(mapOf(1L to a), mapOf("r1" to a), failRemote = true)).verify(local(1, "a.jpg", a))
        assertEquals(Status.ERROR, v.status)
    }

    @Test fun sizeMismatchWhileReadingIsError() {
        val a = bytes(1)
        val remote = listOf(RemoteFile("r1", "x/a.jpg", "a.jpg", a.size.toLong(), hash(a)))
        val v = Verifier(remote, VerificationMode.HASH, FakeSource(mapOf(1L to a), mapOf())).verify(local(1, "a.jpg", a, size = 999))
        assertEquals(Status.ERROR, v.status)
    }

    @Test fun remoteWithoutHashOnlyConfirmedByBytes() {
        val a = bytes(1)
        val remote = listOf(RemoteFile("r1", "x/a.jpg", "a.jpg", a.size.toLong(), null))
        val src = FakeSource(mapOf(1L to a), mapOf("r1" to a))
        assertEquals(Status.NOT_FOUND, Verifier(remote, VerificationMode.HASH, src).verify(local(1, "a.jpg", a)).status)
        assertEquals(Status.CONFIRMED, Verifier(remote, VerificationMode.BYTES, src).verify(local(1, "a.jpg", a)).status)
    }

    @Test fun validityRules() {
        val now = 10_000_000_000L
        val f = local(1, "a.jpg", bytes(1))
        val v = Verdict(1, f.uri, "p", f.size, f.modifiedSec, Status.CONFIRMED, "r", now - 1000)
        assertTrue(ResultStore.isStillValid(v, f, now))
        assertFalse("vencida", ResultStore.isStillValid(v.copy(checkedAtMillis = now - ResultStore.VALIDITY_MILLIS - 1), f, now))
        assertFalse("arquivo alterado", ResultStore.isStillValid(v, f.copy(modifiedSec = 101), now))
        assertFalse("tamanho alterado", ResultStore.isStillValid(v, f.copy(size = 1), now))
        assertFalse("arquivo sumiu", ResultStore.isStillValid(v, null, now))
        assertFalse("não confirmada", ResultStore.isStillValid(v.copy(status = Status.NOT_FOUND), f, now))
    }

    @Test fun reuseWithinSameRun() {
        val now = 10_000_000_000L
        val run = now - 60_000
        val f = local(1, "a.jpg", bytes(1))
        val notFound = Verdict(1, f.uri, "p", f.size, f.modifiedSec, Status.NOT_FOUND, null, now - 1000)
        assertTrue("resultado desta rodada", ResultStore.canReuse(notFound, f, now, run))
        assertFalse("resultado de rodada anterior", ResultStore.canReuse(notFound.copy(checkedAtMillis = run - 1), f, now, run))
        assertFalse("arquivo mudou", ResultStore.canReuse(notFound, f.copy(modifiedSec = 1), now, run))
        val oldConfirmed = notFound.copy(status = Status.CONFIRMED, checkedAtMillis = run - 1)
        assertTrue("confirmação válida de antes", ResultStore.canReuse(oldConfirmed, f, now, run))
    }

    @Test fun remoteCacheOnlyForSameRun() {
        val dir = createTempDir()
        val c = RemoteCache(java.io.File(dir, "r.tsv"))
        val now = System.currentTimeMillis()
        val list = listOf(RemoteFile("id1", "Álbum/2025/a.jpg", "a.jpg", 10, "abc="), RemoteFile("id2", "x/b.mp4", "b.mp4", 20, null))
        c.save(now, list)
        assertEquals(list, c.load(now, now))
        assertEquals(null, c.load(now - 1, now))
        c.clear(); assertEquals(null, c.load(now, now))
        dir.deleteRecursively()
    }

    @Test fun storeRoundTrip() {
        val dir = createTempDir()
        val s = ResultStore(java.io.File(dir, "a.tsv"))
        val v = Verdict(7, "content://7", "DCIM/Camera/a\tb.jpg", 10, 20, Status.ERROR, null, 30, "falha\nX")
        s.save(listOf(v, v.copy(localId = 8, status = Status.CONFIRMED, remotePath = "r")))
        val back = s.load()
        assertEquals(2, back.size)
        assertEquals(Status.ERROR, back[0].status)
        assertEquals("r", back[1].remotePath)
        s.remove(setOf(7))
        assertEquals(listOf(8L), s.load().map { it.localId })
        dir.deleteRecursively()
    }
}
