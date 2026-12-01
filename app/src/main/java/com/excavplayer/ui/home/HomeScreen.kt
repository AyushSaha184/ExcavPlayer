package com.excavplayer.ui.home

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import com.excavplayer.ui.theme.rememberSystemReducedMotion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import com.excavplayer.ui.components.GlassmorphicBackButton
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.excavplayer.R
import com.excavplayer.domain.model.Folder
import com.excavplayer.domain.model.NaturalVideoComparator
import com.excavplayer.domain.model.VideoSortOption
import com.excavplayer.domain.model.sortedByOption
import com.excavplayer.domain.model.Video
import com.excavplayer.domain.derivation.VideoGroup
import com.excavplayer.ui.components.*
import com.excavplayer.ui.theme.ExcavPalette
import com.excavplayer.ui.theme.ExcavShapes
import dev.chrisbanes.haze.hazeSource

private fun checkStoragePermission(context: android.content.Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED)
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
}

@Composable
fun HomeScreen(
    continueWatching: List<Video>,
    folders: List<Folder>,
    videos: List<Video> = emptyList(),
    pagedVideos: kotlinx.coroutines.flow.Flow<androidx.paging.PagingData<Video>>? = null,
    groups: List<VideoGroup> = emptyList(),
    onPlay: (Video, List<Video>?) -> Unit,
    onOpenFolder: (Folder) -> Unit,
    onRenameVideo: (Video, String) -> Unit,
    onDeleteVideo: (Video) -> Unit,
    onDeleteVideos: (List<Video>) -> Unit = {},
    onRemoveFromContinueWatching: (Video) -> Unit = {},
    onGroupScrollChanged: (Boolean) -> Unit = {},
    gridState: LazyGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState(),
    onSearch: () -> Unit = {},
    onRefresh: (() -> Unit)? = null,
    sortOption: VideoSortOption = VideoSortOption.TITLE_ASC,
    onSortOptionChange: (VideoSortOption) -> Unit = {}
) {
    val context = LocalContext.current
    var hasStoragePermission by remember {
        mutableStateOf(checkStoragePermission(context))
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val currentPerm = checkStoragePermission(context)
                if (currentPerm != hasStoragePermission) {
                    hasStoragePermission = currentPerm
                    if (currentPerm) {
                        onRefresh?.invoke()
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val thumbnailLoader = rememberThumbnailLoader()
    LaunchedEffect(videos) {
        if (videos.isNotEmpty()) {
            thumbnailLoader.preloadThumbnails(videos.take(16).map { it.uri })
        }
    }

    var selectedGroup by remember { mutableStateOf<VideoGroup?>(null) }
    var selectedVideoIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val isSelectionMode = selectedVideoIds.isNotEmpty()

    var isOverflowMenuOpen by remember { mutableStateOf(false) }

    // Dialog targets
    var selectedVideoForMenu by remember { mutableStateOf<Video?>(null) }
    var propertiesVideo by remember { mutableStateOf<Video?>(null) }
    var propertiesMultiVideos by remember { mutableStateOf<List<Video>?>(null) }
    var renameVideoTarget by remember { mutableStateOf<Video?>(null) }

    BackHandler(enabled = isSelectionMode || selectedGroup != null) {
        if (isSelectionMode) {
            selectedVideoIds = emptySet()
        } else {
            selectedGroup = null
        }
    }

    // A group only exists while it still has two or more videos. Deleting down
    // to a single video (or none) removes it from the derived groups, so the
    // open detail page would be left showing a group that no longer exists.
    // Return to the Home list the group was opened from instead.
    LaunchedEffect(groups, selectedGroup) {
        val open = selectedGroup ?: return@LaunchedEffect
        if (groups.none { it.id == open.id }) {
            selectedGroup = null
            selectedVideoIds = emptySet()
        }
    }

    // The floating dock in ExcavApp cannot observe the group detail list, so
    // report its scroll state and clear it again once the detail page closes.
    LaunchedEffect(selectedGroup) {
        if (selectedGroup == null) onGroupScrollChanged(false)
    }

    val reducedMotion = rememberSystemReducedMotion()

    AnimatedContent(
        targetState = selectedGroup,
        transitionSpec = {
            if (reducedMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                fadeIn(animationSpec = tween(200, easing = FastOutSlowInEasing))
                    .togetherWith(fadeOut(animationSpec = tween(160, easing = FastOutSlowInEasing)))
            }
        },
        label = "homeGroupNavigationTransition",
        modifier = Modifier.fillMaxSize()
    ) { currentGroup ->
        if (currentGroup != null) {
            val group = currentGroup
            val groupVideos = remember(group, videos, sortOption) {
                val groupIds = group.videos.map { it.id }.toSet()
                val list = videos.filter { it.id in groupIds }.ifEmpty { group.videos }
                list.sortedByOption(sortOption)
            }
            LaunchedEffect(groupVideos) {
                if (groupVideos.isNotEmpty()) {
                    thumbnailLoader.preloadThumbnails(groupVideos.take(16).map { it.uri })
                }
            }
            val groupListState = androidx.compose.foundation.lazy.rememberLazyListState()
            val isGroupScrolled by remember {
                derivedStateOf {
                    groupListState.firstVisibleItemIndex > 0 || groupListState.firstVisibleItemScrollOffset > 10
                }
            }

            // Feed the group page scroll position to the dock's collapse logic.
            LaunchedEffect(isGroupScrolled) {
                onGroupScrollChanged(isGroupScrolled)
            }

            val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

            Box(modifier = Modifier.fillMaxSize()) {
                val hazeState = LocalHazeState.current
                LazyColumn(
                    state = groupListState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusBarTop + 64.dp, bottom = 90.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = hazeState)
                ) {
                    items(groupVideos, key = { it.id }, contentType = { "video_row" }) { video ->
                        val isVideoSelected = video.id in selectedVideoIds
                        ListVideoRow(
                            video = video,
                            isSelected = isVideoSelected,
                            isSelectionMode = isSelectionMode,
                            onClick = {
                                if (isSelectionMode) {
                                    selectedVideoIds = if (isVideoSelected) {
                                        selectedVideoIds - video.id
                                    } else {
                                        selectedVideoIds + video.id
                                    }
                                } else {
                                    onPlay(video, groupVideos)
                                }
                            },
                            onLongClick = {
                                selectedVideoIds = if (isVideoSelected) {
                                    selectedVideoIds - video.id
                                } else {
                                    selectedVideoIds + video.id
                                }
                            },
                            modifier = if (reducedMotion) Modifier else Modifier.animateItem(
                                placementSpec = spring(
                                    dampingRatio = 0.86f,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            ),
                            onMoreClick = if (!isSelectionMode) { { selectedVideoForMenu = video } } else null,
                            dropdownMenu = {
                                if (!isSelectionMode && selectedVideoForMenu?.id == video.id) {
                                    VideoOptionsMenu(
                                        expanded = true,
                                        video = video,
                                        onDismiss = { selectedVideoForMenu = null },
                                        onRename = { renameVideoTarget = video },
                                        onProperties = { propertiesVideo = video },
                                        onDelete = {
                                            selectedVideoForMenu = null
                                            onDeleteVideo(video)
                                        }
                                    )
                                }
                            }
                        )
                    }

                    item {
                        Spacer(Modifier.height(80.dp))
                    }
                }

                // Floating Group Header with Glass Back Button
                ProgressiveHeaderContainer(
                    modifier = Modifier.align(Alignment.TopCenter),
                    isScrolled = isGroupScrolled,
                    fadeHeight = 20.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassmorphicBackButton(
                            onClick = { selectedGroup = null },
                            size = 38.dp
                        )

                        Spacer(Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = group.name,
                                color = ExcavPalette.Text,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${groupVideos.size} ${if (groupVideos.size == 1) "video" else "videos"} • ${formatFileSize(groupVideos.sumOf { it.sizeBytes })}",
                                color = ExcavPalette.TextMuted,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                            )
                        }

                        if (isSelectionMode) {
                            val selVideos = groupVideos.filter { it.id in selectedVideoIds }
                            Box {
                                IconButton(onClick = { isOverflowMenuOpen = true }) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "Menu",
                                        tint = ExcavPalette.Text
                                    )
                                }
                                BatchVideoOptionsMenu(
                                    expanded = isOverflowMenuOpen,
                                    selectedVideos = selVideos,
                                    onDismiss = { isOverflowMenuOpen = false },
                                    onPlaySelected = {
                                        if (selVideos.isNotEmpty()) {
                                            onPlay(selVideos.first(), selVideos)
                                            selectedVideoIds = emptySet()
                                        }
                                    },
                                    onShare = {
                                        val uris = ArrayList<Uri>()
                                        selVideos.forEach { uris.add(Uri.parse(it.uri)) }
                                        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                            type = "video/*"
                                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "Share Videos"))
                                        selectedVideoIds = emptySet()
                                    },
                                    onRename = if (selVideos.size == 1) {
                                        { renameVideoTarget = selVideos.first() }
                                    } else null,
                                    onProperties = {
                                        if (selVideos.size == 1) {
                                            propertiesVideo = selVideos.first()
                                        } else {
                                            propertiesMultiVideos = selVideos
                                        }
                                    },
                                    onDelete = {
                                        onDeleteVideos(selVideos)
                                        selectedVideoIds = emptySet()
                                    }
                                )
                            }
                        } else if (groupVideos.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            VideoSortButton(
                                currentSort = sortOption,
                                onSortSelected = onSortOptionChange,
                                menuKey = "sort_home_group_${group.id}"
                            )
                        }
                    }
                }
            }
        } else {
            // Main Home View
            val isHomeScrolled by remember {
                derivedStateOf {
                    gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 10
                }
            }

            val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

            Box(modifier = Modifier.fillMaxSize()) {
                val hazeState = LocalHazeState.current
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(160.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusBarTop + 64.dp, bottom = 90.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = hazeState)
                ) {
                    // Storage Permission Warning Banner if permission is not granted
                    if (!hasStoragePermission) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ExcavShapes.Card)
                                    .border(1.dp, ExcavPalette.Error.copy(alpha = 0.4f), ExcavShapes.Card),
                                color = ExcavPalette.SurfaceCard
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .background(ExcavPalette.ErrorContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FolderOff,
                                            contentDescription = null,
                                            tint = ExcavPalette.Error,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }

                                    Spacer(Modifier.height(12.dp))

                                    Text(
                                        text = "Storage Permission Required",
                                        color = ExcavPalette.Text,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 17.sp
                                        )
                                    )

                                    Spacer(Modifier.height(6.dp))

                                    Text(
                                        text = "ExcavPlayer requires access to your media files to display and play your video library.",
                                        color = ExcavPalette.TextMuted,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                        textAlign = TextAlign.Center
                                    )

                                    Spacer(Modifier.height(16.dp))

                                    Button(
                                        onClick = {
                                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                            }
                                            context.startActivity(intent)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(containerColor = ExcavPalette.Blue),
                                        shape = ExcavShapes.Pill
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Settings,
                                            contentDescription = null,
                                            tint = ExcavPalette.Ink,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Open App Settings",
                                            color = ExcavPalette.Ink,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Continue Watching: Left-Swipable Horizontal Row (LazyRow)
                    if (continueWatching.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SectionTitle(stringResource(R.string.continue_watching))
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(continueWatching, key = { "cw_${it.id}" }, contentType = { "continue_watching_card" }) { video ->
                                        val isVideoSelected = video.id in selectedVideoIds
                                        ContinueWatchingRowCard(
                                            video = video,
                                            isSelected = isVideoSelected,
                                            isSelectionMode = isSelectionMode,
                                            onClick = {
                                                if (isSelectionMode) {
                                                    selectedVideoIds = if (isVideoSelected) {
                                                        selectedVideoIds - video.id
                                                    } else {
                                                        selectedVideoIds + video.id
                                                    }
                                                } else {
                                                    onPlay(video, null)
                                                }
                                            },
                                            onLongClick = {
                                                selectedVideoIds = if (isVideoSelected) {
                                                    selectedVideoIds - video.id
                                                } else {
                                                    selectedVideoIds + video.id
                                                }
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
                                                        onDelete = {
                                                            selectedVideoForMenu = null
                                                            onDeleteVideo(video)
                                                        },
                                                        onRemoveFromContinueWatching = { onRemoveFromContinueWatching(video) }
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        item(span = { GridItemSpan(maxLineSpan) }, contentType = "spacer") {
                            Spacer(Modifier.height(4.dp))
                        }
                    }

                    // Groups Section
                    if (groups.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, contentType = "section_header") {
                            SectionTitle("Groups")
                        }

                        items(groups, key = { "group_${it.id}" }, contentType = { "group_card" }) { group ->
                            GroupCard(
                                groupName = group.name,
                                videos = group.videos,
                                isSelectionMode = isSelectionMode,
                                onClick = { 
                                    selectedGroup = group 
                                },
                                onLongClick = null,
                                modifier = if (reducedMotion) Modifier else Modifier.animateItem()
                            )
                        }
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(Modifier.height(80.dp))
                    }
                }

                BrandHeader(
                    onSearch = onSearch,
                    onRefresh = {
                        val currentPerm = checkStoragePermission(context)
                        hasStoragePermission = currentPerm
                        onRefresh?.invoke()
                    },
                    isScrolled = isHomeScrolled,
                    isSelectionMode = isSelectionMode,
                    selectedCount = selectedVideoIds.size,
                    onMoreClick = { isOverflowMenuOpen = true },
                    dropdownMenu = {
                        if (isSelectionMode) {
                            val allVideos = videos.ifEmpty { continueWatching + groups.flatMap { it.videos } }
                            val selVideos = allVideos.filter { it.id in selectedVideoIds }.distinctBy { it.id }
                            BatchVideoOptionsMenu(
                                expanded = isOverflowMenuOpen,
                                selectedVideos = selVideos,
                                onDismiss = { isOverflowMenuOpen = false },
                                onPlaySelected = {
                                    if (selVideos.isNotEmpty()) {
                                        onPlay(selVideos.first(), selVideos)
                                        selectedVideoIds = emptySet()
                                    }
                                },
                                onShare = {
                                    val uris = ArrayList<Uri>()
                                    selVideos.forEach { uris.add(Uri.parse(it.uri)) }
                                    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                        type = "video/*"
                                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share Videos"))
                                    selectedVideoIds = emptySet()
                                },
                                onRename = if (selVideos.size == 1) {
                                    { renameVideoTarget = selVideos.first() }
                                } else null,
                                onProperties = {
                                    if (selVideos.size == 1) {
                                        propertiesVideo = selVideos.first()
                                    } else {
                                        propertiesMultiVideos = selVideos
                                    }
                                },
                                onDelete = {
                                    onDeleteVideos(selVideos)
                                    selectedVideoIds = emptySet()
                                }
                            )
                        }
                    },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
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

    propertiesMultiVideos?.let { vids ->
        MultiVideoPropertiesDialog(
            videos = vids,
            onDismiss = { propertiesMultiVideos = null }
        )
    }

    renameVideoTarget?.let { video ->
        RenameVideoDialog(
            video = video,
            onRename = { 
                onRenameVideo(video, it)
                selectedVideoIds = emptySet()
            },
            onDismiss = { renameVideoTarget = null }
        )
    }
}

@Composable
fun HomeBrandTitle(
    modifier: Modifier = Modifier
) {
    val style = MaterialTheme.typography.displayLarge
    val logoHeight = with(LocalDensity.current) { (style.fontSize * 0.9f).toDp() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.app_logo),
            contentDescription = null,
            modifier = Modifier
                .height(logoHeight)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
        )
    }
}
