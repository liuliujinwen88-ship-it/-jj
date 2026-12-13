package com.jjchess.assistant.engine

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object EngineNetwork {
    const val NETWORK_NAME = "pikafish.nnue"
    private const val NETWORK_URL =
        "https://github.com/official-pikafish/Networks/releases/download/master-net/pikafish.nnue"

    fun networkFile(context: Context): File =
        File(context.filesDir, NETWORK_NAME)

    fun ensureNetwork(context: Context): File {
        val file = networkFile(context)
        if (file.length() > 1_000_000) return file
        val connection = URL(NETWORK_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000
        connection.readTimeout = 60_000
        connection.instanceFollowRedirects = true
        connection.inputStream.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
        if (file.length() <= 1_000_000) {
            file.delete()
            throw IllegalStateException("Pikafish NNUE network download failed")
        }
        return file
    }

    fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") {
            "%02x".format(it)
        }
}
