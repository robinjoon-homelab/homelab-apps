package xyz.robinjoon.agentdocs.client

internal interface SessionVault {
    fun readSilently(): String? = read()
    fun read(): String?
    fun write(value: String)
    fun clear()
}

internal expect fun platformSessionVault(directory: String): SessionVault

enum class SessionRestore { NONE, RESTORED, EXPIRED }

class SessionUnlockRequired : IllegalStateException("저장된 로그인 정보를 사용하려면 키체인 접근을 허용하세요.")
