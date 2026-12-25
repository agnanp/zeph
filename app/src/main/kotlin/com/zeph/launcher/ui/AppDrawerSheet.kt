package com.zeph.launcher.ui

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeph.launcher.data.AppInfo
import com.zeph.launcher.data.DisplayApp
import com.zeph.launcher.data.LauncherConstants
import com.zeph.launcher.data.VisualMode
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppDrawerSheet(
    apps: List<DisplayApp>,
    searchQuery: String,
    visualMode: VisualMode,
    iconCacheVersion: Int,
    autoLaunchEnabled: Boolean,
    getCachedGlyphBitmap: (AppInfo, Int) -> Bitmap?,
    loadGlyphBitmap: suspend (AppInfo, Int) -> Bitmap?,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onAppClick: (DisplayApp) -> Unit,
    onAppLongClick: (DisplayApp) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val glyphSizePx = remember(density) { with(density) { 20.dp.roundToPx() } }

    // Android 17 instant keyboard-first navigation: focus search and raise IME immediately
    LaunchedEffect(Unit) {
        runCatching {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val indexPositions = remember(apps) {
        val map = LinkedHashMap<Char, Int>()
        apps.forEachIndexed { idx, app ->
            val first = app.displayName.trim().firstOrNull()?.uppercaseChar() ?: '#'
            val key = if (first in 'A'..'Z') first else '#'
            map.putIfAbsent(key, idx)
        }
        map
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .testTag("app_drawer_sheet")
    ) {
        // Top header + instant fuzzy search bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = if (autoLaunchEnabled) "Type to auto-launch..." else "Search apps...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = if (searchQuery.isNotEmpty()) "Clear" else "Close",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        if (searchQuery.isNotEmpty()) {
                            onQueryChange("")
                        } else {
                            keyboardController?.hide()
                            onClose()
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 10.dp)
                    .testTag("drawer_close_or_clear")
            )
        }

        // Main A–Z list + edge-safe right-side fast index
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
                        end = (LauncherConstants.EDGE_DEAD_ZONE_DP + 32f).dp,
                        top = 4.dp,
                        bottom = 28.dp
                    )
                ) {
                    items(
                        items = apps,
                        key = { it.key }
                    ) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .combinedClickable(
                                    onClick = { onAppClick(app) },
                                    onLongClick = { onAppLongClick(app) }
                                )
                                .padding(vertical = 12.dp, horizontal = 4.dp)
                                .testTag("drawer_app_${app.info.packageName}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (visualMode == VisualMode.MINIMAL_GLYPH) {
                                val glyph by androidx.compose.runtime.produceState(
                                    initialValue = getCachedGlyphBitmap(app.info, glyphSizePx),
                                    key1 = app.key,
                                    key2 = glyphSizePx,
                                    key3 = iconCacheVersion
                                ) {
                                    if (value == null) {
                                        value = loadGlyphBitmap(app.info, glyphSizePx)
                                    }
                                }
                                if (glyph != null) {
                                    Image(
                                        bitmap = glyph!!.asImageBitmap(),
                                        contentDescription = null,
                                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant),
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                }
                            }

                            Text(
                                text = app.displayName,
                                style = MaterialTheme.typography.titleLarge,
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
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }

                // Fast A–Z index inset past the 24dp One UI right-edge dead zone
                if (searchQuery.isBlank() && indexPositions.size > 3) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = LauncherConstants.EDGE_DEAD_ZONE_DP.dp)
                            .fillMaxHeight()
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        indexPositions.forEach { (letter, index) ->
                            Text(
                                text = letter.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clickable {
                                        coroutineScope.launch { listState.scrollToItem(index) }
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
