package com.nexwork.edith.ui.layout

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Screen-size orchestration for the launcher. The Moto G45 portrait canvas (360dp x 800dp)
 * keeps the original geometry exactly; narrower phones tighten gutters, taller/shorter windows
 * clamp vertical anchors, and tablets/foldables cap HUD content width so overlays stay composed
 * instead of stretching edge to edge.
 */
object LauncherResponsive {
  val ContentMaxWidth: Dp = 520.dp
  val SettingsContentMaxWidth: Dp = 520.dp
  val KeyboardMaxWidth: Dp = 560.dp

  fun horizontalGutter(screenWidth: Dp): Dp = when {
    screenWidth < 340.dp -> 12.dp
    screenWidth < 600.dp -> 18.dp
    else -> 32.dp
  }

  /** Inner content width available to HUD overlays after gutters and the tablet width cap. */
  fun contentWidth(screenWidth: Dp): Dp {
    val gutter = horizontalGutter(screenWidth)
    return (screenWidth.coerceAtMost(ContentMaxWidth + gutter * 2) - gutter * 2).coerceAtLeast(0.dp)
  }

  /** Outer container width including gutters, used with `widthIn(max = ...)` and centering. */
  fun contentContainerMaxWidth(screenWidth: Dp): Dp {
    val gutter = horizontalGutter(screenWidth)
    return ContentMaxWidth + gutter * 2
  }

  /** Top padding of the results deck: 236dp at the 800dp reference height, compressed on short windows. */
  fun deckTopPadding(screenHeight: Dp): Dp =
    (screenHeight * 0.295f).coerceIn(188.dp, 236.dp)

  /** Top padding of the search console: 70dp at the 800dp reference height. */
  fun searchBarTopPadding(screenHeight: Dp): Dp =
    (screenHeight * 0.0875f).coerceIn(56.dp, 84.dp)

  /** Settings root/tree content width after margins, capped so cards do not balloon on tablets. */
  fun settingsContentWidth(screenWidth: Dp, sideMargin: Dp): Dp =
    (screenWidth - sideMargin * 2).coerceAtMost(SettingsContentMaxWidth)
}
