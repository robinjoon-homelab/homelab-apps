package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.Progress
import xyz.robinjoon.flowbook.design.application.port.output.LookVerifier
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.kit.Kit

/** [before]에서 이 흐름으로 저장한 결과. */
internal fun Flow.progressFrom(before: Flow): Progress = Progress(stage, counted(left), warnings, restyledSince(before))

internal fun Kit.progress(looks: LookVerifier): Progress = Progress(null, counted(unpublishable(looks::unseen)))

private fun counted(findings: List<Finding>): Map<String, Int> = findings.groupingBy { it.rule.name }.eachCount()
