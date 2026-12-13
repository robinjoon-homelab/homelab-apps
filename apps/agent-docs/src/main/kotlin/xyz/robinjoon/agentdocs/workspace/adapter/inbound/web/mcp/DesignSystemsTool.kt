package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web.mcp

import xyz.robinjoon.agentdocs.workspace.adapter.inbound.web.DesignSystems
import xyz.robinjoon.agentdocs.workspace.adapter.inbound.web.McpToolResult
import xyz.robinjoon.agentdocs.workspace.application.model.WriteContext

class DesignSystemsTool(
    private val systems: DesignSystems,
) : McpTool {
    override val definition =
        ToolDefinition(
            name = "design_systems",
            title = "Browse design systems and component options",
            description =
                "Call with no arguments to list bundled systems and versions. Pass systemId and version together to read " +
                    "components, Korean labels and allowed props. For docs_edit, set library on a v4 box with systemId, " +
                    "version, component and optional props. Use option values in props. Only content=text allows library.text.",
            properties =
                mapOf(
                    "systemId" to Schemas.string("A systems[].id from the list"),
                    "version" to Schemas.string("Exact version paired with that id"),
                    "component" to Schemas.string("Optional components key, for example wa-button"),
                ),
            required = emptyList(),
            readOnly = true,
        )

    override fun call(
        arguments: Arguments,
        context: WriteContext,
    ): McpToolResult =
        McpToolResult.data(
            systems.read(arguments.optionalString("systemId"), arguments.optionalString("version"), arguments.optionalString("component")),
        )
}
