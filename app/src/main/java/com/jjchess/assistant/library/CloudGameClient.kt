package com.jjchess.assistant.library

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class CloudGameClient {
    fun search(endpoint: String, token: String, fen: String): List<GameRecord> {
        val body = request(buildCloudQueryUrl(endpoint, fen), token, QUERY_RESPONSE_LIMIT)
        return parseResponse(body, fen, MAX_QUERY_RESULTS, requireFen = false)
    }

    fun downloadCatalog(endpoint: String, token: String): List<GameRecord> {
        val body = request(buildCloudCatalogUrl(endpoint), token, CATALOG_RESPONSE_LIMIT)
        return parseResponse(
            body,
            requestedFen = "",
            maxRecords = MAX_CATALOG_RECORDS,
            requireFen = true
        )
    }

    private fun request(requestUrl: String, token: String, responseLimit: Int): String {
        val connection = URL(requestUrl).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.requestMethod = "GET"
        connection.setRequestProperty("Accept", "application/json")
        connection.instanceFollowRedirects = false
        if (token.isNotBlank()) connection.setRequestProperty("Authorization", "Bearer $token")

        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IllegalStateException("棋谱 API 返回 HTTP $status")
            }
            val body = BufferedInputStream(connection.inputStream).use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > responseLimit) {
                        throw IllegalStateException("棋谱 API 响应超过 ${responseLimit / 1_048_576} MB")
                    }
                    output.write(buffer, 0, count)
                }
                String(output.toByteArray(), StandardCharsets.UTF_8)
            }
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun parseResponse(
        body: String,
        requestedFen: String,
        maxRecords: Int,
        requireFen: Boolean
    ): List<GameRecord> {
        val games = JSONObject(body).optJSONArray("games")
            ?: throw IllegalStateException("响应格式错误：缺少 games 数组")
        if (games.length() > maxRecords) {
            throw IllegalStateException("棋谱记录超过上限 $maxRecords")
        }
        return (0 until games.length()).map { index ->
            val item = games.optJSONObject(index)
                ?: throw IllegalStateException("第 ${index + 1} 条棋谱格式错误")
            val title = item.optString("title").trim()
            require(title.isNotEmpty() && title.length <= MAX_TITLE_LENGTH) {
                "第 ${index + 1} 条棋谱标题缺失或过长"
            }
            val fen = item.optString("fen").ifBlank { requestedFen }
            require(!requireFen || fen.isNotBlank()) {
                "第 ${index + 1} 条棋谱缺少 FEN"
            }
            require(fen.length <= MAX_FEN_LENGTH) { "第 ${index + 1} 条棋谱 FEN 过长" }
            val moves = item.optString("moves")
            require(moves.length <= MAX_MOVES_LENGTH) { "第 ${index + 1} 条棋谱着法过长" }
            GameRecord(
                title = title,
                fen = fen,
                moves = moves,
                result = item.optString("result"),
                source = item.optString("source").ifBlank { "云库" }
            )
        }
    }

    companion object {
        private const val QUERY_RESPONSE_LIMIT = 1_048_576
        private const val CATALOG_RESPONSE_LIMIT = 10_485_760
        private const val MAX_QUERY_RESULTS = 50
        private const val MAX_CATALOG_RECORDS = 5_000
        private const val MAX_TITLE_LENGTH = 300
        private const val MAX_FEN_LENGTH = 512
        private const val MAX_MOVES_LENGTH = 10_000
    }
}

internal fun buildCloudQueryUrl(endpoint: String, fen: String): String {
    val url = validateHttpsEndpoint(endpoint)
    val separator = if (url.query.isNullOrEmpty()) "?" else "&"
    return endpoint.trim() + separator + "fen=" +
        URLEncoder.encode(fen, StandardCharsets.UTF_8.name())
}

internal fun buildCloudCatalogUrl(endpoint: String): String {
    val url = validateHttpsEndpoint(endpoint)
    require(url.query.isNullOrEmpty()) { "棋库下载地址不能包含查询参数" }
    return endpoint.trim()
}

private fun validateHttpsEndpoint(endpoint: String): URL {
    val url = URL(endpoint.trim())
    require(url.protocol.equals("https", ignoreCase = true)) {
        "云库地址必须使用 HTTPS"
    }
    require(url.userInfo == null && url.host.isNotBlank()) {
        "云库地址无效"
    }
    require(url.ref == null) { "云库地址不能包含 URL fragment" }
    return url
}
