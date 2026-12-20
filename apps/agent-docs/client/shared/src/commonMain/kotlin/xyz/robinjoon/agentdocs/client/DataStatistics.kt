package xyz.robinjoon.agentdocs.client

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

data class DataMeasure(val milliseconds: Long, val count: Long)
data class DataStatistics(val human: DataMeasure, val explicit: DataMeasure, val estimated: DataMeasure, val openCount: Long)

suspend fun ClientStore.editStatistics(id: String): DataStatistics = withRemote {
    val result = get("/api/documents/${dataSegment(id)}/edit-statistics")
    fun measure(key: String): DataMeasure {
        val row = result.getValue(key).jsonObject
        return DataMeasure(row.required("milliseconds").toLong(), row.required("count").toLong())
    }
    DataStatistics(measure("human"), measure("agentExplicit"), measure("agentEstimated"), result.required("openCount").toLong())
}

class DataTrace internal constructor(private val tab: String, times: List<Long>) {
    private val batch = Uuid.random().toString()
    private val intervals = mutableListOf<LongRange>()
    init {
        for (time in times.sorted()) {
            val last = intervals.lastOrNull()
            if (last != null && time - last.last < 120_000) {
                intervals[intervals.lastIndex] = last.first..time
            } else {
                intervals.add(time..time)
            }
        }
    }

    internal val end = Instant.fromEpochMilliseconds(intervals.last().last).toString()

    internal fun payload() = buildJsonObject {
        put("tabId", tab)
        put("batchId", batch)
        put("firstInputAt", Instant.fromEpochMilliseconds(intervals.first().first).toString())
        put("lastInputAt", end)
        putJsonArray("intervals") {
            intervals.forEach { interval ->
                addJsonObject {
                    put("firstInputAt", Instant.fromEpochMilliseconds(interval.first).toString())
                    put("lastInputAt", Instant.fromEpochMilliseconds(interval.last).toString())
                }
            }
        }
    }
}

class DataInputTime {
    private val tab = Uuid.random().toString()
    private val pending = mutableListOf<Long>()
    private var saved: String? = null
    private var retry: DataTrace? = null

    fun mark() {
        pending.add(Clock.System.now().toEpochMilliseconds())
        retry = null
    }

    suspend fun save(document: ClientDocument, write: suspend (ClientDocument) -> ClientDocument): ClientDocument {
        val count = pending.size
        if (count == 0) return write(document)
        val trace = retry ?: DataTrace(tab, pending).also { retry = it }
        val result = write(document.copy(inputTrace = trace))
        // 저장 도중 추가된 입력은 다음 요청에 남겨 둔다.
        pending.subList(0, count).clear()
        retry = null
        if (result.version != document.version) saved = trace.end
        return result.copy(inputTrace = null)
    }

    suspend fun close(store: ClientStore, id: String) {
        val end = saved ?: return
        try {
            store.withRemote {
                requestJson(
                    "/api/documents/${dataSegment(id)}/edit-statistics/close?tabId=$tab&lastInputAt=${end.encodeURLParameter()}",
                    HttpMethod.Post,
                )
            }
            if (saved == end) saved = null
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // 통계 종료 실패가 문서 저장·이탈을 막지 않도록 다음 종료 때 재시도한다.
        }
    }
}
