package com.serenity.vpn.vpn

import java.io.File

/**
 * Provides an internal app-private Unix Domain Socket path for opt-in `clash_api` diagnostics (`P2-03`).
 * Keeps all TCP ports closed to preserve Serenity's privacy-by-default guarantee.
 */
object ClashApiSocketHelper {
    const val SOCKET_FILE_NAME = "clash_api.sock"

    fun socketFile(filesDir: File): File = File(filesDir, SOCKET_FILE_NAME)

    fun socketPath(filesDir: File): String = socketFile(filesDir).absolutePath
}
