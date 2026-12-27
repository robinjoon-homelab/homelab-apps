package xyz.robinjoon.flowbook.support

import org.springframework.beans.factory.config.BeanPostProcessor
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.sql.Connection
import java.util.concurrent.atomic.AtomicInteger
import javax.sql.DataSource

/** 데이터베이스에 보낸 문장 수를 센다. 저장과 조회가 조용히 느려지는 것을 막으려고 문장 수를 테스트로 고정한다. */
class StatementCounter : BeanPostProcessor {
    private val sent = AtomicInteger()

    fun during(action: () -> Unit): Int {
        val before = sent.get()
        action()
        return sent.get() - before
    }

    override fun postProcessAfterInitialization(
        bean: Any,
        beanName: String,
    ): Any =
        if (bean is DataSource) {
            proxy<DataSource>(bean) { method, result ->
                if (method == "getConnection" &&
                    result is Connection
                ) {
                    counting(result)
                } else {
                    result
                }
            }
        } else {
            bean
        }

    private fun counting(connection: Connection): Connection =
        proxy(connection) { method, result -> result.also { if (method == "prepareStatement") sent.incrementAndGet() } }

    private inline fun <reified T : Any> proxy(
        target: T,
        crossinline after: (String, Any?) -> Any?,
    ): T {
        val proxy =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, arguments ->
                try {
                    after(method.name, method.invoke(target, *arguments.orEmpty()))
                } catch (exception: InvocationTargetException) {
                    throw exception.targetException
                }
            }
        return T::class.java.cast(proxy)
    }
}
