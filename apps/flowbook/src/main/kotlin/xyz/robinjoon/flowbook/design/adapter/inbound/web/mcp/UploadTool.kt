package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.UploadController
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.port.input.AssetUseCase
import java.time.temporal.ChronoUnit

/** 이미지를 올릴 명령을 준다. 파일 내용을 글로 받으면 에이전트가 긴 글을 틀리게 옮기므로 받지 않는다. */
internal class UploadTool(
    private val assets: AssetUseCase,
    private val address: String,
) : McpTool {
    override val definition =
        ToolDefinition(
            name = "upload",
            description =
                "Get a curl command that uploads one PNG, JPEG, WebP or GIF up to 5 MB, once, within 10 minutes. Put your file in place " +
                    "of FILE and run it; it prints the asset id for image inputs and <image src>.",
            properties = mapOf("space" to string("id or slug"), "description" to string("what it shows")),
            required = listOf("space", "description"),
            readOnly = false,
        )

    override fun call(
        input: JsonInput,
        requester: Requester,
    ): Map<String, Any?> {
        val ticket = assets.grant(requester, input.text("space"), input.text("description"))
        val command =
            "curl -sS -H '${UploadController.SECRET_HEADER}: ${ticket.secret}' -H 'Content-Type: application/octet-stream' " +
                "--data-binary @FILE $address"
        return mapOf("run" to command, "expires" to ticket.expiresAt.truncatedTo(ChronoUnit.SECONDS).toString())
    }
}
