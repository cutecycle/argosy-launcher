package com.nendo.argosy.ui.screens.library.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nendo.argosy.ui.common.coverPathsAt
import com.nendo.argosy.ui.common.prefetchWindow
import com.nendo.argosy.ui.common.rememberCoverPrefetcher
import com.nendo.argosy.ui.components.GameCard
import com.nendo.argosy.ui.components.withNavBarClearance
import com.nendo.argosy.ui.navigation.navTransitionOrigin
import com.nendo.argosy.ui.screens.home.GameDownloadIndicator
import com.nendo.argosy.ui.screens.home.HomeGameUi
import com.nendo.argosy.ui.screens.library.LibraryGameUi
import com.nendo.argosy.ui.screens.library.LibraryGridItem
import com.nendo.argosy.ui.screens.library.SectionDivider
import com.nendo.argosy.ui.util.clickableNoFocus
import com.nendo.argosy.ui.util.observeTouchDown

/** How many cells past the focus and behind it are warmed; a screenful either way is plenty. */
private const val PREFETCH_AHEAD = 6
private const val PREFETCH_BEHIND = 3

@Composable
internal fun LibraryGameGrid(
    gridItems: List<LibraryGridItem>,
    focusedIndex: Int,
    columns: Int,
    gridSpacing: Dp,
    sidebarWidth: Dp,
    cardHeight: Dp,
    topPadding: Dp,
    showFocus: Boolean,
    showPlatformBadge: Boolean,
    useBoxArt: Boolean,
    gridState: LazyGridState,
    coverPathOverrides: Map<Long, String>,
    downloadIndicatorFor: (Long) -> GameDownloadIndicator,
    onTouchDown: () -> Unit,
    onItemClick: (Int) -> Unit,
    onItemLongClick: (Int) -> Unit,
    onCoverLoadFailed: ((Long, String) -> Unit)? = null
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        // The grid sizes its own cells, so the width is worked out here to give the prefetch and
        // the cover one shared decode size.
        val cellWidthPx = with(density) {
            val gaps = gridSpacing * (columns - 1)
            ((maxWidth - gridSpacing - sidebarWidth - gaps) / columns)
                .coerceAtLeast(0.dp)
                .roundToPx()
        }
        val coverSize = IntSize(cellWidthPx, with(density) { cardHeight.roundToPx() })
        val prefetcher = rememberCoverPrefetcher()
        val covers = remember(gridItems, coverPathOverrides) {
            gridItems.map { item ->
                (item as? LibraryGridItem.Game)?.let { game ->
                    coverPathOverrides[game.game.id] ?: game.game.coverPath
                }
            }
        }
        val prefetchContext = LocalContext.current
        LaunchedEffect(focusedIndex, coverSize, covers.size) {
            prefetcher.prefetch(
                prefetchContext,
                coverPathsAt(
                    covers,
                    prefetchWindow(covers.size, focusedIndex, PREFETCH_AHEAD, PREFETCH_BEHIND)
                ),
                coverSize.width,
                coverSize.height
            )
        }

        LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = gridState,
        contentPadding = PaddingValues(
            start = gridSpacing,
            end = gridSpacing + sidebarWidth,
            top = topPadding,
            bottom = withNavBarClearance(cardHeight + gridSpacing)
        ),
        horizontalArrangement = Arrangement.spacedBy(gridSpacing),
        verticalArrangement = Arrangement.spacedBy(gridSpacing),
        modifier = Modifier
            .fillMaxSize()
            .observeTouchDown(onTouchDown)
    ) {
        items(
            count = gridItems.size,
            key = { i ->
                when (val item = gridItems[i]) {
                    is LibraryGridItem.Header -> "header-${item.label}"
                    is LibraryGridItem.Game -> item.game.id
                }
            },
            span = { i ->
                when (gridItems[i]) {
                    is LibraryGridItem.Header -> GridItemSpan(maxLineSpan)
                    is LibraryGridItem.Game -> GridItemSpan(1)
                }
            }
        ) { index ->
            when (val item = gridItems[index]) {
                is LibraryGridItem.Header -> SectionDivider(label = item.label)
                is LibraryGridItem.Game -> {
                    val isFocused = item.gameIndex == focusedIndex
                    LibraryGameCard(
                        game = item.game,
                        isFocused = isFocused,
                        showFocus = showFocus,
                        cardHeight = cardHeight,
                        showPlatformBadge = showPlatformBadge,
                        coverPathOverride = coverPathOverrides[item.game.id],
                        onCoverLoadFailed = onCoverLoadFailed,
                        downloadIndicatorFor = downloadIndicatorFor,
                        useBoxArt = useBoxArt,
                        coverSizePx = coverSize,
                        onClick = { onItemClick(item.gameIndex) },
                        onLongClick = { onItemLongClick(item.gameIndex) },
                        modifier = Modifier.zIndex(if (isFocused) 1f else 0f)
                    )
                }
            }
        }
    }
}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryGameCard(
    game: LibraryGameUi,
    isFocused: Boolean,
    showFocus: Boolean,
    cardHeight: Dp?,
    showPlatformBadge: Boolean = true,
    coverPathOverride: String? = null,
    onCoverLoadFailed: ((Long, String) -> Unit)? = null,
    downloadIndicatorFor: (Long) -> GameDownloadIndicator = { GameDownloadIndicator.NONE },
    useBoxArt: Boolean = false,
    coverSizePx: IntSize? = null,
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val effectiveFocused = isFocused && showFocus
    val saturation = if (showFocus && !isFocused) 0.4f else null
    val indicatorFor by rememberUpdatedState(downloadIndicatorFor)
    val downloadIndicator by remember(game.id) { derivedStateOf { indicatorFor(game.id) } }
    GameCard(
        game = HomeGameUi(
            id = game.id,
            title = game.title,
            platformId = game.platformId,
            platformSlug = game.platformSlug,
            platformDisplayName = game.platformDisplayName,
            platformShortName = game.platformDisplayName,
            coverPath = game.coverPath,
            boxSpinePath = game.boxSpinePath,
            box3dPath = game.box3dPath,
            gradientColors = game.gradientColors,
            backgroundPath = null,
            developer = null,
            releaseYear = null,
            genre = null,
            isFavorite = game.isFavorite,
            isDownloaded = game.isDownloaded,
            playableWithoutFile = game.playableWithoutFile,
            isRommGame = game.isRommGame,
            needsInstall = game.needsInstall
        ),
        isFocused = effectiveFocused,
        showPlatformBadge = showPlatformBadge,
        coverPathOverride = coverPathOverride,
        onCoverLoadFailed = onCoverLoadFailed,
        downloadIndicator = downloadIndicator,
        saturationOverride = saturation,
        useBoxArt = useBoxArt,
        coverSizePx = coverSizePx,
        modifier = modifier
            .fillMaxWidth()
            .then(if (cardHeight != null) Modifier.height(cardHeight) else Modifier)
            .navTransitionOrigin(game.id, isFocused)
            .clickableNoFocus(onClick = onClick, onLongClick = onLongClick)
    )
}
