package xyz.robinjoon.agentdocs.client.ui.common

import androidx.compose.ui.graphics.ImageBitmap

/** Decodes a picture of at most 32 million pixels; anything else throws. */
internal expect fun decodeMedia(bytes: ByteArray): ImageBitmap
