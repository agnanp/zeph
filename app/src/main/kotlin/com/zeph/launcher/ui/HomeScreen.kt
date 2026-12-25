package com.zeph.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeph.launcher.data.AppInfo
import com.zeph.launcher.data.DisplayApp
import com.zeph.launcher.data.VisualMode
import com.zeph.launcher.ui.gestures.OneUiSafeGestures
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    onOpenGlance: () -> Unit,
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
        androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.42f)
    } else {
        MaterialTheme.colorScheme.background
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    color = homeBackground,
                    blendMode = androidx.compose.ui.graphics.BlendMode.Src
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

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed > maxPointers) maxPointers = pressed
                        val primary = event.changes.firstOrNull { it.id == firstDown.id }
                        if (primary != null) {
                            lastX = primary.position.x
                            lastY = primary.position.y
                        }
                        if (pressed == 0) break
                    }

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
                        OneUiSafeGestures.HomeSwipeDirection.RIGHT -> onOpenGlance()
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
            // Minimalist Clock / Date Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .clickable(onClick = onOpenGlance)
                    .testTag("home_clock_header")
            ) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = dateText.uppercase(Locale.getDefault()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Calm negative space in middle — double tap to lock screen (rootless via Accessibility)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { onDoubleTapLock() }
                        )
                    }
                    .testTag("home_empty_space")
            )

            // Thumb-Zone Pinned Favorites (Lower half of 6.7-inch display)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pinned_apps_list"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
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

            Spacer(modifier = Modifier.height(24.dp))

            // Thumb-zone minimal action bar: Instant Search trigger + Settings trigger
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable(onClick = onOpenDrawer)
                        .padding(horizontal = 18.dp, vertical = 13.dp)
                        .testTag("home_search_trigger")
                ) {
                    Text(
                        text = "Search apps...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable(onClick = onOpenSettings)
                        .padding(horizontal = 16.dp, vertical = 13.dp)
                        .semantics { contentDescription = "Settings" }
                        .testTag("home_settings_trigger")
                ) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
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
    val glyphSizePx = remember(density) { with(density) { 24.dp.roundToPx() } }
    var dragAccumulator by remember(app.key) { mutableFloatStateOf(0f) }
    val swipeThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .pointerInput(app.key) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccumulator = 0f },
                    onDragEnd = {
                        if (dragAccumulator >= swipeThresholdPx) {
                            onSwipeRight()
                        }
                        dragAccumulator = 0f
                    },
                    onDragCancel = { dragAccumulator = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        if (dragAmount > 0f) {
                            dragAccumulator += dragAmount
                        }
                    }
                )
            }
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag("pinned_app_${app.info.packageName}")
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
                    reserveSpaceWhenNull = false
                )
            }

            Text(
                text = app.displayName,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (app.swipeRightTarget != null) {
                Text(
                    text = "→",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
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
                    start = if (visualMode != VisualMode.TYPOGRAPHIC) 38.dp else 0.dp,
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
    reserveSpaceWhenNull: Boolean
) {
    val monochrome = visualMode == VisualMode.MINIMAL_GLYPH
    val glyph by androidx.compose.runtime.produceState(
        initialValue = getCachedGlyphBitmap(app.info, glyphSizePx, monochrome),
        key1 = app.key,
        key2 = glyphSizePx,
        key3 = Pair(iconCacheVersion, monochrome)
    ) {
        if (value == null) {
            value = loadGlyphBitmap(app.info, glyphSizePx, monochrome)
        }
    }
    if (glyph != null) {
        Image(
            bitmap = glyph!!.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(6.dp))
        )
        Spacer(modifier = Modifier.width(14.dp))
    } else if (reserveSpaceWhenNull) {
        Spacer(modifier = Modifier.width(38.dp))
    }
}

@Composable
internal fun rememberMinuteTicker(): Long {
    val appContext = LocalContext.current.applicationContext
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(appContext) {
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
        androidx.core.content.ContextCompat.registerReceiver(
            appContext,
            receiver,
            filter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            runCatching { appContext.unregisterReceiver(receiver) }
        }
    }
    return now
}
