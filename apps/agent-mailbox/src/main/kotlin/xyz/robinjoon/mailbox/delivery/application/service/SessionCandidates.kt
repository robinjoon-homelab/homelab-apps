package xyz.robinjoon.mailbox.delivery.application.service

import xyz.robinjoon.mailbox.delivery.application.model.Session
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID

internal fun sessionCandidates(
    sessions: List<Session>,
    channel: String,
    destination: String,
): Map<String, String> {
    val scope = destination.substringBefore(':') + ":" + destination.substringAfterLast(':')
    return buildMap {
        for (session in sessions) {
            val reference = session.candidate(channel, scope, destination) ?: continue
            check(put(reference, session.title) == null)
        }
    }
}

private fun Session.candidate(
    channel: String,
    scope: String,
    destination: String,
): String? {
    val source = channels.singleOrNull()
    if (source == channel && bindings[channel] == destination) return ref
    if (source != "*" || bindings["*"] != scope) return null
    return bindings[destination] ?: scopedReference(ref, destination)
}

// Mac의 uuid.uuid5와 같은 이름 기반 식별자다. 표시용 별칭 대신 실제 Slack 목적지를 사용한다.
private fun scopedReference(
    reference: String,
    destination: String,
): String {
    val namespace = UUID.fromString(reference.removePrefix("orca-"))
    val bytes = ByteBuffer.allocate(16).putLong(namespace.mostSignificantBits).putLong(namespace.leastSignificantBits)
    val hash = MessageDigest.getInstance("SHA-1")
    hash.update(bytes.array())
    val result = hash.digest(destination.toByteArray())
    result[6] = ((result[6].toInt() and 0x0f) or 0x50).toByte()
    result[8] = ((result[8].toInt() and 0x3f) or 0x80).toByte()
    val uuid = ByteBuffer.wrap(result)
    return "orca-" + UUID(uuid.long, uuid.long)
}
