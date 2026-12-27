package xyz.robinjoon.flowbook.access.application.port.output

interface SecretSource {
    /** 추측할 수 없는 32바이트 난수를 base64url로 돌려준다. */
    fun next(): String
}
