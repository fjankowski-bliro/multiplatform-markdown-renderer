package com.mikepenz.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.model.DefaultMarkdownColors
import com.mikepenz.markdown.model.DefaultMarkdownTypography

internal val colors = DefaultMarkdownColors(
    text = Color.Black,
    codeBackground = Color.LightGray,
    inlineCodeBackground = Color.LightGray,
    dividerColor = Color.Gray,
    tableBackground = Color.White,
    highlightText = Color.Black,
    highlightBackground = Color.Yellow,
)

private val style = TextStyle.Default
internal val typography = DefaultMarkdownTypography(
    style, style, style, style, style, style, style, style, style, style, style, style, style, style,
    TextLinkStyles(), style,
)

internal fun SemanticsNode.texts(): List<String> =
    config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + children.flatMap { it.texts() }
