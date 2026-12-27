package xyz.robinjoon.flowbook.design.domain.space

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.flowbook.design.domain.InvalidValueException
import xyz.robinjoon.flowbook.design.domain.flow.space

class SpaceTest {
    @ParameterizedTest
    @ValueSource(
        strings = [
            "git@github.com:Org/Repo.git",
            "https://github.com/org/repo",
            "https://github.com/org/repo.git/",
            "https://someone:ghp_secret@GitHub.com/org/repo.git",
            "ssh://git@github.com:22/org/repo.git",
            " github.com:org/repo ",
        ],
    )
    fun `적는 방식이 달라도 같은 저장소면 같은 주소이고 계정과 토큰은 남지 않는다`(address: String) {
        assertThat(GitRemote.of(address).value).isEqualTo("github.com/org/repo")
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "repo", "/Users/me/repo", "https://github.com", "https://github.com/a b"])
    fun `원격 주소가 아니면 거절한다`(address: String) {
        assertThatThrownBy { GitRemote.of(address) }.isInstanceOf(InvalidValueException::class.java)
    }

    @Test
    fun `같은 주소를 다시 이어도 한 번만 남는다`() {
        val remote = GitRemote.of("git@github.com:org/repo.git")

        val linked = Space.create(space, " 메모 ", "notes").link(remote).link(GitRemote.of("https://github.com/org/repo"))

        assertThat(linked.remotes).containsExactly(remote).isUnmodifiable()
        assertThat(linked.rename("새 이름").name).isEqualTo("새 이름")
        assertThat(linked.name).isEqualTo("메모")
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "Notes", "메모", "a/b"])
    fun `주소에 쓰는 이름은 소문자 영숫자와 하이픈만 쓴다`(slug: String) {
        assertThatThrownBy { Space.create(space, "메모", slug) }.isInstanceOf(InvalidValueException::class.java)
    }
}
