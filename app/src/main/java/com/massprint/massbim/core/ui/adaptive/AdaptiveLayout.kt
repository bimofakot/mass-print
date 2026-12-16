package com.massprint.massbim.core.ui.adaptive

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

@Immutable
data class AdaptiveLayoutSpec(
    val widthSizeClass: WindowWidthSizeClass = WindowWidthSizeClass.Compact,
    val useNavigationRail: Boolean = false,
    val useSplitPanePreview: Boolean = false,
) {
    companion object {
        fun from(widthSizeClass: WindowWidthSizeClass): AdaptiveLayoutSpec {
            val isTabletOrFoldable = widthSizeClass != WindowWidthSizeClass.Compact
            return AdaptiveLayoutSpec(
                widthSizeClass = widthSizeClass,
                useNavigationRail = isTabletOrFoldable,
                useSplitPanePreview = isTabletOrFoldable,
            )
        }
    }
}

val LocalAdaptiveLayout = staticCompositionLocalOf { AdaptiveLayoutSpec() }

@Composable
fun rememberAdaptiveLayout(widthSizeClass: WindowWidthSizeClass): AdaptiveLayoutSpec {
    return AdaptiveLayoutSpec.from(widthSizeClass)
}
