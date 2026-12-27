package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import xyz.robinjoon.flowbook.design.application.model.Revision
import xyz.robinjoon.flowbook.design.application.port.output.ReleaseStore
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.kit.Release
import java.time.ZoneOffset

/** 발행한 버전은 바뀌지 않으므로 최근에 읽은 [capacity]개를 기억한다. */
class ExposedReleaseStore(
    private val capacity: Int,
) : ReleaseStore {
    private val recent =
        object : LinkedHashMap<Pair<SpaceId, Int>, Release>(capacity, LOAD_FACTOR, true) {
            override fun removeEldestEntry(eldest: Map.Entry<Pair<SpaceId, Int>, Release>): Boolean = size > capacity
        }

    override fun find(
        space: SpaceId,
        version: Int,
    ): Release? {
        val key = space to version
        synchronized(recent) { recent[key] }?.let { return it }
        return stored(space, version)?.also { synchronized(recent) { recent[key] = it } }
    }

    private fun stored(
        space: SpaceId,
        version: Int,
    ): Release? =
        KitReleasesTable
            .select(KitReleasesTable.design, KitReleasesTable.format)
            .where { (KitReleasesTable.space eq space.value) and (KitReleasesTable.version eq version) }
            .singleOrNull()
            ?.let { Release(version, KitDesignJson.read(it[KitReleasesTable.design], it[KitReleasesTable.format]).detached()) }

    // 발행이 취소될 수 있으므로 여기서는 기억하지 않는다. 취소된 번호는 다른 내용으로 다시 쓰인다.
    override fun add(
        space: SpaceId,
        release: Release,
        revision: Revision,
    ) {
        KitReleasesTable.insert {
            it[this.space] = space.value
            it[version] = release.version
            it[design] = KitDesignJson.write(release.design)
            it[format] = STORED_FORMAT
            it[summary] = revision.summary
            it[author] = revision.author
            it[client] = revision.client
            it[createdAt] = revision.at.atOffset(ZoneOffset.UTC)
        }
    }

    private companion object {
        const val LOAD_FACTOR = 0.75f
    }
}
