package com.mikepenz.markdown.model

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density

interface MarkdownImageState {
    val density: Density
    val containerSize: Size
    val intrinsicImageSize: Size
    
    fun updateContainerSize(size: Size)

    fun updateImageSize(size: Size)
}
