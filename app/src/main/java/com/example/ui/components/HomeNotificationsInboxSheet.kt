package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.calendar.CalendarItem
import com.example.data.db.ScheduleType
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.LocalDexColors
import com.example.ui.theme.homeRedesignPalette
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationInboxSheet(
    calendarAllItems: List<CalendarItem>,
    onDismiss: () -> Unit,
    onNavigateTo: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = homeRedesignPalette(LocalDexColors.current.isDark)
    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    val registryOwner = LocalActivityResultRegistryOwner.current
    val permissionLauncher = if (registryOwner != null) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notificationsEnabled = granted || NotificationManagerCompat.from(context).areNotificationsEnabled()
            if (!notificationsEnabled) {
                com.example.ui.screens.openAppNotificationSettings(context)
            }
        }
    } else null

    val reminderItems = remember(calendarAllItems) {
        val now = System.currentTimeMillis()
        calendarAllItems
            .filter { !it.isCompleted && (it.reminderOffsetMinutes != null || it.startAt >= now - 3_600_000L) }
            .sortedBy { it.startAt }
            .take(15)
    }

    val dateTimeFormat = remember { SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.divider)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.notifications_inbox_title),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.primaryText
                )
                Text(
                    text = stringResource(R.string.notifications_inbox_subtitle),
                    fontSize = 13.sp,
                    color = palette.secondaryText
                )
            }

            if (!notificationsEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.secondarySurface)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsOff,
                        contentDescription = null,
                        tint = palette.secondaryText,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.notifications_os_disabled),
                        fontSize = 13.sp,
                        color = palette.primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            com.example.ui.screens.requestOrOpenNotificationPermission(
                                context = context,
                                permissionLauncher = permissionLauncher?.let { it::launch }
                            )
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.notifications_open_settings),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primaryText
                        )
                    }
                }
            }

            if (reminderItems.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.secondarySurface)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(palette.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Notifications,
                            contentDescription = null,
                            tint = palette.secondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.notifications_inbox_empty),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primaryText
                        )
                        Text(
                            text = stringResource(R.string.notifications_inbox_empty_sub),
                            fontSize = 13.sp,
                            color = palette.secondaryText
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.secondarySurface)
                ) {
                    items(reminderItems, key = { it.id }) { item ->
                        val offsetText = formatReminderOffsetShort(item.reminderOffsetMinutes)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDismiss()
                                    onNavigateTo(NavRoutes.scheduleDetailRoute(item.id))
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(palette.surface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (item.reminderOffsetMinutes != null) Icons.Default.NotificationsActive else Icons.Outlined.Notifications,
                                    contentDescription = null,
                                    tint = if (item.reminderOffsetMinutes != null) palette.positiveAccent else palette.secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = buildString {
                                    append(dateTimeFormat.format(Date(item.startAt)))
                                    if (offsetText != null) {
                                        append(" · ")
                                        append(offsetText)
                                    }
                                }
                                Text(
                                    text = subtitle,
                                    fontSize = 12.sp,
                                    color = palette.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = palette.secondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (item != reminderItems.last()) {
                            HorizontalDivider(
                                color = palette.divider,
                                thickness = 1.dp,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.primaryAction)
                        .testTag("inbox_new_reminder_button")
                        .clickable {
                            onDismiss()
                            onNavigateTo(NavRoutes.createScheduleRoute(type = ScheduleType.REMINDER))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = palette.onPrimaryAction,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.notifications_add_reminder),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.onPrimaryAction
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.tertiarySurface)
                        .testTag("inbox_open_calendar_button")
                        .clickable {
                            onDismiss()
                            onNavigateTo(NavRoutes.CALENDAR)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.notifications_view_calendar),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickReminderOffsetSheet(
    scheduleTitle: String,
    currentOffsetMinutes: Int?,
    onSelectOffset: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val palette = homeRedesignPalette(LocalDexColors.current.isDark)
    var pendingOffset by remember { mutableStateOf<Int?>(null) }

    val registryOwner = LocalActivityResultRegistryOwner.current
    val notificationPermissionLauncher = if (registryOwner != null) {
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { _ ->
            pendingOffset?.let { offset ->
                onSelectOffset(offset)
                pendingOffset = null
                onDismiss()
            }
        }
    } else null

    val reminderOptions = listOf(
        null to stringResource(R.string.reminder_offset_none),
        0 to stringResource(R.string.reminder_offset_at_time),
        5 to stringResource(R.string.reminder_offset_5m),
        15 to stringResource(R.string.reminder_offset_15m),
        30 to stringResource(R.string.reminder_offset_30m),
        60 to stringResource(R.string.reminder_offset_1h),
        1440 to stringResource(R.string.reminder_offset_1d)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.divider)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.reminder_label),
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = palette.primaryText
            )
            Text(
                text = scheduleTitle,
                fontSize = 13.sp,
                color = palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 6.dp)
            )

            reminderOptions.forEach { (offset, label) ->
                val isSelected = currentOffsetMinutes == offset
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) palette.secondarySurface else palette.surface)
                        .clickable {
                            if (offset != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                if (notificationPermissionLauncher != null) {
                                    pendingOffset = offset
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onSelectOffset(offset)
                                    com.example.ui.screens.requestOrOpenNotificationPermission(context)
                                    onDismiss()
                                }
                            } else {
                                onSelectOffset(offset)
                                onDismiss()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = label,
                        fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = palette.primaryText
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = palette.positiveAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun formatReminderOffsetShort(offsetMinutes: Int?): String? {
    return when (offsetMinutes) {
        null -> null
        0 -> stringResource(R.string.reminder_offset_at_time)
        5 -> "5m"
        15 -> "15m"
        30 -> "30m"
        60 -> "1h"
        1440 -> "1d"
        else -> "${offsetMinutes}m"
    }
}
