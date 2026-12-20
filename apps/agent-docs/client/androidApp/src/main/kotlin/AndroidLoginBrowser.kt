package xyz.robinjoon.agentdocs.client

import kotlinx.coroutines.CompletableDeferred

internal const val APP_CALLBACK = "xyz.robinjoon.agentdocs.client://oauth/callback"

// Activity와 Compose의 메인 스레드에서만 호출한다.
internal class AndroidLoginBrowser(private val openBrowser: (String) -> Unit) : LoginBrowser {
    private var pending: LoginRedirect? = null
    private var result: CompletableDeferred<String>? = null
    private var leftForBrowser = false

    override suspend fun authenticate(prepare: suspend (String) -> String): String {
        check(result == null) { "로그인이 이미 진행 중입니다." }
        val response = CompletableDeferred<String>()
        result = response
        try {
            val url = prepare(APP_CALLBACK)
            pending = LoginRedirect(APP_CALLBACK, url)
            try {
                openBrowser(url)
            } catch (_: RuntimeException) {
                error("시스템 브라우저를 열 수 없습니다.")
            }
            return response.await()
        } finally {
            leftForBrowser = false
            pending = null
            result = null
            response.cancel()
        }
    }

    fun onBrowserPause() {
        leftForBrowser = pending != null
    }

    fun onCallback(uri: String?) {
        // 오래된 링크로 앱이 다시 열려도 진행 중인 요청은 유지한다.
        leftForBrowser = false
        if (uri != null && pending?.accepts(uri) == true) result?.complete(uri)
    }

    fun onBrowserReturn() {
        if (leftForBrowser) result?.completeExceptionally(IllegalStateException("로그인을 취소했습니다."))
        leftForBrowser = false
    }
}
