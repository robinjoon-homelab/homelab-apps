package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.utils.io.readBuffer
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.readByteArray

// 문서 서버의 쿠키와 CSRF 헤더를 상속하지 않는 공개 이미지 전용 클라이언트다.
private val avatars by lazy {
    ActivityAvatars(HttpClient {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 5_000 }
    })
}

suspend fun ClientStore.activityAvatar(login: String): ByteArray? {
    val account = this.login ?: return null
    val origin = server
    return avatars.load(login)?.takeIf { this.login == account && server == origin }
}

internal class ActivityAvatars(private val client: HttpClient) {
    private class Entry(val bytes: ByteArray?) {
        private val saved = TimeSource.Monotonic.markNow()
        fun fresh() = saved.elapsedNow().inWholeSeconds < if (bytes == null) 30 else 600
    }

    private val cache = linkedMapOf<String, Entry>()
    private val lock = Mutex()
    private val lanes = List(6) { Mutex() }

    suspend fun load(login: String): ByteArray? {
        if (!login.matches(loginPattern)) return null
        val key = login.lowercase()
        return lanes[key.hashCode().mod(lanes.size)].withLock {
            val previous = lock.withLock { cache[key] }
            if (previous != null && previous.fresh()) return@withLock previous.bytes?.copyOf()
            val bytes = try {
                fetch("https://github.com/$key.png?size=40")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            lock.withLock {
                cache.remove(key)
                if (cache.size >= 64) cache.remove(cache.keys.first())
                cache[key] = Entry(bytes)
            }
            bytes?.copyOf()
        }
    }

    private suspend fun fetch(address: String): ByteArray? {
        var destination: String? = null
        val bytes = client.prepareGet(address).execute { response ->
            when (response.status.value) {
                200 -> {
                    if (response.contentType()?.contentType != "image") return@execute null
                    if ((response.contentLength() ?: 0) > MAX_BYTES) return@execute null
                    response.bodyAsChannel().readBuffer(MAX_BYTES + 1).readByteArray()
                        .takeIf { it.isNotEmpty() && it.size <= MAX_BYTES }
                }
                301, 302, 303, 307, 308 -> {
                    destination = response.headers[HttpHeaders.Location]
                    null
                }
                else -> null
            }
        }
        val next = destination ?: return bytes
        if (!address.startsWith("https://github.com/") || !next.startsWith("https://avatars.githubusercontent.com/")) return null
        val url = Url(next)
        if (url.host != "avatars.githubusercontent.com" || url.port != 443 || url.user != null || url.password != null) return null
        return fetch(next)
    }

    private companion object {
        val loginPattern = Regex("[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,37}[a-zA-Z0-9])?")
        const val MAX_BYTES = 128L * 1024
    }
}
