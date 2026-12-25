package com.mikepenz.markdown.compose.elements

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.mikepenz.markdown.model.DefaultMarkdownColors
import com.mikepenz.markdown.model.DefaultMarkdownTypography

internal val testColors = DefaultMarkdownColors(
    text = Color.Black,
    codeBackground = Color.LightGray,
    inlineCodeBackground = Color.LightGray,
    dividerColor = Color.Gray,
    tableBackground = Color.White,
    highlightText = Color.Black,
    highlightBackground = Color.Yellow,
)

private val style = TextStyle.Default
internal val testTypography = DefaultMarkdownTypography(
    style, style, style, style, style, style, style, style, style, style, style, style, style, style,
    TextLinkStyles(), style,
)
