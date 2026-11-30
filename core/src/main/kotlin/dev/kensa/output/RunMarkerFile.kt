package dev.kensa.output

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.TimeUnit
import kotlin.io.path.writeText

// Readers poll run.json while it is being rewritten, so it is replaced in one
// step rather than truncated and refilled in place.
internal fun Path.replaceWith(text: String) {
    val tmp = resolveSibling("$fileName.tmp")
    tmp.writeText(text)
    try {
        Files.move(tmp, this, ATOMIC_MOVE, REPLACE_EXISTING)
    } catch (e: IOException) {
        // Windows refuses to replace a file a reader holds open, but allows
        // writing into it. A torn read there beats an exception on the
        // test thread.
        writeText(text)
        Files.deleteIfExists(tmp)
    }
}

// Not InetAddress.getLocalHost(): that resolves the name through DNS and
// can stall for seconds on a machine whose name does not resolve, and this
// runs on the first test's thread.
internal fun localHostname(): String =
    System.getenv("HOSTNAME")?.takeIf { it.isNotBlank() }
        ?: System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() }
        ?: runCatching {
            val process = ProcessBuilder("hostname").redirectErrorStream(true).start()
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                ""
            } else process.inputStream.bufferedReader().readText().trim()
        }.getOrDefault("")
