package com.zeph.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zeph.launcher.data.AppInfo
import com.zeph.launcher.data.DisplayApp
import com.zeph.launcher.data.VisualMode
import com.zeph.launcher.ui.gestures.OneUiSafeGestures
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun HomeScreen(
    pinnedApps: List<DisplayApp>,
    visualMode: VisualMode,
    showWallpaper: Boolean,
    iconCacheVersion: Int,
    getCachedGlyphBitmap: (AppInfo, Int, Boolean) -> Bitmap?,
    loadGlyphBitmap: suspend (AppInfo, Int, Boolean) -> Bitmap?,
    onAppClick: (DisplayApp) -> Unit,
    onAppLongClick: (DisplayApp) -> Unit,
    onAppSwipeRight: (DisplayApp) -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenClockApp: () -> Unit,
    onOpenCalendarApp: () -> Unit,
    onOpenSettings: () -> Unit,
    onDoubleTapLock: () -> Unit,
    onSwipeDownNotifications: () -> Unit,
    onTwoFingerSwipeDownQuickSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val nowMillis = rememberMinuteTicker()
    val context = LocalContext.current

    val timeText = remember(nowMillis, context) {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(nowMillis))
    }
    val dateText = remember(nowMillis) {
        SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(nowMillis))
    }

    val homeBackground = if (showWallpaper) {
        Color.Black.copy(alpha = 0.42f)
    } else {
        MaterialTheme.colorScheme.background
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    color = homeBackground,
                    blendMode = BlendMode.Src
                )
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .pointerInput(density) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    val startX = firstDown.position.x
                    val startY = firstDown.position.y
                    val widthPx = size.width.toFloat()
                    var maxPointers = 1
                    var lastX = startX
                    var lastY = startY
                    var childConsumedDrag = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed > maxPointers) maxPointers = pressed
                        val primary = event.changes.firstOrNull { it.id == firstDown.id }
                        if (primary != null) {
                            if (primary.pressed && primary.isConsumed) {
                                childConsumedDrag = true
                            }
                            lastX = primary.position.x
                            lastY = primary.position.y
                        }
                        if (pressed == 0) break
                    }

                    if (childConsumedDrag) return@awaitEachGesture

                    val gesture = OneUiSafeGestures.classifyHomeSwipe(
                        startXPx = startX,
                        screenWidthPx = widthPx,
                        density = density,
                        totalDragX = lastX - startX,
                        totalDragY = lastY - startY,
                        maxPointerCount = maxPointers
                    )
                    when (gesture) {
                        OneUiSafeGestures.HomeSwipeDirection.UP -> onOpenDrawer()
                        OneUiSafeGestures.HomeSwipeDirection.DOWN_SINGLE -> onSwipeDownNotifications()
                        OneUiSafeGestures.HomeSwipeDirection.DOWN_TWO_FINGER -> onTwoFingerSwipeDownQuickSettings()
                        OneUiSafeGestures.HomeSwipeDirection.NONE -> Unit
                    }
                }
            }
            .testTag("home_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 20.dp)
        ) {
            // Minimalist Clock / Date Header — tap clock for Alarms, tap date for Calendar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
                    .testTag("home_clock_header")
            ) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 68.sp,
                        lineHeight = 72.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenClockApp)
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenCalendarApp)
                        .padding(end = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            letterSpacing = 0.4.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Calm negative space in middle — double tap to lock screen, long-press for Settings
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { onDoubleTapLock() },
                            onLongPress = { onOpenSettings() }
                        )
                    }
                    .testTag("home_empty_space")
            )

            // Thumb-Zone Pinned Favorites (Lower half of 6.7-inch display)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pinned_apps_list"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (pinnedApps.isEmpty()) {
                    Text(
                        text = "Swipe up or tap Search to pin favorites",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    pinnedApps.forEach { app ->
                        key(app.key) {
                            PinnedAppRow(
                                app = app,
                                visualMode = visualMode,
                                iconCacheVersion = iconCacheVersion,
                                getCachedGlyphBitmap = getCachedGlyphBitmap,
                                loadGlyphBitmap = loadGlyphBitmap,
                                onClick = { onAppClick(app) },
                                onLongClick = { onAppLongClick(app) },
                                onSwipeRight = { onAppSwipeRight(app) }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Clean full-width thumb-zone Search pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.50f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .clickable(onClick = onOpenDrawer)
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .testTag("home_search_trigger"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SearchGlyphIcon(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Search apps...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PinnedAppRow(
    app: DisplayApp,
    visualMode: VisualMode,
    iconCacheVersion: Int,
    getCachedGlyphBitmap: (AppInfo, Int, Boolean) -> Bitmap?,
    loadGlyphBitmap: suspend (AppInfo, Int, Boolean) -> Bitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSwipeRight: () -> Unit
) {
    val density = LocalDensity.current
    val iconSizeDp = 26.dp
    val glyphSizePx = remember(density) { with(density) { iconSizeDp.roundToPx() } }
    val swipeThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }
    val latestOnSwipeRight by rememberUpdatedState(onSwipeRight)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .pointerInput(app.key, swipeThresholdPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startX = down.position.x
                    val startY = down.position.y
                    val touchSlop = viewConfiguration.touchSlop
                    var trackingSwipeRight = false
                    var lastX = startX

                    while (true) {
                        val event = awaitPointerEvent()
                        val primary = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!primary.pressed) {
                            if (trackingSwipeRight) {
                                lastX = primary.position.x
                                primary.consume()
                            }
                            break
                        }

                        val dx = primary.position.x - startX
                        val dy = primary.position.y - startY
                        if (!trackingSwipeRight) {
                            if ((abs(dy) > touchSlop && abs(dy) >= abs(dx)) || dx < -touchSlop) {
                                return@awaitEachGesture
                            }
                            if (dx > touchSlop && dx > abs(dy)) {
                                trackingSwipeRight = true
                                lastX = primary.position.x
                                primary.consume()
                            }
                        } else {
                            lastX = primary.position.x
                            primary.consume()
                        }
                    }

                    if (trackingSwipeRight && (lastX - startX) >= swipeThresholdPx) {
                        latestOnSwipeRight()
                    }
                }
            }
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .testTag("pinned_app_${app.info.packageName}"),
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (visualMode != VisualMode.TYPOGRAPHIC) {
                AppIconGlyph(
                    app = app,
                    visualMode = visualMode,
                    iconCacheVersion = iconCacheVersion,
                    glyphSizePx = glyphSizePx,
                    getCachedGlyphBitmap = getCachedGlyphBitmap,
                    loadGlyphBitmap = loadGlyphBitmap,
                    reserveSpaceWhenNull = false,
                    iconSizeDp = iconSizeDp,
                    gapDp = 16.dp
                )
            }

            Text(
                text = app.displayName,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 23.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-0.2).sp
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (app.swipeRightTarget != null) {
                ChevronRightIcon(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.60f),
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(14.dp)
                )
            }
        }

        // P1: Inline Notification Peek — single muted line replacing noisy red badges
        val preview = app.notificationPreview
        if (preview != null && preview.summaryLine.isNotBlank()) {
            Text(
                text = preview.summaryLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(
                    start = if (visualMode != VisualMode.TYPOGRAPHIC) 42.dp else 0.dp,
                    top = 2.dp
                )
            )
        }
    }
}

@Composable
internal fun AppIconGlyph(
    app: DisplayApp,
    visualMode: VisualMode,
    iconCacheVersion: Int,
    glyphSizePx: Int,
    getCachedGlyphBitmap: (AppInfo, Int, Boolean) -> Bitmap?,
    loadGlyphBitmap: suspend (AppInfo, Int, Boolean) -> Bitmap?,
    reserveSpaceWhenNull: Boolean,
    iconSizeDp: Dp = 24.dp,
    gapDp: Dp = 14.dp
) {
    val monochrome = visualMode == VisualMode.MINIMAL_GLYPH
    val cached = remember(app.key, glyphSizePx, iconCacheVersion, monochrome) {
        getCachedGlyphBitmap(app.info, glyphSizePx, monochrome)
    }
    var loaded by remember(app.key, glyphSizePx, iconCacheVersion, monochrome) {
        mutableStateOf<Bitmap?>(null)
    }
    LaunchedEffect(app.key, glyphSizePx, iconCacheVersion, monochrome) {
        if (cached == null) {
            loaded = loadGlyphBitmap(app.info, glyphSizePx, monochrome)
        }
    }
    val glyph = cached ?: loaded
    if (glyph != null) {
        Image(
            bitmap = glyph.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier
                .size(iconSizeDp)
                .clip(RoundedCornerShape(7.dp))
        )
        Spacer(modifier = Modifier.width(gapDp))
    } else if (reserveSpaceWhenNull) {
        Spacer(modifier = Modifier.width(iconSizeDp + gapDp))
    }
}

@Composable
private fun ChevronRightIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = size.minDimension * 0.14f
        val path = Path().apply {
            moveTo(size.width * 0.32f, size.height * 0.20f)
            lineTo(size.width * 0.68f, size.height * 0.50f)
            lineTo(size.width * 0.32f, size.height * 0.80f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun rememberMinuteTicker(): Long {
    val appContext = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(appContext, lifecycleOwner) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                now = System.currentTimeMillis()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                now = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            runCatching { appContext.unregisterReceiver(receiver) }
        }
    }
    return now
}
