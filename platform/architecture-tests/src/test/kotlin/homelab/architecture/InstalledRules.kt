package homelab.architecture

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.EvaluationResult

// all() configures the runnable rules, so a detached declaration cannot prove the installed check fails.
internal fun List<ArchRule>.evaluateInstalled(
    rule: ArchRule,
    classes: JavaClasses,
): EvaluationResult = single { it.description == rule.description }.evaluate(classes)
