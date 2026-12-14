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
            title = "Browse document themes and component options",
            description =
                "Call with no arguments for selectable themes, documentTheme (id and version) and installed systems. " +
                    "Only themes entries can be selected for settings.theme. Read old releases by exact id and version. " +
                    "Pass systemId and version together for components, Korean labels, options, elements, primitives and sizing. " +
                    "Use box.library.component for controls such as wa-button. Never draw substitutes with primitives. " +
                    "Use option values in props. Only content=text allows library.text.",
            properties =
                mapOf(
                    "systemId" to Schemas.string("A themes[].systemId, or systems[].id to look up an older pin"),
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
