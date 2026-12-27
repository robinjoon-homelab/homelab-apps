package xyz.robinjoon.flowbook.access.flow

import java.net.Socket

/** HTTP 클라이언트가 막거나 고쳐 보내는 모양의 요청을 그대로 보내고 상태 줄을 읽는다. */
fun rawRequest(
    port: Int,
    target: String,
    headers: String = "Accept: */*",
    body: String = "",
): String =
    Socket("localhost", port).use { socket ->
        socket.soTimeout = 5_000
        val head = "$target HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n$headers\r\n\r\n"
        socket.getOutputStream().write((head + body).toByteArray())
        socket.getInputStream().bufferedReader().readLine()
    }
