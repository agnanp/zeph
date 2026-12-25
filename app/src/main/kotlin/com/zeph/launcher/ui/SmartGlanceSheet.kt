package com.zeph.launcher.ui

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class BatterySnapshot(
    val percent: Int?,
    val isCharging: Boolean
)

/**
 * P1 Hidden Smart Glance Sheet:
 * Keeps the home screen completely widget-free by default; swiping right on home
 * (or tapping the clock) reveals this calm glance view with live time/date,
 * battery + charging bar, next alarm (matching 12h/24h format), and thumb-zone
 * vector media playback controls.
 */
@Composable
fun SmartGlanceSheet(
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val nowMillis = rememberMinuteTicker()
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    val timeText = remember(nowMillis, is24Hour) {
        val pattern = if (is24Hour) "HH:mm" else "h:mm a"
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(nowMillis))
    }
    val dateText = remember(nowMillis) {
        SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date(nowMillis))
    }
    val battery = rememberBatterySnapshot()
    val nextAlarm = remember(nowMillis, is24Hour, context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val triggerTime = runCatching { am?.nextAlarmClock?.triggerTime }.getOrNull()
        triggerTime?.let {
            val pattern = if (is24Hour) "EEE, HH:mm" else "EEE, h:mm a"
            SimpleDateFormat(pattern, Locale.getDefault()).format(Date(it))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp, vertical = 16.dp)
            .testTag("smart_glance_sheet")
    ) {
        // Minimal top-right dismiss action (48dp touch target, no eyebrow kicker)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 14.dp)
                    .testTag("glance_close_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Done",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Hero live clock + date with tabular numerals
        Text(
            text = timeText,
            style = MaterialTheme.typography.displayLarge.copy(
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = dateText,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(28.dp))

        // Balanced 2-column scannable status strip: Battery + Next Alarm
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(androidx.compose.foundation.layout.IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlanceStatTile(
                label = if (battery.isCharging) "CHARGING" else "BATTERY",
                value = battery.percent?.let { "$it%" } ?: "—",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                footer = {
                    if (battery.percent != null) {
                        val fraction = (battery.percent / 100f).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        if (battery.percent <= 15 && !battery.isCharging) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        }
                                    )
                            )
                        }
                    }
                }
            )

            GlanceStatTile(
                label = "NEXT ALARM",
                value = nextAlarm ?: "Off",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }

        // Calm breathing space pushing interactive Media Playback into the lower thumb zone
        Spacer(modifier = Modifier.weight(1f))

        // Thumb-Zone Media Playback surface with authored vector transport icons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(24.dp)
                )
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Text(
                text = "MEDIA PLAYBACK",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MediaTransportButton(
                    description = "Previous track",
                    isPrimary = false,
                    modifier = Modifier.weight(1f),
                    onClick = { dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
                ) { tint ->
                    PreviousTrackIcon(color = tint, modifier = Modifier.size(20.dp))
                }

                MediaTransportButton(
                    description = "Play or pause",
                    isPrimary = true,
                    modifier = Modifier.weight(1.45f),
                    onClick = { dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
                ) { tint ->
                    PlayPauseIcon(color = tint, modifier = Modifier.size(22.dp))
                }

                MediaTransportButton(
                    description = "Next track",
                    isPrimary = false,
                    modifier = Modifier.weight(1f),
                    onClick = { dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT) }
                ) { tint ->
                    NextTrackIcon(color = tint, modifier = Modifier.size(20.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun GlanceStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                shape = RoundedCornerShape(20.dp)
            )
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        footer?.invoke()
    }
}

@Composable
private fun MediaTransportButton(
    description: String,
    isPrimary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit
) {
    val containerColor = if (isPrimary) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isPrimary) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onBackground
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        icon(contentColor)
    }
}

@Composable
private fun PreviousTrackIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val barWidth = size.width * 0.14f
        drawRect(
            color = color,
            topLeft = Offset(size.width * 0.14f, size.height * 0.18f),
            size = androidx.compose.ui.geometry.Size(barWidth, size.height * 0.64f)
        )
        val triangle = Path().apply {
            moveTo(size.width * 0.34f, size.height * 0.50f)
            lineTo(size.width * 0.86f, size.height * 0.18f)
            lineTo(size.width * 0.86f, size.height * 0.82f)
            close()
        }
        drawPath(path = triangle, color = color)
    }
}

@Composable
private fun NextTrackIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val barWidth = size.width * 0.14f
        val triangle = Path().apply {
            moveTo(size.width * 0.66f, size.height * 0.50f)
            lineTo(size.width * 0.14f, size.height * 0.18f)
            lineTo(size.width * 0.14f, size.height * 0.82f)
            close()
        }
        drawPath(path = triangle, color = color)
        drawRect(
            color = color,
            topLeft = Offset(size.width * 0.72f, size.height * 0.18f),
            size = androidx.compose.ui.geometry.Size(barWidth, size.height * 0.64f)
        )
    }
}

@Composable
private fun PlayPauseIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        // Left play triangle
        val play = Path().apply {
            moveTo(size.width * 0.08f, size.height * 0.20f)
            lineTo(size.width * 0.50f, size.height * 0.50f)
            lineTo(size.width * 0.08f, size.height * 0.80f)
            close()
        }
        drawPath(path = play, color = color)
        // Right pause bars
        val barW = size.width * 0.12f
        drawRect(
            color = color,
            topLeft = Offset(size.width * 0.60f, size.height * 0.22f),
            size = androidx.compose.ui.geometry.Size(barW, size.height * 0.56f)
        )
        drawRect(
            color = color,
            topLeft = Offset(size.width * 0.80f, size.height * 0.22f),
            size = androidx.compose.ui.geometry.Size(barW, size.height * 0.56f)
        )
    }
}

@Composable
private fun rememberBatterySnapshot(): BatterySnapshot {
    val appContext = LocalContext.current.applicationContext
    var snapshot by remember { mutableStateOf(readBatterySnapshot(appContext, null)) }

    androidx.compose.runtime.DisposableEffect(appContext) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                snapshot = readBatterySnapshot(appContext, intent)
            }
        }
        val sticky = runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                appContext,
                receiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.getOrNull()
        if (sticky != null) {
            snapshot = readBatterySnapshot(appContext, sticky)
        }
        onDispose {
            runCatching { appContext.unregisterReceiver(receiver) }
        }
    }
    return snapshot
}

private fun readBatterySnapshot(context: Context, batteryIntent: Intent?): BatterySnapshot {
    val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    val intent = batteryIntent ?: runCatching {
        context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    val percent = if (level >= 0 && scale > 0) {
        ((level * 100) / scale).coerceIn(0, 100)
    } else {
        bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
    }
    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    return BatterySnapshot(percent = percent, isCharging = isCharging)
}

private fun dispatchMediaKey(context: Context, keyCode: Int) {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    val eventTime = SystemClock.uptimeMillis()
    runCatching {
        audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
    }
}
