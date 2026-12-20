package xyz.robinjoon.agentdocs.client

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.ByteByReference
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import java.io.File
import okio.ByteString.Companion.encodeUtf8

internal actual fun platformSessionVault(directory: String): SessionVault = MacSessionVault(directory)

private class MacSessionVault(directory: String) : SessionVault {
    // 버전과 실행 파일 경로가 바뀌어도 같은 앱 데이터 디렉터리의 세션을 사용한다.
    private val account = File(directory).absolutePath.encodeUtf8().sha256().hex().encodeToByteArray()
    private val service = "xyz.robinjoon.agentdocs.client.session".encodeToByteArray()

    override fun readSilently(): String? = withKeychain { readItem(it) }

    override fun read(): String? = withKeychain(interactive = true) { readItem(it) }

    private fun readItem(keychain: Pointer): String? {
        val length = IntByReference()
        val data = PointerByReference()
        val status = security.SecKeychainFindGenericPassword(
            keychain, service.size, service, account.size, account, length, data, null,
        )
        if (status == ITEM_NOT_FOUND) return null
        checkKeychainStatus(status)
        return try {
            val bytes = data.value.getByteArray(0, length.value)
            try {
                bytes.decodeToString(throwOnInvalidSequence = true)
            } finally {
                bytes.fill(0)
            }
        } finally {
            security.SecKeychainItemFreeContent(null, data.value)
        }
    }

    override fun write(value: String) = withKeychain { keychain ->
        val bytes = value.encodeToByteArray()
        try {
            withItem(keychain) { item ->
                val status = if (item == null) {
                    security.SecKeychainAddGenericPassword(
                        keychain, service.size, service, account.size, account, bytes.size, bytes, null,
                    )
                } else {
                    security.SecKeychainItemModifyAttributesAndData(item, null, bytes.size, bytes)
                }
                checkKeychainStatus(status)
            }
        } finally {
            bytes.fill(0)
        }
    }

    override fun clear() = withKeychain { keychain ->
        withItem(keychain) { item ->
            if (item != null) checkKeychainStatus(security.SecKeychainItemDelete(item))
        }
    }

    private fun withItem(keychain: Pointer, action: (Pointer?) -> Unit) {
        val item = PointerByReference()
        val status = security.SecKeychainFindGenericPassword(
            keychain, service.size, service, account.size, account, null, null, item,
        )
        if (status == ITEM_NOT_FOUND) return action(null)
        checkKeychainStatus(status)
        try {
            action(item.value)
        } finally {
            foundation.CFRelease(item.value)
        }
    }

    private fun <T> withKeychain(interactive: Boolean = false, action: (Pointer) -> T): T {
        val path = File(System.getProperty("user.home"), "Library/Keychains/login.keychain-db")
        check(path.isFile) { "로그인 키체인을 찾을 수 없습니다." }
        return keychainCall(security, interactive) {
            val keychain = PointerByReference()
            checkKeychainStatus(security.SecKeychainOpen(path.absolutePath, keychain))
            try {
                if (!interactive) {
                    val flags = IntByReference()
                    checkKeychainStatus(security.SecKeychainGetStatus(keychain.value, flags))
                    if (flags.value and UNLOCKED == 0) throw SessionUnlockRequired()
                }
                action(keychain.value)
            } finally {
                foundation.CFRelease(keychain.value)
            }
        }
    }

    private companion object {
        const val UNLOCKED = 1
        const val ITEM_NOT_FOUND = -25300
        val security: Security by lazy { framework("Security", Security::class.java) }
        val foundation: CoreFoundation by lazy { framework("CoreFoundation", CoreFoundation::class.java) }

        private fun <T : Library> framework(name: String, type: Class<T>): T = try {
            Native.load("/System/Library/Frameworks/$name.framework/$name", type)
        } catch (_: LinkageError) {
            error("키체인 라이브러리를 불러올 수 없습니다.")
        }
    }
}

private interface CoreFoundation : Library {
    fun CFRelease(reference: Pointer)
}

internal interface KeychainInteraction {
    fun SecKeychainGetUserInteractionAllowed(state: ByteByReference): Int
    fun SecKeychainSetUserInteractionAllowed(state: Byte): Int
}

private val interactionLock = Any()

// 파일 기반 로그인 키체인의 UI 허용 상태는 프로세스에 적용된다.
// 재승인과 자동 호출을 직렬화하고 중단점 없이 이전 상태를 복원한다.
internal fun <T> keychainCall(api: KeychainInteraction, interactive: Boolean, action: () -> T): T =
    synchronized(interactionLock) {
        if (interactive) return@synchronized action()
        val previous = ByteByReference()
        checkKeychainStatus(api.SecKeychainGetUserInteractionAllowed(previous))
        if (previous.value.toInt() == 0) return@synchronized action()
        checkKeychainStatus(api.SecKeychainSetUserInteractionAllowed(0))
        try {
            action()
        } finally {
            checkKeychainStatus(api.SecKeychainSetUserInteractionAllowed(previous.value))
        }
    }

private const val INTERACTION_NOT_ALLOWED = -25308
private const val INTERACTION_REQUIRED = -25315
private const val AUTH_FAILED = -25293
private const val USER_CANCELLED = -128

internal fun checkKeychainStatus(status: Int) {
    when (status) {
        0 -> Unit
        INTERACTION_NOT_ALLOWED, INTERACTION_REQUIRED, AUTH_FAILED, USER_CANCELLED -> throw SessionUnlockRequired()
        else -> error("로그인 키체인에 접근할 수 없습니다. 오류 번호 $status")
    }
}

private interface Security : Library, KeychainInteraction {
    fun SecKeychainGetStatus(keychain: Pointer, flags: IntByReference): Int
    fun SecKeychainOpen(path: String, keychain: PointerByReference): Int

    // Security.framework의 C 함수 시그니처와 인수 순서를 그대로 유지한다.
    fun SecKeychainFindGenericPassword(
        keychain: Pointer, serviceSize: Int, service: ByteArray, accountSize: Int, account: ByteArray,
        length: IntByReference?, data: PointerByReference?, item: PointerByReference?,
    ): Int

    fun SecKeychainAddGenericPassword(
        keychain: Pointer, serviceSize: Int, service: ByteArray, accountSize: Int, account: ByteArray,
        length: Int, data: ByteArray, item: PointerByReference?,
    ): Int

    fun SecKeychainItemModifyAttributesAndData(item: Pointer, attributes: Pointer?, length: Int, data: ByteArray): Int
    fun SecKeychainItemDelete(item: Pointer): Int
    fun SecKeychainItemFreeContent(attributes: Pointer?, data: Pointer): Int
}
