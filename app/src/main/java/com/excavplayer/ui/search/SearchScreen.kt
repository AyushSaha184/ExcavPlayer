package com.excavplayer.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import com.excavplayer.ui.theme.rememberSystemReducedMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.excavplayer.R
import com.excavplayer.domain.model.Video
import com.excavplayer.domain.model.VideoSortOption
import com.excavplayer.domain.model.sortedByOption
import com.excavplayer.ui.components.*
import com.excavplayer.ui.theme.ExcavPalette
import dev.chrisbanes.haze.hazeSource

@Composable
fun SearchScreen(
    query: String,
    results: List<Video>,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onPlay: (Video) -> Unit,
    onRenameVideo: (Video, String) -> Unit = { _, _ -> },
    onDeleteVideo: (Video) -> Unit = {},
    onDeleteVideos: (List<Video>) -> Unit = { videos -> if (videos.isNotEmpty()) videos.forEach(onDeleteVideo) },
    sortOption: VideoSortOption = VideoSortOption.TITLE_ASC,
    onSortOptionChange: (VideoSortOption) -> Unit = {}
) {
    val sortedResults = remember(results, sortOption) { results.sortedByOption(sortOption) }
    var selectedVideoIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val isSelectionMode = selectedVideoIds.isNotEmpty()
    var isOverflowMenuOpen by remember { mutableStateOf(false) }

    var selectedVideoForMenu by remember { mutableStateOf<Video?>(null) }
    var renameVideoTarget by remember { mutableStateOf<Video?>(null) }
    var propertiesVideo by remember { mutableStateOf<Video?>(null) }

    val toggleVideoSelection: (String) -> Unit = { id ->
        selectedVideoIds = if (id in selectedVideoIds) {
            selectedVideoIds - id
        } else {
            selectedVideoIds + id
        }
    }

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val reducedMotion = rememberSystemReducedMotion()

    BackHandler(enabled = isSelectionMode) {
        selectedVideoIds = emptySet()
    }

    LaunchedEffect(isSelectionMode) {
        if (isSelectionMode) {
            selectedVideoForMenu = null
            keyboardController?.hide()
        } else {
            isOverflowMenuOpen = false
        }
    }

    LaunchedEffect(results) {
        if (selectedVideoIds.isNotEmpty()) {
            val validIds = results.mapTo(HashSet()) { it.id }
            val pruned = selectedVideoIds.intersect(validIds)
            if (pruned != selectedVideoIds) {
                selectedVideoIds = pruned
            }
        }
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        runCatching {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ExcavPalette.Ink)
    ) {
        val searchListState = androidx.compose.foundation.lazy.rememberLazyListState()
        val isScrolled by remember {
            derivedStateOf {
                searchListState.firstVisibleItemIndex > 0 || searchListState.firstVisibleItemScrollOffset > 10
            }
        }

        val hazeState = LocalHazeState.current
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        LazyColumn(
            state = searchListState,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = statusBarTop + 96.dp,
                bottom = 100.dp
            ),
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState)
        ) {
            if (sortedResults.isEmpty() && query.isNotBlank()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyState(
                            icon = Icons.Default.SearchOff,
                            label = "No videos matching \"$query\""
                        )
                    }
                }
            } else {
                items(sortedResults, key = { it.id }) { video ->
                    val isVideoSelected = video.id in selectedVideoIds
                    ListVideoRow(
                        video = video,
                        isSelected = isVideoSelected,
                        isSelectionMode = isSelectionMode,
                        modifier = if (reducedMotion) Modifier else Modifier.animateItem(
                            placementSpec = spring(
                                dampingRatio = 0.86f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ),
                        onClick = {
                            if (isSelectionMode) {
                                toggleVideoSelection(video.id)
                            } else {
                                onPlay(video)
                            }
                        },
                        onLongClick = {
                            toggleVideoSelection(video.id)
                        },
                        onMoreClick = if (!isSelectionMode) { { selectedVideoForMenu = video } } else null,
                        dropdownMenu = {
                            if (!isSelectionMode && selectedVideoForMenu?.id == video.id) {
                                VideoOptionsMenu(
                                    expanded = true,
                                    video = video,
                                    onDismiss = { selectedVideoForMenu = null },
                                    onRename = { renameVideoTarget = video },
                                    onProperties = { propertiesVideo = video },
                                    onDelete = { onDeleteVideo(video) }
                                )
                            }
                        }
                    )
                }
            }
        }

        // Floating Top Glass Search Bar
        ProgressiveHeaderContainer(
            modifier = Modifier.align(Alignment.TopCenter),
            isScrolled = isScrolled,
            fadeHeight = 20.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassmorphicBackButton(
                    onClick = {
                        if (isSelectionMode) {
                            selectedVideoIds = emptySet()
                        } else {
                            onBack()
                        }
                    }
                )
                Spacer(Modifier.width(12.dp))
                AnimatedContent(
                    targetState = isSelectionMode,
                    transitionSpec = {
                        if (reducedMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                        }
                    },
                    label = "search_header_mode",
                    modifier = Modifier.weight(1f)
                ) { inSelection ->
                    if (inSelection) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${selectedVideoIds.size} selected",
                                color = ExcavPalette.Text,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            )
                        }
                    } else {
                        val pillShape = remember { RoundedCornerShape(percent = 50) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .lightweightLiquidGlass(shape = pillShape)
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = ExcavPalette.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (query.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.search),
                                            color = ExcavPalette.TextMuted,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp)
                                        )
                                    }
                                    val searchFieldState = rememberSyncedTextFieldState(query, onQueryChange)
                                    val searchScrollState = rememberScrollState()
                                    BasicTextField(
                                        state = searchFieldState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequester),
                                        lineLimits = TextFieldLineLimits.SingleLine,
                                        scrollState = searchScrollState,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = ExcavPalette.Text,
                                            fontSize = 14.sp
                                        ),
                                        cursorBrush = SolidColor(ExcavPalette.Text),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
                                    )
                                }
                                if (query.isNotEmpty()) {
                                    Spacer(Modifier.width(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .clickable { onQueryChange("") },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Clear",
                                            tint = ExcavPalette.TextMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = !isSelectionMode && sortedResults.isNotEmpty(),
                    enter = if (reducedMotion) EnterTransition.None else (fadeIn(tween(180)) + scaleIn(initialScale = 0.95f)),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(140))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(8.dp))
                        VideoSortButton(
                            currentSort = sortOption,
                            onSortSelected = onSortOptionChange,
                            menuKey = "sort_search",
                            compact = true
                        )
                    }
                }
                AnimatedVisibility(
                    visible = isSelectionMode,
                    enter = if (reducedMotion) EnterTransition.None else (fadeIn(tween(180)) + scaleIn(initialScale = 0.95f)),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(140))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(8.dp))
                        GlassmorphicHeaderActions(
                            isSelectionMode = true,
                            onMoreClick = { isOverflowMenuOpen = true },
                            dropdownMenu = {
                                val selVideos = results.filter { it.id in selectedVideoIds }
                                BatchDeleteOptionsMenu(
                                    expanded = isOverflowMenuOpen,
                                    selectedCount = selVideos.size,
                                    onDismiss = { isOverflowMenuOpen = false },
                                    onDelete = {
                                        onDeleteVideos(selVideos)
                                        selectedVideoIds = emptySet()
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    // Modals & Dialogs
    propertiesVideo?.let { video ->
        VideoPropertiesDialog(
            video = video,
            onDismiss = { propertiesVideo = null }
        )
    }

    renameVideoTarget?.let { video ->
        RenameVideoDialog(
            video = video,
            onRename = { onRenameVideo(video, it) },
            onDismiss = { renameVideoTarget = null }
        )
    }
}
