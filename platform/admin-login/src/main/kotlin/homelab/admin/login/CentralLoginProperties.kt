package homelab.admin.login

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * SMS가 누가 로그인했는지 알려 주고, 관리 화면을 열지는 앱이 [adminGithubId]로 정한다.
 *
 * [adminGithubId]를 설정하면 비밀번호 로그인을 대신하고, 빼면 비밀번호 로그인으로 돌아간다. SMS나 GitHub가 멈췄을 때 들어가는 길이다.
 */
@ConfigurationProperties("app.central-login")
public class CentralLoginProperties(
    internal val appId: String = "",
    internal val redirectUri: String = "",
    internal val issuer: String = "",
    // 앱 서버가 SMS를 부르는 주소다. 클러스터 안에서 바로 부르므로 브라우저가 쓰는 issuer와 다르다.
    internal val serverUrl: String = "",
    internal val adminGithubId: String = "",
) {
    public val enabled: Boolean
        get() = adminGithubId.isNotBlank()

    init {
        // 스위치만 켜고 주소를 빠뜨린 앱이 닫힌 채로 뜨지 않게 시작할 때 알린다.
        require(!enabled || listOf(appId, redirectUri, issuer, serverUrl).none { it.isBlank() }) {
            "app.central-login needs app-id, redirect-uri, issuer and server-url"
        }
        require(!enabled || adminGithubId.all { it in '0'..'9' }) { "app.central-login.admin-github-id must be the numeric GitHub ID" }
    }
}
