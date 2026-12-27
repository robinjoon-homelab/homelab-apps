package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.application.model.Receipt

/** 저장한 결과. 본문은 되돌려 주지 않는다. */
internal object ReceiptJson {
    fun write(
        receipt: Receipt,
        dryRun: Boolean = false,
    ): Map<String, Any> {
        val progress = receipt.progress
        return compact(
            "id" to receipt.created?.toString(),
            "version" to receipt.version.takeUnless { dryRun },
            "released" to receipt.released.takeUnless { dryRun },
            "stage" to progress?.stage?.code,
            "left" to progress?.left,
            "warnings" to progress?.warnings?.map(FindingJson::write),
            "restyled" to progress?.restyled?.map { it.value },
            "dry_run" to dryRun,
        ).ifEmpty { mapOf("ok" to true) }
    }
}
