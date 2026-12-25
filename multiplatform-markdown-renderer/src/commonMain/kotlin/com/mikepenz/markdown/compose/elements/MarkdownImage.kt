package com.mikepenz.markdown.compose.elements

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import com.mikepenz.markdown.compose.LocalImageTransformer
import com.mikepenz.markdown.compose.LocalReferenceLinkHandler
import com.mikepenz.markdown.parser.MarkdownNode

@Composable
fun MarkdownImage(content: String, node: MarkdownNode.Image) {
    val link = node.target.resolve(LocalReferenceLinkHandler.current) ?: return
    val alt = node.alt

    LocalImageTransformer.current.transform(link)?.let { imageData ->
        ImageAltTooltip(alt) {
            Image(
                painter = imageData.painter,
                contentDescription = alt ?: imageData.contentDescription,
                modifier = imageData.modifier,
                alignment = imageData.alignment,
                contentScale = imageData.contentScale,
                alpha = imageData.alpha,
                colorFilter = imageData.colorFilter
            )
        }
    }
}
