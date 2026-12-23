package app.baybook.data.model

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Collections
import kotlin.concurrent.thread
import kotlin.random.Random

/** Against real sockets: what is being tested is how it takes to servers that misbehave. */
class ModelDownloaderTest {
    @get:Rule val folder = TemporaryFolder()

    private val content = Random(1).nextBytes(300_000)
    private val sha256 = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }
    private val servers = mutableListOf<Server>()
    private val target by lazy { File(folder.root, "model.gguf") }

    @After fun stop() = servers.forEach { it.socket.close() }

    /** Serves [body], but at most [limit] bytes of an answer, [chunk] bytes every [delayMs]. */
    private inner class Server(
        val body: ByteArray = content,
        val limit: Int = Int.MAX_VALUE,
        val ranges: Boolean = true,
        val chunk: Int = 64 * 1024,
        val delayMs: Long = 0,
    ) {
        val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val url = "http://127.0.0.1:${socket.localPort}/model.gguf"

        /** Where each request asked to start. */
        val starts: MutableList<Int> = Collections.synchronizedList(mutableListOf())

        init {
            servers += this
            thread(isDaemon = true) {
                while (!socket.isClosed) runCatching { socket.accept().use(::answer) }
            }
        }

        private fun answer(client: java.net.Socket) {
            val lines = client.getInputStream().bufferedReader().let { r -> generateSequence { r.readLine().ifEmpty { null } }.toList() }
            val asked = lines.first { it.startsWith("Range:") }.substringAfter("bytes=").substringBefore('-').toInt()
            starts += asked
            val from = if (ranges) asked else 0
            val status = if (ranges) "206 Partial Content\r\nContent-Range: bytes $from-${body.size - 1}/${body.size}" else "200 OK"
            val out = client.getOutputStream()
            out.write("HTTP/1.1 $status\r\nContent-Length: ${body.size - from}\r\nConnection: close\r\n\r\n".toByteArray())
            body.drop(from).take(limit).chunked(chunk).forEach {
                out.write(it.toByteArray())
                out.flush()
                Thread.sleep(delayMs)
            }
        }
    }

    private fun fetch(vararg from: Server, downloader: ModelDownloader = ModelDownloader(timeoutMs = 2_000)) = runBlocking {
        downloader.fetch(from.map { it.url }, target, content.size.toLong(), sha256)
    }

    private fun assertArrived() {
        assertArrayEquals(content, target.readBytes())
        assertFalse(partOf(target).exists())
    }

    @Test
    fun `goes on from the bytes already here`() {
        partOf(target).writeBytes(content.copyOf(100_000))
        val server = Server()
        fetch(server)
        assertEquals(listOf(100_000), server.starts)
        assertArrived()
    }

    @Test
    fun `the next source takes over where a broken one stopped`() {
        val broken = Server(limit = 120_000)
        val good = Server()
        fetch(broken, good)
        assertEquals(listOf(120_000), good.starts)
        assertArrived()
    }

    @Test
    fun `a source that crawls is left for the next one`() {
        val slow = Server(chunk = 1_000, delayMs = 20)
        val good = Server()
        fetch(slow, good, downloader = ModelDownloader(minBytesPerSecond = 1_000_000, patienceMs = 200))
        assertEquals(1, good.starts.size)
        assertArrived()
    }

    @Test
    fun `a source without ranges starts the file over`() {
        partOf(target).writeBytes(content.copyOf(100_000))
        fetch(Server(ranges = false))
        assertArrived()
    }

    @Test
    fun `a source holding a different model is passed over`() {
        // Another size is refused before a byte is kept; the same size, by the checksum.
        val resized = Server(body = ByteArray(200_000))
        val altered = Server(body = ByteArray(content.size))
        val good = Server()
        fetch(resized, altered, good)
        assertEquals(listOf(0), good.starts)
        assertArrived()
    }

    @Test
    fun `when every source fails what arrived is kept`() {
        assertThrows(IOException::class.java) { fetch(Server(limit = 50_000), Server(limit = 50_000)) }
        assertEquals(100_000L, partOf(target).length())
        assertFalse(target.exists())
    }

    @Test
    fun `sources are ranked by speed, silent ones last`() = runBlocking {
        val dead = Server().also { it.socket.close() }
        val slow = Server(chunk = 50_000, delayMs = 100)
        val fast = Server()
        assertEquals(listOf(fast, slow, dead), ModelDownloader().fastestFirst(listOf(dead, slow, fast)) { it.url })
    }
}
