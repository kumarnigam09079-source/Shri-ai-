package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults.SecondaryIndicator
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ChatSessionEntity
import com.example.data.local.QuickNoteEntity
import com.example.data.local.ReminderEntity
import com.example.ui.components.GlassCard
import com.example.ui.theme.ShriTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    sessions: List<ChatSessionEntity>,
    reminders: List<ReminderEntity>,
    quickNotes: List<QuickNoteEntity>,
    initialTab: Int = 0,
    onOpenSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onCreateReminder: (String, Long) -> Unit,
    onToggleReminder: (ReminderEntity) -> Unit,
    onDeleteReminder: (ReminderEntity) -> Unit,
    onAddNote: (String) -> Unit,
    onDeleteNote: (QuickNoteEntity) -> Unit
) {
    val hud = ShriTheme.hud
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddReminderDialog by remember { mutableStateOf(false) }
    var showAddNoteDialog by remember { mutableStateOf(false) }

    val filteredSessions = remember(sessions, searchQuery) {
        if (searchQuery.isBlank()) sessions
        else sessions.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.preview.contains(searchQuery, ignoreCase = true)
        }
    }

    if (showAddReminderDialog) {
        AddReminderDialog(
            onDismiss = { showAddReminderDialog = false },
            onAdd = { title, minutes ->
                showAddReminderDialog = false
                onCreateReminder(title, minutes)
            }
        )
    }

    if (showAddNoteDialog) {
        AddNoteDialog(
            onDismiss = { showAddNoteDialog = false },
            onAdd = { text ->
                showAddNoteDialog = false
                onAddNote(text)
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Text(
                text = "ACTIVITY LOGS",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
            )

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                contentColor = hud.cyanGlow,
                indicator = { tabPositions ->
                    SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                        color = hud.cyanGlow,
                        height = 3.dp
                    )
                }
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Chats (${sessions.size})") },
                    icon = { Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Reminders (${reminders.count { !it.isCompleted }})") },
                    icon = { Icon(Icons.Filled.Alarm, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Notes (${quickNotes.size})") },
                    icon = { Icon(Icons.Filled.EditNote, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (selectedTab == 0) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search conversations...", color = hud.subtleText) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = hud.cyanGlow) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = hud.cyanGlow,
                        unfocusedBorderColor = hud.glassBorder,
                        focusedContainerColor = hud.glassSurface,
                        unfocusedContainerColor = hud.glassSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (filteredSessions.isEmpty()) {
                    EmptyLogsState(
                        icon = Icons.Filled.ChatBubbleOutline,
                        title = "No saved conversations yet",
                        subtitle = "Start talking or chatting with SHRI AI and your history will appear here."
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(filteredSessions, key = { it.id }) { session ->
                            val dateStr = remember(session.updatedAt) {
                                SimpleDateFormat("dd MMM · hh:mm a", Locale.getDefault())
                                    .format(Date(session.updatedAt))
                            }
                            Surface(
                                onClick = { onOpenSession(session.id) },
                                shape = RoundedCornerShape(18.dp),
                                color = hud.glassSurface,
                                border = BorderStroke(1.dp, hud.glassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = session.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = session.preview,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = hud.subtleText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = dateStr,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = hud.cyanGlow
                                        )
                                    }
                                    IconButton(onClick = { onDeleteSession(session.id) }) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = stringResource(R.string.cd_delete_item),
                                            tint = hud.subtleText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (selectedTab == 1) {
                if (reminders.isEmpty()) {
                    EmptyLogsState(
                        icon = Icons.Filled.Alarm,
                        title = "No reminders scheduled",
                        subtitle = "Tap + below or tell SHRI AI \"Remind me in 5 minutes to drink water\"."
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(reminders, key = { it.id }) { reminder ->
                            val dueStr = remember(reminder.triggerAtMillis) {
                                SimpleDateFormat("dd MMM · hh:mm a", Locale.getDefault())
                                    .format(Date(reminder.triggerAtMillis))
                            }
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { onToggleReminder(reminder) }) {
                                        Icon(
                                            imageVector = if (reminder.isCompleted) {
                                                Icons.Filled.CheckCircle
                                            } else {
                                                Icons.Filled.RadioButtonUnchecked
                                            },
                                            contentDescription = "Toggle reminder completion",
                                            tint = if (reminder.isCompleted) hud.onlineDot else hud.cyanGlow
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = reminder.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            textDecoration = if (reminder.isCompleted) {
                                                TextDecoration.LineThrough
                                            } else null,
                                            color = if (reminder.isCompleted) {
                                                hud.subtleText
                                            } else {
                                                MaterialTheme.colorScheme.onBackground
                                            },
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Due: $dueStr",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = hud.cyanGlow
                                        )
                                    }
                                    IconButton(onClick = { onDeleteReminder(reminder) }) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = stringResource(R.string.cd_delete_item),
                                            tint = hud.subtleText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (quickNotes.isEmpty()) {
                    EmptyLogsState(
                        icon = Icons.Filled.EditNote,
                        title = "No offline notes saved",
                        subtitle = "Tap + below or say \"Note buy milk\" anytime—works 100% offline."
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(quickNotes, key = { it.id }) { note ->
                            val dateStr = remember(note.createdAt) {
                                SimpleDateFormat("dd MMM · hh:mm a", Locale.getDefault())
                                    .format(Date(note.createdAt))
                            }
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = note.content,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = dateStr,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = hud.cyanGlow
                                        )
                                    }
                                    IconButton(onClick = { onDeleteNote(note) }) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = stringResource(R.string.cd_delete_item),
                                            tint = hud.subtleText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedTab == 1 || selectedTab == 2) {
            FloatingActionButton(
                onClick = {
                    if (selectedTab == 1) showAddReminderDialog = true
                    else showAddNoteDialog = true
                },
                containerColor = hud.cyanGlow,
                contentColor = Color(0xFF030712),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 20.dp)
                    .testTag(if (selectedTab == 1) "add_reminder_fab" else "add_note_fab")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = if (selectedTab == 1) {
                        stringResource(R.string.cd_add_reminder)
                    } else {
                        "Add offline note"
                    }
                )
            }
        }
    }
}

@Composable
private fun AddNoteDialog(
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit
) {
    val hud = ShriTheme.hud
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Offline Note") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Note") },
                placeholder = { Text("Write something to remember offline...") },
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onAdd(text) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = hud.cyanGlow,
                    contentColor = Color(0xFF030712)
                )
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EmptyLogsState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    val hud = ShriTheme.hud
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = hud.cyanGlow.copy(alpha = 0.7f),
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = hud.subtleText,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
private fun AddReminderDialog(
    onDismiss: () -> Unit,
    onAdd: (String, Long) -> Unit
) {
    val hud = ShriTheme.hud
    var title by remember { mutableStateOf("") }
    var selectedMinutes by remember { mutableLongStateOf(5L) }
    val presets = listOf(1L to "1m", 5L to "5m", 15L to "15m", 30L to "30m", 60L to "1h")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Reminder") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Reminder message") },
                    placeholder = { Text("Drink water, call home...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text("Notify me in:", style = MaterialTheme.typography.labelMedium, color = hud.subtleText)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { (mins, label) ->
                        val active = selectedMinutes == mins
                        Surface(
                            onClick = { selectedMinutes = mins },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) hud.cyanGlow else Color.Transparent,
                            border = BorderStroke(1.dp, if (active) hud.cyanGlow else hud.glassBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) Color(0xFF030712) else MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(title.ifBlank { "SHRI AI Reminder" }, selectedMinutes) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = hud.cyanGlow,
                    contentColor = Color(0xFF030712)
                )
            ) {
                Text("Schedule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
