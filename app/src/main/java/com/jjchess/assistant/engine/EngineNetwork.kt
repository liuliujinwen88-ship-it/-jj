package com.jjchess.assistant.engine

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object EngineNetwork {
    const val NETWORK_NAME = "pikafish.nnue"
    private const val NETWORK_SIZE = 50_308_806L
    private const val NETWORK_SHA256 = "071aefc0730e124876a97609a4a75624d62fa5d3155858c9646a1a8272e9e458"
    private const val NETWORK_URL =
        "https://github.com/official-pikafish/Networks/releases/download/master-net/pikafish.nnue"

    fun networkFile(context: Context): File =
        File(context.filesDir, NETWORK_NAME)

    fun ensureNetwork(context: Context): File {
        val file = networkFile(context)
        if (file.length() == NETWORK_SIZE && sha256(file) == NETWORK_SHA256) return file
        file.delete()
        val temporary = File(context.filesDir, "$NETWORK_NAME.part")
        temporary.delete()
        val connection = URL(NETWORK_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000
        connection.readTimeout = 60_000
        connection.instanceFollowRedirects = true
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("NNUE server returned HTTP ${connection.responseCode}")
            }
            connection.inputStream.use { input ->
                FileOutputStream(temporary).use { output -> input.copyTo(output) }
            }
        } catch (error: Exception) {
            temporary.delete()
            throw error
        } finally {
            connection.disconnect()
        }
        if (temporary.length() != NETWORK_SIZE || sha256(temporary) != NETWORK_SHA256) {
            temporary.delete()
            throw IllegalStateException("Downloaded Pikafish NNUE file failed size or SHA-256 verification")
        }
        if (!temporary.renameTo(file)) {
            temporary.delete()
            throw IllegalStateException("Could not save Pikafish NNUE file in app storage")
        }
        return file
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
