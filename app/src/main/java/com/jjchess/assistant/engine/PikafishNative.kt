package com.jjchess.assistant.engine

fun interface EngineCallback {
    fun onEngineLine(line: String)
}

class PikafishNative(private val callback: EngineCallback) {
    companion object {
        init {
            System.loadLibrary("pikafish_native")
        }
    }

    fun initialize(networkPath: String?): Boolean =
        nativeInitialize(callback, networkPath)

    fun setPosition(fen: String): String? = nativeSetPosition(fen)
    fun setOptions(
        multiPv: Int = 3,
        threads: Int = Runtime.getRuntime().availableProcessors().coerceIn(1, 8),
        hashMb: Int = 64,
        showWdl: Boolean = false
    ) =
        nativeSetOptions(multiPv, threads, hashMb, showWdl)

    fun startSearch(moveTimeMs: Int = 3000, depth: Int = 18) =
        nativeStartSearch(moveTimeMs, depth)

    fun stop() = nativeStop()
    fun shutdown() = nativeShutdown()

    private external fun nativeInitialize(callback: EngineCallback, networkPath: String?): Boolean
    private external fun nativeSetPosition(fen: String): String?
    private external fun nativeSetOptions(multiPv: Int, threads: Int, hashMb: Int, showWdl: Boolean)
    private external fun nativeStartSearch(moveTimeMs: Int, depth: Int)
    private external fun nativeStop()
    private external fun nativeShutdown()
}
