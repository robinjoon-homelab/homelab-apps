package xyz.robinjoon.agentdocs.client.ui.theme

import java.io.File

internal actual fun themeSettings(directory: String): ThemeSettings = ThemeFileSettings(File(directory))
