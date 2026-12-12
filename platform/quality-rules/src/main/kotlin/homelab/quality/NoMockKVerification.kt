package homelab.quality

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.resolution.successfulFunctionCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtExpression

class NoMockKVerification(
    config: Config,
) : Rule(config, "Assert observable results instead of verifying MockK calls."),
    RequiresAnalysisApi {
    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        checkVerification(expression)
    }

    override fun visitCallableReferenceExpression(expression: KtCallableReferenceExpression) {
        super.visitCallableReferenceExpression(expression)
        checkVerification(expression)
    }

    private fun checkVerification(expression: KtExpression) {
        val target =
            analyze(expression) {
                val function = expression.resolveToCall()?.successfulFunctionCallOrNull()?.symbol ?: return
                function.callableId?.asSingleFqName()?.asString()
            }
        if (target in verificationFunctions) {
            report(Finding(Entity.from(expression), "Replace $target with an assertion on the result, state, error or external contract."))
        }
    }

    private companion object {
        val verificationFunctions =
            setOf(
                "io.mockk.verify",
                "io.mockk.verifyAll",
                "io.mockk.verifyOrder",
                "io.mockk.verifySequence",
                "io.mockk.verifyCount",
                "io.mockk.coVerify",
                "io.mockk.coVerifyAll",
                "io.mockk.coVerifyOrder",
                "io.mockk.coVerifySequence",
                "io.mockk.coVerifyCount",
                "io.mockk.confirmVerified",
                "io.mockk.checkUnnecessaryStub",
            )
    }
}
