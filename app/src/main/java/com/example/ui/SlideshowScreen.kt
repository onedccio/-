package com.example.ui

import android.widget.Toast
import android.Manifest
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.AppSettings
import com.example.data.PlaylistItem

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SlideshowScreen(
    viewModel: SlideshowViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lazyListState = rememberLazyListState()

    // Resolve context recursively to find Android Activity for window flag tuning
    val activity = remember(context) {
        var currentContext = context
        var resolvedActivity: android.app.Activity? = null
        while (currentContext is android.content.ContextWrapper) {
            if (currentContext is android.app.Activity) {
                resolvedActivity = currentContext
                break
            }
            currentContext = currentContext.baseContext
        }
        resolvedActivity
    }

    // Dynamic Screen Wakelock effect tied to playing status and user preference configuration
    val shouldKeepScreenOn = uiState.isPlaying && uiState.settings.keepScreenOn
    DisposableEffect(shouldKeepScreenOn, activity) {
        if (shouldKeepScreenOn) {
            activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Control bar visibility tied to screen taps
    var controlsVisible by remember { mutableStateOf(true) }
    var showClearConfirmation by remember { mutableStateOf(false) }

    // Media picker launcher
    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addSelectedImages(context, uris)
            controlsVisible = true
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.loadAlbums(context)
        } else {
            Toast.makeText(context, "未获得相册读取权限，无法导入相册", Toast.LENGTH_LONG).show()
        }
    }

    val checkAndImportAlbums = {
        val permission = if (android.os.Build.VERSION.SDK_INT >= 33) {
            android.Manifest.permission.READ_MEDIA_IMAGES
        } else {
            android.Manifest.permission.READ_EXTERNAL_STORAGE
        }
        
        val isGranted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            permission
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        
        if (isGranted) {
            viewModel.loadAlbums(context)
        } else {
            permissionLauncher.launch(permission)
        }
    }

    // Scroll thumbnail tray to centered selected item
    LaunchedEffect(uiState.currentImageIndex) {
        if (uiState.currentImageIndex in uiState.playlist.indices) {
            lazyListState.animateScrollToItem(uiState.currentImageIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (uiState.settings.isFullScreen) Color.Black else Color(0xFF1C1B1F))
            .testTag("slideshow_root")
    ) {
        val currentPlaylist = uiState.playlist
        val currentIndex = uiState.currentImageIndex

        if (currentPlaylist.isEmpty()) {
            // Elegant Empty State
            EmptyStateLayout(
                onPickImages = {
                    pickMediaLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onImportAlbums = checkAndImportAlbums
            )
        } else {
            val currentItem = currentPlaylist.getOrNull(currentIndex)
            if (currentItem != null) {
                val isFullScreen = uiState.settings.isFullScreen

                if (isFullScreen) {
                    // FULL SCREEN MODE: Image occupies entire display with Pinch Zoom and Double Tap reset
                    var scale by remember { mutableStateOf(1f) }
                    var offsetX by remember { mutableStateOf(0f) }
                    var offsetY by remember { mutableStateOf(0f) }

                    LaunchedEffect(currentItem.id) {
                        scale = 1f
                        offsetX = 0f
                        offsetY = 0f
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                    ) {
                        // Ambient Blur Layer Underneath (Only for FIT scale mode)
                        if (uiState.settings.scaleMode == "FIT") {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(currentItem.uriString)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .blur(28.dp)
                                    .alpha(0.4f)
                            )
                        }

                        // Primary Display Image with tap to toggle controls, double-tap zoom, pinch & pan
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(currentItem.id) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            if (scale > 1f) {
                                                scale = 1f
                                                offsetX = 0f
                                                offsetY = 0f
                                            } else {
                                                scale = 2.5f
                                            }
                                        },
                                        onTap = {
                                            controlsVisible = !controlsVisible
                                        }
                                    )
                                }
                                .pointerInput(currentItem.id) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        scale = (scale * zoom).coerceIn(1f, 5f)
                                        if (scale > 1f) {
                                            offsetX += pan.x * scale
                                            offsetY += pan.y * scale
                                        } else {
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                    }
                                }
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(currentItem.uriString)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Slideshow active display",
                                contentScale = when (uiState.settings.scaleMode) {
                                    "CROP" -> ContentScale.Crop
                                    "ORIGINAL" -> ContentScale.Inside
                                    else -> ContentScale.Fit
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer(
                                        scaleX = scale,
                                        scaleY = scale,
                                        translationX = offsetX,
                                        translationY = offsetY
                                    )
                                    .testTag("active_image")
                            )
                        }

                        // Countdown Progress Pill Overlay floating top-right (offset to avoid overlapping with top bar buttons)
                        AnimatedVisibility(
                            visible = true, // Always visible when full screen mode is active as per user requirements
                            enter = fadeIn() + expandIn(expandFrom = Alignment.TopEnd),
                            exit = fadeOut() + shrinkOut(shrinkTowards = Alignment.TopEnd),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .statusBarsPadding()
                                .padding(top = 80.dp, end = 16.dp)
                        ) {
                            CountdownIndicatorPill(
                                secondsRemaining = uiState.countdownRemainingSeconds,
                                totalDuration = if (uiState.settings.isTimeRandom) {
                                    uiState.settings.randomIntervalMaxSeconds
                                } else {
                                    uiState.settings.fixedIntervalSeconds
                                },
                                isPlaying = uiState.isPlaying,
                                addTimeSeconds = uiState.settings.addTimeSeconds,
                                onAddTime = { viewModel.addCountdownTime(uiState.settings.addTimeSeconds) }
                            )
                        }

                        // Floating top navigations stripe
                        AnimatedVisibility(
                            visible = controlsVisible,
                            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                        ) {
                            TopControlStrip(
                                itemName = currentItem.name,
                                currentIndex = currentIndex,
                                totalCount = currentPlaylist.size,
                                onOpenSettings = { viewModel.openSettings(true) },
                                onClearAll = { showClearConfirmation = true }
                            )
                        }

                        // Floating bottom panel
                        AnimatedVisibility(
                            visible = controlsVisible,
                            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                        ) {
                            BottomControlMasterPanel(
                                playlist = currentPlaylist,
                                currentIndex = currentIndex,
                                isPlaying = uiState.isPlaying,
                                settings = uiState.settings,
                                lazyListState = lazyListState,
                                onTogglePlay = { viewModel.togglePlaying() },
                                onPrev = { viewModel.prevImage() },
                                onNext = { viewModel.nextImage() },
                                onRandomJump = { viewModel.manualRandomJump() },
                                onSelectIndex = { viewModel.selectPhoto(it) },
                                onRemoveItem = { id -> viewModel.removePhoto(id) },
                                onImportMore = {
                                    pickMediaLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onToggleLoop = {
                                    val current = uiState.settings
                                    viewModel.updateSettings(current.copy(isLooping = !current.isLooping))
                                },
                                onImportAlbums = checkAndImportAlbums,
                                onClearAll = { showClearConfirmation = true }
                            )
                        }
                    }
                } else {
                    // STATELY STRUCTURED SLEEK INTERFACE MODE (As fully defined in user HTML preview)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1C1B1F)) // Sleek Interface Dark Background
                    ) {
                        // 1. Header Row
                        TopControlStrip(
                            itemName = currentItem.name,
                            currentIndex = currentIndex,
                            totalCount = currentPlaylist.size,
                            onOpenSettings = { viewModel.openSettings(true) },
                            onClearAll = { showClearConfirmation = true }
                        )

                        // 2. Main Viewport: Padded, Framed with border & background color matching the design specs
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .clip(RoundedCornerShape(32.dp))
                                .border(1.dp, Color(0xFF49454F), RoundedCornerShape(32.dp))
                                .background(Color.Black)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    controlsVisible = !controlsVisible
                                }
                        ) {
                            // Ambient blur underlay (fits scale mode)
                            if (uiState.settings.scaleMode == "FIT") {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(currentItem.uriString)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .blur(28.dp)
                                        .alpha(0.40f)
                                )
                            }

                            // Dynamic high-quality image display core
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(currentItem.uriString)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Slideshow active display",
                                contentScale = when (uiState.settings.scaleMode) {
                                    "CROP" -> ContentScale.Crop
                                    "ORIGINAL" -> ContentScale.Inside
                                    else -> ContentScale.Fit
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("active_image")
                            )

                            // Timer Countdown Overlay (floating in top right corner of the sleek frame)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(16.dp)
                            ) {
                                CountdownIndicatorPill(
                                    secondsRemaining = uiState.countdownRemainingSeconds,
                                    totalDuration = if (uiState.settings.isTimeRandom) {
                                        uiState.settings.randomIntervalMaxSeconds
                                    } else {
                                        uiState.settings.fixedIntervalSeconds
                                    },
                                    isPlaying = uiState.isPlaying,
                                    addTimeSeconds = uiState.settings.addTimeSeconds,
                                    onAddTime = { viewModel.addCountdownTime(uiState.settings.addTimeSeconds) }
                                )
                            }
                        }

                        // 3. Persistent Solid Slated Bottom Controller Panel
                        BottomControlMasterPanel(
                            playlist = currentPlaylist,
                            currentIndex = currentIndex,
                            isPlaying = uiState.isPlaying,
                            settings = uiState.settings,
                            lazyListState = lazyListState,
                            onTogglePlay = { viewModel.togglePlaying() },
                            onPrev = { viewModel.prevImage() },
                            onNext = { viewModel.nextImage() },
                            onRandomJump = { viewModel.manualRandomJump() },
                            onSelectIndex = { viewModel.selectPhoto(it) },
                            onRemoveItem = { id -> viewModel.removePhoto(id) },
                            onImportMore = {
                                pickMediaLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onToggleLoop = {
                                val current = uiState.settings
                                viewModel.updateSettings(current.copy(isLooping = !current.isLooping))
                            },
                            onImportAlbums = checkAndImportAlbums,
                            onClearAll = { showClearConfirmation = true }
                        )
                    }
                }
            }
        }

        // SETTINGS SHEET
        if (uiState.isSettingsOpen) {
            SettingsBottomSheet(
                settings = uiState.settings,
                onDismiss = { viewModel.openSettings(false) },
                onSave = { updated ->
                    viewModel.updateSettings(updated)
                }
            )
        }

        // ALBUM SELECTOR SHEET
        if (uiState.isAlbumSelectorOpen) {
            AlbumSelectionBottomSheet(
                albums = uiState.availableAlbums,
                onDismiss = { viewModel.closeAlbumSelector() },
                onSelectAlbum = { bucketId ->
                    viewModel.importAlbum(context, bucketId)
                    Toast.makeText(context, "开始导入选定相册照片...", Toast.LENGTH_SHORT).show()
                }
            )
        }

        // CLEAR CONFIRMATION DIALOG
        if (showClearConfirmation) {
            AlertDialog(
                onDismissRequest = { showClearConfirmation = false },
                title = { Text("清空播放列表", color = Color.White) },
                text = { Text("您确定要一键清空当前的播放列表吗？此操作无法撤销。", color = Color(0xFFE6E1E5)) },
                containerColor = Color(0xFF2E2D35),
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.clearPlaylist()
                            showClearConfirmation = false
                        }
                    ) {
                        Text("确定清空", color = Color(0xFFF15F5F), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearConfirmation = false }) {
                        Text("取消", color = Color(0xFFD0BCFF))
                    }
                }
            )
        }
    }
}

@Composable
fun EmptyStateLayout(onPickImages: () -> Unit, onImportAlbums: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp),
                        MaterialTheme.colorScheme.surfaceDim
                    )
                )
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.widthIn(max = 480.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .background(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(24.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                )
            }
            
            Spacer(modifier = Modifier.height(24.dp))
            
            Text(
                text = "随映轮播",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Text(
                text = "尚未导入任何图片。您可以手动选择多张照片导入，或者选择您设备上的特定文件夹/相册进行快速导入。",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                lineHeight = 24.sp
            )
            
            Spacer(modifier = Modifier.height(32.dp))
            
            Button(
                onClick = onPickImages,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("import_images_btn"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("选图并导入播放列表", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onImportAlbums,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("import_all_albums_btn"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                )
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("按特定本地相册导入", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}

@Composable
fun CountdownIndicatorPill(
    secondsRemaining: Int,
    totalDuration: Int,
    isPlaying: Boolean,
    addTimeSeconds: Int = 10,
    onAddTime: (() -> Unit)? = null
) {
    // Pulse animation state for the glowing dot status light
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    Surface(
        color = Color(0xFF1C1B1F).copy(alpha = 0.85f),
        contentColor = Color(0xFFD0BCFF),
        shape = RoundedCornerShape(32.dp),
        modifier = Modifier.border(1.5.dp, Color(0xFFD0BCFF).copy(alpha = 0.50f), RoundedCornerShape(32.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Pulsing live core indicator dot
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .alpha(if (isPlaying) pulseAlpha else 0.5f)
                    .background(if (isPlaying) Color(0xFFD0BCFF) else Color(0xFF938F99), CircleShape)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (isPlaying) {
                    val minutes = secondsRemaining / 60
                    val seconds = secondsRemaining % 60
                    "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
                } else {
                    "已暂停"
                },
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    fontSize = 20.sp
                )
            )

            if (isPlaying && onAddTime != null) {
                Spacer(modifier = Modifier.width(12.dp))
                // Vertical divider line
                Box(
                    modifier = Modifier
                        .width(1.5.dp)
                        .height(20.dp)
                        .background(Color(0xFF49454F))
                )
                Spacer(modifier = Modifier.width(12.dp))
                // Dynamic Add seconds button
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFD0BCFF).copy(alpha = 0.15f))
                        .border(1.dp, Color(0xFFD0BCFF).copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        .clickable { onAddTime() }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "+${addTimeSeconds}秒",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEADBFF)
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun TopControlStrip(
    itemName: String,
    currentIndex: Int,
    totalCount: Int,
    onOpenSettings: () -> Unit,
    onClearAll: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF1C1B1F)) // Matches header theme in mockup
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Filename metadata info display
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = itemName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp
                    ),
                    color = Color(0xFFE6E1E5),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "正在播放 $totalCount 张中的第 ${currentIndex + 1} 张",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF938F99)
                )
            }

            // Secondary functional nodes (Clear current stack & configurations)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onClearAll,
                    modifier = Modifier
                        .size(44.dp)
                        .background(Color(0xFF49454F), CircleShape),
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color(0xFFE6E1E5))
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "清空播放列表",
                        modifier = Modifier.size(20.dp)
                    )
                }
                
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(44.dp)
                        .background(Color(0xFF49454F), CircleShape)
                        .testTag("settings_btn"),
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color(0xFFE6E1E5))
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "设置",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

fun formatInterval(seconds: Int): String {
    if (seconds >= 60) {
        val mins = seconds / 60
        val secs = seconds % 60
        return if (secs > 0) "${mins}分${secs}秒" else "${mins}分钟"
    }
    return "${seconds}秒"
}

@Composable
fun BottomControlMasterPanel(
    playlist: List<PlaylistItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    settings: AppSettings,
    lazyListState: androidx.compose.foundation.lazy.LazyListState,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onRandomJump: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    onRemoveItem: (Long) -> Unit,
    onImportMore: () -> Unit,
    onToggleLoop: () -> Unit,
    onImportAlbums: () -> Unit,
    onClearAll: () -> Unit
) {
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    if (isLandscape) {
        // Space-Optimized Compact Landscape Panel (to prevent covering the image viewport in landscape orientation)
        Surface(
            color = Color(0xFF25232A).copy(alpha = 0.94f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(top = 10.dp, bottom = 12.dp)
            ) {
                // Header (Compact layout)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "浏览全部图片",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            ),
                            color = Color(0xFF938F99)
                        )
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF49454F)
                        )
                        Text(
                            text = "一键清空列表",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF2B8B5)
                            ),
                            modifier = Modifier
                                .clickable { onClearAll() }
                        )
                    }
                    Text(
                        text = "${playlist.size} 张已就绪",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFD0BCFF)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Compact Horizontal Thumbnail Tray
                LazyRow(
                    state = lazyListState,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF313033))
                                .border(1.dp, Color(0xFF49454F), RoundedCornerShape(12.dp))
                                .clickable(onClick = onImportMore),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "导入图片",
                                    tint = Color(0xFFD0BCFF),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "导入图片",
                                    fontSize = 8.sp,
                                    color = Color(0xFFE6E1E5),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    item {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF313033))
                                .border(1.dp, Color(0xFF49454F), RoundedCornerShape(12.dp))
                                .clickable(onClick = onImportAlbums),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.FolderOpen,
                                    contentDescription = "导入相册",
                                    tint = Color(0xFFD0BCFF),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "导入相册",
                                    fontSize = 8.sp,
                                    color = Color(0xFFE6E1E5),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = playlist,
                        key = { _, item -> item.id }
                    ) { index, item ->
                        val isSelected = index == currentIndex
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF1C1B1F))
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) Color(0xFFD0BCFF) else Color(0xFF49454F),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelectIndex(index) }
                        ) {
                            AsyncImage(
                                model = item.uriString,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(if (isSelected) 1f else 0.5f)
                            )
                            
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(14.dp)
                                    .background(Color.Black.copy(alpha = 0.75f), CircleShape)
                                    .clickable { onRemoveItem(item.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "移除",
                                    tint = Color(0xFFE6E1E5),
                                    modifier = Modifier.size(8.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Unified Single-Row Multi-Controller
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left: Current Settings Label badges
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .background(Color(0xFF313033), RoundedCornerShape(100.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("间隔 ", style = MaterialTheme.typography.labelSmall, color = Color(0xFF938F99), fontSize = 9.sp)
                            Text(
                                if (settings.isTimeRandom) "${settings.randomIntervalMinSeconds}s-${settings.randomIntervalMaxSeconds}s" else formatInterval(settings.fixedIntervalSeconds),
                                style = MaterialTheme.typography.labelSmall, color = Color(0xFFD0BCFF), fontSize = 9.sp
                            )
                        }

                        Row(
                            modifier = Modifier
                                .background(Color(0xFF313033), RoundedCornerShape(100.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("顺序 ", style = MaterialTheme.typography.labelSmall, color = Color(0xFF938F99), fontSize = 9.sp)
                            Text(
                                if (settings.isSequenceRandom) (if (settings.isAllowRepeat) "真随机" else "不重复随机") else "顺序",
                                style = MaterialTheme.typography.labelSmall, color = Color(0xFFD0BCFF), fontSize = 9.sp
                            )
                        }
                    }

                    // Right: Sleek mini controller panel
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Loop Playback
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(
                                    color = if (settings.isLooping) Color(0xFFD0BCFF).copy(alpha = 0.12f) else Color.Transparent,
                                    shape = CircleShape
                                )
                                .border(1.dp, if (settings.isLooping) Color(0xFFD0BCFF) else Color(0xFF49454F), CircleShape)
                                .clickable(onClick = onToggleLoop),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (settings.isLooping) Icons.Default.Repeat else Icons.Default.RepeatOne,
                                contentDescription = "循环切换",
                                tint = if (settings.isLooping) Color(0xFFD0BCFF) else Color(0xFFE6E1E5).copy(alpha = 0.6f),
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        // Skip back
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(Color(0xFF49454F), CircleShape)
                                .clickable(onClick = onPrev),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipPrevious,
                                contentDescription = "上一个",
                                tint = Color(0xFFE6E1E5),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Primary Play / Pause
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFFD0BCFF))
                                .clickable(onClick = onTogglePlay)
                                .testTag("play_pause_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "暂停" else "播放",
                                tint = Color(0xFF381E72),
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        // Skip forward
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(Color(0xFF49454F), CircleShape)
                                .clickable(onClick = onNext)
                                .testTag("next_image_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = "下一个",
                                tint = Color(0xFFE6E1E5),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Shuffle jump
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(Color(0xFF49454F), CircleShape)
                                .clickable(onClick = onRandomJump)
                                .testTag("manual_random_jump_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = "随机",
                                tint = Color(0xFFE6E1E5),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    } else {
        // Original Portrait / Default structure
        Surface(
            color = Color(0xFF25232A),
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(top = 20.dp, bottom = 24.dp)
        ) {
            // Horizontal image thumbnail tray
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "浏览全部图片",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        ),
                        color = Color(0xFF938F99)
                    )
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF49454F)
                    )
                    Text(
                        text = "一键清空列表",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF2B8B5)
                        ),
                        modifier = Modifier
                            .clickable { onClearAll() }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = "${playlist.size} 张已就绪",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFD0BCFF)
                )
            }
            
            LazyRow(
                state = lazyListState,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(90.dp)
            ) {
                // Import more photo slot
                item {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF313033))
                            .border(1.dp, Color(0xFF49454F), RoundedCornerShape(16.dp))
                            .clickable(onClick = onImportMore),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "导入更多照片",
                                tint = Color(0xFFD0BCFF),
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "导入图片",
                                fontSize = 10.sp,
                                color = Color(0xFFE6E1E5),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Import whole album direct slot
                item {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF313033))
                            .border(1.dp, Color(0xFF49454F), RoundedCornerShape(16.dp))
                            .clickable(onClick = onImportAlbums),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = "导入整个本地相册",
                                tint = Color(0xFFD0BCFF),
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "导入相册",
                                fontSize = 10.sp,
                                color = Color(0xFFE6E1E5),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                itemsIndexed(
                    items = playlist,
                    key = { _, item -> item.id }
                ) { index, item ->
                    val isSelected = index == currentIndex
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1C1B1F))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) Color(0xFFD0BCFF) else Color(0xFF49454F),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { onSelectIndex(index) }
                    ) {
                        AsyncImage(
                            model = item.uriString,
                            contentDescription = "Thumbnail for image ${item.name}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(if (isSelected) 1f else 0.5f)
                        )
                        
                        // Small trash delete badge corner button
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(20.dp)
                                .background(Color.Black.copy(alpha = 0.75f), CircleShape)
                                .clickable { onRemoveItem(item.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "移除此图",
                                tint = Color(0xFFE6E1E5),
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Controller Strip Buttons (Skip/Play/Pause/Shufflers/etc)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                // Loop playback toggler
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            color = if (settings.isLooping) Color(0xFFD0BCFF).copy(alpha = 0.12f) else Color.Transparent,
                            shape = CircleShape
                        )
                        .border(1.dp, if (settings.isLooping) Color(0xFFD0BCFF) else Color(0xFF49454F), CircleShape)
                        .clickable(onClick = onToggleLoop),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (settings.isLooping) Icons.Default.Repeat else Icons.Default.RepeatOne,
                        contentDescription = "循环模式切换",
                        tint = if (settings.isLooping) Color(0xFFD0BCFF) else Color(0xFFE6E1E5).copy(alpha = 0.6f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Skip backward (manual previous)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFF49454F), CircleShape)
                        .clickable(onClick = onPrev)
                        .testTag("prev_image_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = "上一张图片",
                        tint = Color(0xFFE6E1E5),
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Primary Play / Pause bubble button
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFFD0BCFF))
                        .clickable(onClick = onTogglePlay)
                        .testTag("play_pause_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        tint = Color(0xFF381E72),
                        modifier = Modifier.size(36.dp)
                    )
                }

                // Skip forward (manual next)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFF49454F), CircleShape)
                        .clickable(onClick = onNext)
                        .testTag("next_image_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "下一张图片",
                        tint = Color(0xFFE6E1E5),
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Manual Random Jump Switch (Shuffle)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFF49454F), CircleShape)
                        .clickable(onClick = onRandomJump)
                        .testTag("manual_random_jump_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "手动随机跳转一张",
                        tint = Color(0xFFE6E1E5),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Micro Metadata configuration highlights tags
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Interval pill tag
                Row(
                    modifier = Modifier
                        .background(Color(0xFF313033), RoundedCornerShape(100.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "时间间隔  ",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color(0xFF938F99),
                        fontSize = 10.sp
                    )
                    Text(
                        text = if (settings.isTimeRandom) "${settings.randomIntervalMinSeconds}s - ${settings.randomIntervalMaxSeconds}s" else formatInterval(settings.fixedIntervalSeconds),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = Color(0xFFD0BCFF),
                        fontSize = 11.sp
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Random style pill tag
                Row(
                    modifier = Modifier
                        .background(Color(0xFF313033), RoundedCornerShape(100.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "顺序  ",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color(0xFF938F99),
                        fontSize = 10.sp
                    )
                    Text(
                        text = if (settings.isSequenceRandom) {
                            if (settings.isAllowRepeat) "真随机" else "不重复随机"
                        } else {
                            "顺序遍历"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = Color(0xFFD0BCFF),
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSave: (AppSettings) -> Unit
) {
    // Local copy of properties for live adjustments in settings overlay state
    var fixedIntervalText by remember { mutableStateOf(settings.fixedIntervalSeconds.toString()) }
    val isValidFixedInterval = remember(fixedIntervalText) {
        val value = fixedIntervalText.toIntOrNull()
        value != null && value in 5..600
    }
    var isTimeRandom by remember { mutableStateOf(settings.isTimeRandom) }
    var randomMin by remember { mutableStateOf(settings.randomIntervalMinSeconds) }
    var randomMax by remember { mutableStateOf(settings.randomIntervalMaxSeconds) }

    var isSequenceRandom by remember { mutableStateOf(settings.isSequenceRandom) }
    var isAllowRepeat by remember { mutableStateOf(settings.isAllowRepeat) }

    var isLooping by remember { mutableStateOf(settings.isLooping) }
    var autoPlayOnStart by remember { mutableStateOf(settings.autoPlayOnStart) }
    var scaleMode by remember { mutableStateOf(settings.scaleMode) }
    var isFullScreen by remember { mutableStateOf(settings.isFullScreen) }
    var keepScreenOn by remember { mutableStateOf(settings.keepScreenOn) }
    var addTimeSeconds by remember { mutableStateOf(settings.addTimeSeconds) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 40.dp)
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
        ) {
            Text(
                text = "轮播随映设置",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            // Scale image view type selection
            Text(
                text = "图片缩放适配模式",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = 4.dp)
            )
            
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "FIT" to "适应屏幕 (带模糊底)",
                    "CROP" to "裁剪填充 (全屏)",
                    "ORIGINAL" to "原始比例 (居中)"
                ).forEach { (modeCode, label) ->
                    val isSelected = scaleMode == modeCode
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { scaleMode = modeCode },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 12.sp
                                ),
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Time random toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "启用时间随机间隔",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "开启时, 图片切换间隔将在范围内随机产生; 关闭时使用固定间隔",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = isTimeRandom,
                    onCheckedChange = { isTimeRandom = it },
                    modifier = Modifier.testTag("time_random_switch")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!isTimeRandom) {
                // Fixed seconds option selection ranging from 5s to 10 mins (600s)
                Text(
                    text = "固定切换时间 (秒)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                Text(
                    text = "请输入 5 至 600 之间的秒数。例如：5、10、30、60（1分钟）、180（3分钟）、300（5分钟）、600（10分钟）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                OutlinedTextField(
                    value = fixedIntervalText,
                    onValueChange = { newValue ->
                        // Only allow numeric input
                        if (newValue.all { it.isDigit() }) {
                            fixedIntervalText = newValue
                        }
                    },
                    label = { Text("切换时间 (秒)") },
                    placeholder = { Text("例如 10") },
                    isError = !isValidFixedInterval,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("fixed_interval_input"),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    ),
                    singleLine = true,
                    supportingText = {
                        if (!isValidFixedInterval) {
                            Text(
                                text = "输入无效！请填写 5 至 600 之间的任意整数秒",
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            val sec = fixedIntervalText.toIntOrNull() ?: 5
                            Text(
                                text = "设定时长为: ${formatInterval(sec)}",
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
            } else {
                // Bounds configuration range slider steppers
                Text(
                    text = "随机时间范围: ${formatInterval(randomMin)} ~ ${formatInterval(randomMax)}",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary
                )
                
                Spacer(modifier = Modifier.height(8.dp))

                // Precise text field entry for min and max bounds
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(15.dp)
                ) {
                    var minInput by remember(randomMin) { mutableStateOf(randomMin.toString()) }
                    var maxInput by remember(randomMax) { mutableStateOf(randomMax.toString()) }

                    OutlinedTextField(
                        value = minInput,
                        onValueChange = { newValue ->
                            if (newValue.all { it.isDigit() }) {
                                minInput = newValue
                                val v = newValue.toIntOrNull()
                                if (v != null && v in 1..600) {
                                    randomMin = v
                                    if (randomMax < v) {
                                        randomMax = v
                                    }
                                }
                            }
                        },
                        label = { Text("最小时间 (秒)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                        )
                    )

                    OutlinedTextField(
                        value = maxInput,
                        onValueChange = { newValue ->
                            if (newValue.all { it.isDigit() }) {
                                maxInput = newValue
                                val v = newValue.toIntOrNull()
                                if (v != null && v in 1..600) {
                                    randomMax = v.coerceAtLeast(randomMin)
                                }
                            }
                        },
                        label = { Text("最大时间 (秒)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                
                Text(text = "最小切换间隔: ${formatInterval(randomMin)}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = randomMin.toFloat(),
                    onValueChange = { 
                        randomMin = it.toInt()
                        if (randomMax < randomMin) randomMax = randomMin
                    },
                    valueRange = 1f..600f,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(text = "最大切换间隔: ${formatInterval(randomMax)}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = randomMax.toFloat(),
                    onValueChange = { 
                        randomMax = it.toInt().coerceAtLeast(randomMin)
                    },
                    valueRange = 1f..600f,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Sequence selection parameters
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "启用顺序随机 (乱序播放)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "开启时图片将以随机顺序遍历播放, 保证新鲜感",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = isSequenceRandom,
                    onCheckedChange = { isSequenceRandom = it },
                    modifier = Modifier.testTag("sequence_random_switch")
                )
            }

            if (isSequenceRandom) {
                Spacer(modifier = Modifier.height(12.dp))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "允许连续重复照片",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal)
                        )
                        Text(
                            text = "开启为\"真随机\"(可能会连续抽中同一张); 关闭为\"不重复随机\"(直到轮完一遍才开始下一轮列表循环)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isAllowRepeat,
                        onCheckedChange = { isAllowRepeat = it },
                        modifier = Modifier.testTag("allow_repeat_switch")
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Startup triggers & Loops
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "默认运行开启自动播放", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = autoPlayOnStart,
                    onCheckedChange = { autoPlayOnStart = it }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "循环播放全部列表", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = isLooping,
                    onCheckedChange = { isLooping = it }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "开启全屏免打扰模式", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = isFullScreen,
                    onCheckedChange = { isFullScreen = it },
                    modifier = Modifier.testTag("fullscreen_switch")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "播放过程保持屏幕常亮 (不息屏)", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = keepScreenOn,
                    onCheckedChange = { keepScreenOn = it },
                    modifier = Modifier.testTag("keep_screen_on_switch")
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "倒计时手动加码时间", style = MaterialTheme.typography.bodyMedium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(5, 10, 20, 30, 60).forEach { sec ->
                        val isSelected = addTimeSeconds == sec
                        Surface(
                            modifier = Modifier
                                .clickable { addTimeSeconds = sec },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "+${sec}s",
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Cancel / Confirmer buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("取消")
                }

                Button(
                    enabled = isTimeRandom || isValidFixedInterval,
                    onClick = {
                        val finalInterval = fixedIntervalText.toIntOrNull() ?: settings.fixedIntervalSeconds
                        onSave(
                            AppSettings(
                                fixedIntervalSeconds = finalInterval,
                                isTimeRandom = isTimeRandom,
                                randomIntervalMinSeconds = randomMin,
                                randomIntervalMaxSeconds = randomMax,
                                isSequenceRandom = isSequenceRandom,
                                isAllowRepeat = isAllowRepeat,
                                isLooping = isLooping,
                                autoPlayOnStart = autoPlayOnStart,
                                isFullScreen = isFullScreen,
                                scaleMode = scaleMode,
                                keepScreenOn = keepScreenOn,
                                addTimeSeconds = addTimeSeconds
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_settings_btn"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("保存设置", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumSelectionBottomSheet(
    albums: List<MediaAlbum>,
    onDismiss: () -> Unit,
    onSelectAlbum: (String) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF1C1B1F),
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    text = "选择本地相册导入",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                Text(
                    text = "点击以下系统检测到的包含照片的文件夹，即可一键把该相册的全部照片快速导入播放列表中：",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFCCC4F4),
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }

            if (albums.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = null,
                                tint = Color.Gray,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "未能在您的设备上检测到任何包含照片的相册/目录",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.LightGray
                            )
                        }
                    }
                }
            } else {
                items(
                    count = albums.size,
                    key = { index -> albums[index].bucketId }
                ) { index ->
                    val album = albums[index]
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectAlbum(album.bucketId) },
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF2E2D35),
                        border = BorderStroke(1.dp, Color(0xFF49454F))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Thumbnail cover
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF1C1B1F))
                            ) {
                                coil.compose.AsyncImage(
                                    model = album.coverUriString,
                                    contentDescription = album.albumName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            Spacer(modifier = Modifier.width(16.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = album.albumName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "共 ${album.photoCount} 张照片",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFCABEFF)
                                )
                            }

                            Icon(
                                imageVector = Icons.Default.ArrowForward,
                                contentDescription = "导入本相册",
                                tint = Color(0xFFD0BCFF),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color.White
                    ),
                    border = BorderStroke(1.dp, Color(0xFF49454F))
                ) {
                    Text("取消")
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
