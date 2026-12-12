package xyz.robinjoon.agentdocs.application.model

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class UploadTokenTest {
    private val connection = UUID.fromString("22222222-2222-4222-8222-222222222222")

    @Test
    fun `a token names its connection and carries its secret`() {
        val token = UploadToken.of(connection, "s3cr.et_-x")

        assertThat(token).isEqualTo("adt_u_$connection.s3cr.et_-x")
        assertThat(UploadToken.ENDPOINT).isEqualTo("/api/uploads")
        assertThat(UploadToken.connectionOf(token)).isEqualTo(connection)
        assertThat(UploadToken.secretOf(token)).isEqualTo("s3cr.et_-x")
    }

    @Test
    fun `anything else is not an upload token`() {
        listOf(
            "adt_a_token",
            "adt_u_",
            "adt_u_not-a-uuid.secret",
            "adt_u_1-1-1-1-1.secret",
            "adt_u_$connection",
            "adt_u_$connection.",
            "adt_u_$connection-secret",
            "adt_u_$connection.secret\nmore",
            "adt_a_$connection.secret",
            "prefix_adt_u_$connection.secret",
        ).forEach {
            assertThat(UploadToken.connectionOf(it)).isNull()
            assertThat(UploadToken.secretOf(it)).isNull()
        }
    }
}
