package com.zeph.launcher.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeph.launcher.data.AppInfo
import com.zeph.launcher.data.DisplayApp
import com.zeph.launcher.data.LauncherConstants
import com.zeph.launcher.data.VisualMode
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal sealed interface DrawerRow {
    val stableKey: String

    data class SectionHeader(val letter: Char, val isFirst: Boolean) : DrawerRow {
        override val stableKey: String = "header_$letter"
    }

    data class AppRow(val app: DisplayApp) : DrawerRow {
        override val stableKey: String = app.key
    }
}

internal fun sectionLetterFor(name: String): Char {
    val first = name.trim().firstOrNull()?.uppercaseChar() ?: '#'
    return if (first in 'A'..'Z') first else '#'
}

internal fun buildDrawerRows(
    apps: List<DisplayApp>,
    showSections: Boolean
): List<DrawerRow> {
    if (!showSections) {
        return apps.map { DrawerRow.AppRow(it) }
    }
    val grouped = apps.groupBy { sectionLetterFor(it.displayName) }
    val sortedLetters = grouped.keys.sortedWith(
        compareBy<Char> { if (it == '#') 1 else 0 }.thenBy { it }
    )
    return buildList(apps.size + sortedLetters.size) {
        sortedLetters.forEachIndexed { idx, letter ->
            add(DrawerRow.SectionHeader(letter = letter, isFirst = idx == 0))
            val sectionApps = grouped.getValue(letter)
                .sortedBy { it.displayName.trim().lowercase() }
            for (app in sectionApps) {
                add(DrawerRow.AppRow(app))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppDrawerSheet(
    apps: List<DisplayApp>,
    searchQuery: String,
    visualMode: VisualMode,
    drawerBackgroundMode: com.zeph.launcher.data.DrawerBackgroundMode,
    drawerCustomColorArgb: Long,
    iconCacheVersion: Int,
    autoLaunchEnabled: Boolean,
    getCachedGlyphBitmap: (AppInfo, Int, Boolean) -> Bitmap?,
    loadGlyphBitmap: suspend (AppInfo, Int, Boolean) -> Bitmap?,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onMaybeAutoLaunch: () -> Unit,
    onAppClick: (DisplayApp) -> Unit,
    onAppLongClick: (DisplayApp) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val glyphSizePx = remember(density) { with(density) { 24.dp.roundToPx() } }
    val latestOnMaybeAutoLaunch by rememberUpdatedState(onMaybeAutoLaunch)

    // Android 17 instant keyboard-first navigation: focus search and raise IME immediately
    LaunchedEffect(Unit) {
        runCatching {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    LaunchedEffect(searchQuery, apps.size, autoLaunchEnabled) {
        latestOnMaybeAutoLaunch()
    }

    val showSections = searchQuery.isBlank()
    val drawerRows = remember(apps, showSections) {
        buildDrawerRows(apps, showSections)
    }

    val indexEntries = remember(drawerRows, showSections) {
        if (!showSections) {
            emptyList()
        } else {
            drawerRows.mapIndexedNotNull { idx, row ->
                (row as? DrawerRow.SectionHeader)?.let { it.letter to idx }
            }
        }
    }

    var activeScrubLetter by remember { mutableStateOf<Char?>(null) }

    val colorScheme = MaterialTheme.colorScheme
    val activeBrush = remember(drawerBackgroundMode, colorScheme, drawerCustomColorArgb) {
        when (drawerBackgroundMode) {
            com.zeph.launcher.data.DrawerBackgroundMode.WALLPAPER_GRADIENT -> {
                val topTint = Color(
                    red = (colorScheme.primaryContainer.red * 0.42f + 0.03f).coerceIn(0f, 1f),
                    green = (colorScheme.primaryContainer.green * 0.42f + 0.03f).coerceIn(0f, 1f),
                    blue = (colorScheme.primaryContainer.blue * 0.42f + 0.04f).coerceIn(0f, 1f),
                    alpha = 1f
                )
                val midTint = Color(
                    red = (colorScheme.secondaryContainer.red * 0.22f + 0.02f).coerceIn(0f, 1f),
                    green = (colorScheme.secondaryContainer.green * 0.22f + 0.02f).coerceIn(0f, 1f),
                    blue = (colorScheme.secondaryContainer.blue * 0.22f + 0.03f).coerceIn(0f, 1f),
                    alpha = 1f
                )
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(topTint, midTint, Color(0xFF040406))
                )
            }
            com.zeph.launcher.data.DrawerBackgroundMode.CUSTOM_COLOR -> {
                val base = Color(0xFF000000L or (drawerCustomColorArgb and 0x00FFFFFFL))
                val deeper = Color(
                    red = base.red * 0.55f,
                    green = base.green * 0.55f,
                    blue = base.blue * 0.55f,
                    alpha = 1f
                )
                androidx.compose.ui.graphics.Brush.verticalGradient(colors = listOf(base, deeper))
            }
            com.zeph.launcher.data.DrawerBackgroundMode.WALLPAPER,
            com.zeph.launcher.data.DrawerBackgroundMode.SOLID_BLACK -> null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                when {
                    activeBrush != null -> drawRect(
                        brush = activeBrush,
                        blendMode = androidx.compose.ui.graphics.BlendMode.Src
                    )
                    drawerBackgroundMode == com.zeph.launcher.data.DrawerBackgroundMode.WALLPAPER -> drawRect(
                        color = Color.Black.copy(alpha = 0.68f),
                        blendMode = androidx.compose.ui.graphics.BlendMode.Src
                    )
                    else -> drawRect(
                        color = colorScheme.background,
                        blendMode = androidx.compose.ui.graphics.BlendMode.Src
                    )
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .testTag("app_drawer_sheet")
    ) {
        // Top instant fuzzy search bar with crisp vector icon and 48dp touch targets
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SearchGlyphIcon(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = if (autoLaunchEnabled) "Search or auto-launch..." else "Search apps...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onBackground
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onSubmitSearch() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag("drawer_search_input")
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            if (searchQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { onQueryChange("") }
                        .padding(horizontal = 12.dp)
                        .testTag("drawer_close_or_clear"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                            shape = CircleShape
                        )
                        .clickable {
                            keyboardController?.hide()
                            onOpenSettings()
                        }
                        .semantics { contentDescription = "Settings" }
                        .testTag("drawer_settings_trigger"),
                    contentAlignment = Alignment.Center
                ) {
                    SettingsGearIcon(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Main A–Z list + thumb-scrubbable edge-safe right rail
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (apps.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (searchQuery.isBlank()) "No apps found" else "No match for \"$searchQuery\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("drawer_empty_state")
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("drawer_app_list"),
                    contentPadding = PaddingValues(
                        start = 24.dp,
                        end = (LauncherConstants.EDGE_DEAD_ZONE_DP + 34f).dp,
                        top = 4.dp,
                        bottom = 36.dp
                    )
                ) {
                    items(
                        items = drawerRows,
                        key = { it.stableKey },
                        contentType = { row ->
                            when (row) {
                                is DrawerRow.SectionHeader -> "header"
                                is DrawerRow.AppRow -> "app"
                            }
                        }
                    ) { row ->
                        when (row) {
                            is DrawerRow.SectionHeader -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            top = if (row.isFirst) 6.dp else 18.dp,
                                            bottom = 4.dp
                                        )
                                ) {
                                    if (!row.isFirst) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                            modifier = Modifier.padding(bottom = 12.dp)
                                        )
                                    }
                                    Text(
                                        text = row.letter.toString(),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                    )
                                }
                            }

                            is DrawerRow.AppRow -> {
                                val app = row.app
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .combinedClickable(
                                            onClick = { onAppClick(app) },
                                            onLongClick = { onAppLongClick(app) }
                                        )
                                        .padding(vertical = 10.dp, horizontal = 4.dp)
                                        .testTag("drawer_app_${app.info.packageName}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (visualMode != VisualMode.TYPOGRAPHIC) {
                                        AppIconGlyph(
                                            app = app,
                                            visualMode = visualMode,
                                            iconCacheVersion = iconCacheVersion,
                                            glyphSizePx = glyphSizePx,
                                            getCachedGlyphBitmap = getCachedGlyphBitmap,
                                            loadGlyphBitmap = loadGlyphBitmap,
                                            reserveSpaceWhenNull = true
                                        )
                                    }

                                    Text(
                                        text = app.displayName,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Normal
                                        ),
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )

                                    if (app.info.isWorkProfile) {
                                        Text(
                                            text = "WORK",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(start = 8.dp)
                                        )
                                    }
                                    if (app.isPinned) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 8.dp)
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Thumb-scrubbable A–Z index inset strictly past the 24dp One UI right-edge dead zone
                if (showSections && indexEntries.size > 3) {
                    val currentEntries by rememberUpdatedState(indexEntries)
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = LauncherConstants.EDGE_DEAD_ZONE_DP.dp)
                            .fillMaxHeight()
                            .padding(vertical = 12.dp)
                            .pointerInput(Unit) {
                                try {
                                    detectVerticalDragGestures(
                                        onDragStart = { offset ->
                                            val entries = currentEntries
                                            if (entries.isEmpty()) return@detectVerticalDragGestures
                                            val heightPx = size.height.coerceAtLeast(1)
                                            val idx = ((offset.y / heightPx) * entries.size)
                                                .toInt()
                                                .coerceIn(0, entries.lastIndex)
                                            val (letter, listIndex) = entries[idx]
                                            activeScrubLetter = letter
                                            coroutineScope.launch { listState.scrollToItem(listIndex) }
                                        },
                                        onDragEnd = { activeScrubLetter = null },
                                        onDragCancel = { activeScrubLetter = null },
                                        onVerticalDrag = { change, _ ->
                                            change.consume()
                                            val entries = currentEntries
                                            if (entries.isEmpty()) return@detectVerticalDragGestures
                                            val heightPx = size.height.coerceAtLeast(1)
                                            val idx = ((change.position.y / heightPx) * entries.size)
                                                .toInt()
                                                .coerceIn(0, entries.lastIndex)
                                            val (letter, listIndex) = entries[idx]
                                            if (activeScrubLetter != letter) {
                                                activeScrubLetter = letter
                                                coroutineScope.launch { listState.scrollToItem(listIndex) }
                                            }
                                        }
                                    )
                                } finally {
                                    activeScrubLetter = null
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        indexEntries.forEach { (letter, listIndex) ->
                            val isSelected = activeScrubLetter == letter
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        coroutineScope.launch { listState.scrollToItem(listIndex) }
                                    }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = letter.toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                    }
                                )
                            }
                        }
                    }
                }

                // Floating letter bubble while thumb-scrubbing the A–Z rail
                if (showSections) {
                    activeScrubLetter?.let { letter ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = (LauncherConstants.EDGE_DEAD_ZONE_DP + 44f).dp)
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = letter.toString(),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchGlyphIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.13f
        val radius = size.minDimension * 0.34f
        val center = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(
            color = color,
            radius = radius,
            center = center,
            style = Stroke(width = strokeWidth)
        )
        drawLine(
            color = color,
            start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f),
            end = Offset(size.width * 0.90f, size.height * 0.90f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun SettingsGearIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val stroke = size.minDimension * 0.10f
        val innerRadius = size.minDimension * 0.17f
        val ringRadius = size.minDimension * 0.33f
        val toothOuter = size.minDimension * 0.45f

        drawCircle(
            color = color,
            radius = innerRadius,
            center = center,
            style = Stroke(width = stroke)
        )
        drawCircle(
            color = color,
            radius = ringRadius,
            center = center,
            style = Stroke(width = stroke)
        )
        for (i in 0 until 8) {
            val angle = (i * 45.0) * PI / 180.0
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            drawLine(
                color = color,
                start = Offset(center.x + ringRadius * cosA, center.y + ringRadius * sinA),
                end = Offset(center.x + toothOuter * cosA, center.y + toothOuter * sinA),
                strokeWidth = stroke * 1.15f,
                cap = StrokeCap.Round
            )
        }
    }
}
