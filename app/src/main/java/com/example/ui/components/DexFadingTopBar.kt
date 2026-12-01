package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Computes the top content padding needed inside a scrollable container placed beneath
 * [DexFadingTopBar] so initial content starts cleanly below the top-bar buttons while
 * scrolling smoothly underneath the fading gradient.
 */
@Composable
fun rememberDexFadingTopBarContentOffset(
    hasTopBarControls: Boolean = true
): Dp {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    return if (hasTopBarControls) {
        // statusTop + 12.dp top pad + 44.dp button + 14.dp bottom spacing
        statusTop + 70.dp
    } else {
        statusTop + 22.dp
    }
}

/**
 * Reusable HTML-faithful fading gradient top bar.
 *
 * Matches `.top { position: sticky; top: 0; z-index: 5; display: flex; justify-content: space-between;
 * padding: calc(env(safe-area-inset-top, 0px) + 12px) 20px 14px;
 * background: linear-gradient(var(--bg) 55%, transparent); }`.
 *
 * Place inside a root `Box` above scrollable content (aligned `Alignment.TopCenter`) so scrolled
 * content glides underneath the smooth opaque-to-transparent gradient without a hard solid bar edge.
 */
@Composable
fun DexFadingTopBar(
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 20.dp,
    navigationIcon: (@Composable () -> Unit)? = null,
    centerContent: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(5f)
            .background(
                Brush.verticalGradient(
                    0.0f to backgroundColor,
                    0.55f to backgroundColor,
                    0.82f to backgroundColor.copy(alpha = 0.65f),
                    1.0f to Color.Transparent
                )
            )
            .padding(
                top = statusTop + 12.dp,
                start = horizontalPadding,
                end = horizontalPadding,
                bottom = 18.dp
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.CenterStart) {
                navigationIcon?.invoke()
            }

            if (centerContent != null) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    centerContent()
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            Box(contentAlignment = Alignment.CenterEnd) {
                trailingAction?.invoke()
            }
        }
    }
}

/**
 * Lightweight status-bar top fading scrim for top-level screens (such as `MoreScreen`)
 * that have no action buttons in the top bar but still benefit from content smoothly
 * fading into the system status bar on scroll.
 */
@Composable
fun DexTopFadeScrim(
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(statusTop + 26.dp)
            .zIndex(5f)
            .background(
                Brush.verticalGradient(
                    0.0f to backgroundColor,
                    0.55f to backgroundColor,
                    0.82f to backgroundColor.copy(alpha = 0.65f),
                    1.0f to Color.Transparent
                )
            )
    )
}
