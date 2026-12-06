package app.stop

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import app.stop.data.*
import app.stop.service.session.SessionClock
import app.stop.ui.StopViewModel
import com.google.common.util.concurrent.MoreExecutors
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import java.text.DateFormat
import java.util.Date

private val Ink = Color(0xFF202521)
private val Muted = Color(0xFF707A72)
private val Paper = Color(0xFFF6F5F0)
private val Green = Color(0xFF506B59)
private val Pale = Color(0xFFE8EDE6)

private data class LaunchableApp(val packageName: String, val label: String)

private fun launchableApps(context: Context): List<LaunchableApp> = runCatching {
    val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
    launcherApps.getActivityList(null, Process.myUserHandle())
        .map { LaunchableApp(it.applicationInfo.packageName, it.label?.toString() ?: it.applicationInfo.packageName) }
        .distinctBy { it.packageName }
        .filterNot { isExemptPackage(it.packageName, context.packageName) }
        .sortedBy { it.label.lowercase(Locale.getDefault()) }
}.getOrDefault(emptyList())

private fun isExemptPackage(name: String, ownPackage: String): Boolean {
    if (name == ownPackage || name == "android") return true
    val lower = name.lowercase()
    return lower.startsWith("com.android.systemui") || lower.contains("settings") || lower.contains("permissioncontroller") ||
        lower.contains("packageinstaller") || lower.contains("emergency") || lower.contains("telecom") ||
        lower.contains("incallui") || lower.contains("dialer") || lower.contains("phone")
}

private fun accessibilityServiceEnabled(context: Context): Boolean = runCatching {
    val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any { info ->
        val service = info.resolveInfo.serviceInfo
        service.packageName == context.packageName && service.name == "app.stop.service.accessibility.AppDetectionService"
    }
}.getOrDefault(false)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = StopRepository(StopDatabase.get(this).stopDao())
        setContent {
            val model: StopViewModel = viewModel(factory = StopViewModel.factory(repository))
            MaterialTheme(colorScheme = lightColorScheme(primary = Green, onPrimary = Color.White, background = Paper, surface = Color.White, onSurface = Ink, secondary = Muted)) {
                StopApp(model, openIntervention = intent.getBooleanExtra(EXTRA_OPEN_BLOCK_INTERVENTION, false)) { intent -> runCatching { startActivity(intent) } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_BLOCK_INTERVENTION, false)) recreate()
    }

    companion object { const val EXTRA_OPEN_BLOCK_INTERVENTION = "app.stop.OPEN_BLOCK_INTERVENTION" }
}

@Composable
private fun StopApp(model: StopViewModel, openIntervention: Boolean, open: (Intent) -> Unit) {
    val context = LocalContext.current
    val habits by model.habits.collectAsState()
    val whys by model.motivations.collectAsState()
    val activities by model.alternatives.collectAsState()
    val completed by model.completed.collectAsState()
    val supporters by model.supporters.collectAsState()
    val history by model.history.collectAsState()
    val resetMedia by model.resetMedia.collectAsState()
    val collections by model.collections.collectAsState()
    val selectedApps by model.selectedBlockedApps.collectAsState()
    val activeSession by model.activeSession.collectAsState()
    val sessionReflections by model.sessionReflections.collectAsState()
    val activeHabits = habits.filter { it.enabled }
    var installedApps by remember { mutableStateOf<List<LaunchableApp>>(emptyList()) }
    var installedAppsLoaded by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(if (openIntervention) "Today" else "Today") }
    var selectedHabit by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var editingHabit by remember { mutableStateOf<HabitEntity?>(null) }
    var intervention by remember { mutableStateOf(openIntervention) }
    var attempt by remember { mutableIntStateOf(if (openIntervention) 1 else 0) }
    var blockingEnabled by remember { mutableStateOf(accessibilityServiceEnabled(context)) }
    LaunchedEffect(context) {
        installedApps = withContext(Dispatchers.IO) { launchableApps(context) }
        installedAppsLoaded = true
    }
    LaunchedEffect(tab) { if (tab == "Block") while (true) { blockingEnabled = accessibilityServiceEnabled(context); delay(1_000) } }
    val habitName = activeHabits.firstOrNull { it.id == selectedHabit }?.name ?: activeHabits.firstOrNull()?.name
    val currentStage = if (attempt >= 5) "FUTURE_SELF" else if (attempt >= 3) "REFLECTIVE" else "GENTLE"
    val activeHabitId = activeHabits.firstOrNull { it.id == selectedHabit }?.id ?: activeHabits.firstOrNull()?.id
    val currentWhy = whys.firstOrNull { it.stage == currentStage && it.habitId == activeHabitId }
        ?: whys.firstOrNull { it.stage == currentStage && it.habitId == null }
        ?: whys.firstOrNull { it.stage == currentStage }
        ?: whys.firstOrNull { it.habitId == null }
    val suggested = activities.filter { it.enabled && it.completedAt == null }.let { list ->
        val enjoyed = list.filter { it.category == "ENJOYMENT" || it.category == "QUICK_ACTIVITY" }
        if (attempt % 2 == 0 && enjoyed.isNotEmpty()) enjoyed else list
    }.take(3)

    Scaffold(containerColor = Paper, bottomBar = {
        NavigationBar(containerColor = Paper) {
            listOf("Today", "Block", "My Why", "Reset", "Redirect", "Connect").forEach { item ->
                NavigationBarItem(selected = tab == item, onClick = { tab = item }, icon = { Text(when(item) { "Today" -> "○"; "Block" -> "◉"; "My Why" -> "♡"; "Reset" -> "♫"; "Redirect" -> "↗"; else -> "⌁" }, fontSize = 19.sp) }, label = { Text(item, maxLines = 1) })
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 22.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(painter = painterResource(R.drawable.ic_launcher_foreground), contentDescription = "STOP icon", modifier = Modifier.size(30.dp))
                    Text("STOP", color = Green, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, fontSize = 13.sp)
                }
                Text("Private · On this device", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            if (intervention) {
                InterventionScreen(habitName, attempt, currentWhy?.text, suggested, supporters,
                    onChooseHabit = { dialog = "habit" }, onFinish = { intervention = false }, onComplete = model::complete,
                    onSupport = { supporter, channel ->
                        val intent = if (channel == "Call") Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(supporter.phone)}"))
                        else Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(supporter.phone)}")).putExtra("sms_body", supporter.message)
                        model.recordSupport(supporter.name, channel)
                        open(intent)
                    })
            } else when (tab) {
                "Today" -> TodayScreen(activeHabits, selectedHabit, habitName, activities.size, whys.size, supporters.size,
                    onSelectHabit = { selectedHabit = it }, onCheckIn = { attempt++; intervention = true },
                    onManage = { dialog = it }, onAdd = { dialog = it }, onManageCategories = { dialog = "categories" })
                "Block" -> BlockScreen(
                    apps = installedApps, appsLoading = !installedAppsLoaded, selected = selectedApps, habits = activeHabits, reflectionCategories = habits,
                    session = activeSession, reflections = sessionReflections, context = context, accessibilityEnabled = blockingEnabled,
                    onToggleApp = { app, enabled -> model.setBlockedApp(app.packageName, app.label, enabled) },
                    onStart = { hours -> model.startSession(SessionClock.newSession(context, hours)) },
                    onEnd = { feeling, habitId -> model.endSession(feeling, habitId) },
                    onEnableAccessibility = { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                )
                "My Why" -> WhyScreen(whys, habits, onAdd = { dialog = "why" })
                "Reset" -> MyResetScreen(resetMedia, collections, onAddMedia = model::addMedia, onAddCollection = model::addCollection, onFavourite = model::setFavourite, onAssign = model::assignCollection, onDelete = model::deleteMedia)
                "Redirect" -> RedirectScreen(activities, completed, onAdd = { dialog = "activity" }, onComplete = model::complete, onDelete = model::delete)
                else -> ConnectScreen(supporters, history, onAdd = { dialog = "supporter" }, onCall = { s ->
                    model.recordSupport(s.name, "Call")
                    open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(s.phone)}")))
                }, onText = { s ->
                    model.recordSupport(s.name, "SMS")
                    open(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(s.phone)}")).putExtra("sms_body", s.message))
                })
            }
        }
    }
    when (dialog) {
        "habit" -> InputDialog("Add a habit", "What would you like support with?", "e.g. social media", listOf("Digital", "Physical", "Custom"), { name, kind -> model.addHabit(name, kind.uppercase()); dialog = null }, { dialog = null })
        "categories" -> HabitCategoriesDialog(habits, onAdd = { dialog = "habit" }, onEdit = { editingHabit = it; dialog = "editCategory" }, onSetEnabled = model::setHabitEnabled, onDismiss = { dialog = null })
        "editCategory" -> editingHabit?.let { item -> HabitCategoryEditDialog(item, onDismiss = { editingHabit = null; dialog = "categories" }, onSave = { name, kind -> model.updateHabit(item, name, kind); editingHabit = null; dialog = "categories" }) }
        "why" -> MotivationDialog(activeHabits, onDismiss = { dialog = null }, onSave = { text, stage, habitId -> model.addWhy(text, stage, habitId); dialog = null })
        "activity" -> InputDialog("Add an alternative", "A small option for when an urge shows up.", "Take a short walk", listOf("Priority", "Enjoyment", "Quick activity", "Healthy habit"), { title, category -> model.addActivity(title, category.uppercase().replace(" ", "_"), null); dialog = null }, { dialog = null })
        "supporter" -> SupporterDialog(onSave = { name, phone, message -> model.addSupporter(name, phone, message); dialog = null }, onDismiss = { dialog = null })
    }
}

@Composable
private fun BlockScreen(
    apps: List<LaunchableApp>, appsLoading: Boolean, selected: List<BlockedAppEntity>, habits: List<HabitEntity>, reflectionCategories: List<HabitEntity>, session: CommitmentSessionEntity?, reflections: List<SessionReflectionEntity>, context: Context,
    accessibilityEnabled: Boolean, onToggleApp: (LaunchableApp, Boolean) -> Unit,
    onStart: (Int) -> Unit, onEnd: (String?, String?) -> Unit, onEnableAccessibility: () -> Unit
) {
    var endDialog by remember { mutableStateOf(false) }
    var reflectionsOpen by remember { mutableStateOf(false) }
    var selectedDurationHours by remember { mutableIntStateOf(1) }
    var remaining by remember(session) { mutableLongStateOf(session?.let { SessionClock.remainingMillis(context, it) } ?: 0L) }
    LaunchedEffect(session) {
        if (session != null) {
            while (remaining > 0L) {
                delay(1_000)
                remaining = SessionClock.remainingMillis(context, session)
            }
            onEnd(null, null)
        }
    }
    val selectedPackages = selected.mapTo(mutableSetOf()) { it.packageName }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Block apps", "Choose a voluntary pause from 1 to 8 hours.")
        TextButton(onClick = { reflectionsOpen = true }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)) {
            Text("My reflections · ${reflections.size}", color = Green)
        }
        Surface(color = Pale, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 13.dp)) {
            Column(Modifier.padding(14.dp)) {
                Text(if (accessibilityEnabled) "App pause is ready" else "One Android setting to enable", fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.height(5.dp))
                Text("STOP checks only app window changes during an active session. It does not read screen text. You can continue to any selected app or end the session at any time.", color = Muted, style = MaterialTheme.typography.bodySmall)
                if (!accessibilityEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onEnableAccessibility) { Text("Enable app pause in Settings") }
                }
            }
        }
        if (session != null && remaining > 0L) {
            val sessionHours = (session.durationMillis / SessionClock.HOUR_MILLIS).toInt().coerceIn(1, 8)
            Text("${sessionHours}-HOUR SESSION ACTIVE", color = Green, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.3.sp)
            Text("${String.format(Locale.US, "%02d:%02d", remaining / 60_000, (remaining / 1_000) % 60)} remaining", color = Ink, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            OutlinedButton(onClick = { endDialog = true }, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) { Text("End session") }
        } else {
            Text("CHOOSE APPS", color = Muted, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.3.sp)
            Text("${selectedPackages.size} selected · Session length: $selectedDurationHours ${if (selectedDurationHours == 1) "hour" else "hours"}", color = Ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp, bottom = 7.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                items((1..8).toList()) { hours ->
                    FilterChip(selected = selectedDurationHours == hours, onClick = { selectedDurationHours = hours }, label = { Text("${hours}h") })
                }
            }
            Button(onClick = { onStart(selectedDurationHours) }, enabled = accessibilityEnabled && selectedPackages.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) { Text("Start $selectedDurationHours ${if (selectedDurationHours == 1) "hour" else "hours"} session") }
        }
        if (appsLoading) Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Green)
            Text("Loading installed apps…", color = Muted, modifier = Modifier.padding(start = 10.dp))
        }
        else if (apps.isEmpty()) EmptyMessage("No launchable apps were found. Check your launcher app permissions and try again.")
        else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            items(apps, key = { it.packageName }) { app ->
                val checked = app.packageName in selectedPackages
                Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(12.dp)).clickable { onToggleApp(app, !checked) }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(app.label, color = Ink, modifier = Modifier.weight(1f), maxLines = 1)
                    Checkbox(checked = checked, onCheckedChange = { onToggleApp(app, it) })
                }
            }
        }
        Text("Phone, emergency, Settings, system UI, and STOP are always left available. App blocking is voluntary and can be bypassed by continuing from the pause screen.", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
    }
    if (endDialog && session != null && remaining > 0L) SessionEndDialog(habits = habits, onCancel = { endDialog = false }, onFinish = { feeling, habitId ->
        endDialog = false
        onEnd(feeling, habitId)
    })
    if (reflectionsOpen) ReflectionsDialog(reflections, reflectionCategories, onDismiss = { reflectionsOpen = false })
}

@Composable
private fun SessionEndDialog(habits: List<HabitEntity>, onCancel: () -> Unit, onFinish: (String, String?) -> Unit) {
    var feeling by remember { mutableStateOf("") }
    var breathing by remember { mutableStateOf(false) }
    var secondsLeft by remember { mutableIntStateOf(60) }
    var selectedHabitId by remember { mutableStateOf<String?>(null) }
    var categoryMenu by remember { mutableStateOf(false) }
    LaunchedEffect(breathing) {
        if (breathing) {
            while (secondsLeft > 0) {
                delay(1_000)
                secondsLeft -= 1
            }
            onFinish(feeling.trim(), selectedHabitId)
        }
    }
    val elapsed = 60 - secondsLeft
    val breathCue = when (elapsed % 10) {
        in 0..3 -> "Breathe in gently"
        4 -> "Pause softly"
        else -> "Breathe out slowly"
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(if (breathing) "Stay with this moment" else "Before you end the session") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (breathing) "Notice what you wrote. Let your shoulders soften and follow the breath." else "What are you feeling right now? Put it into a few words, just for yourself.", color = Muted)
                OutlinedTextField(
                    value = feeling,
                    onValueChange = { feeling = it },
                    enabled = !breathing,
                    placeholder = { Text("I’m feeling…") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4
                )
                Box {
                    OutlinedButton(onClick = { if (!breathing) categoryMenu = true }, enabled = !breathing) {
                        Text(selectedHabitId?.let { id -> habits.firstOrNull { it.id == id }?.name ?: "Selected habit" } ?: "Global · all habits")
                    }
                    DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                        DropdownMenuItem(text = { Text("Global · all habits") }, onClick = { selectedHabitId = null; categoryMenu = false })
                        habits.filter { it.enabled }.forEach { habit ->
                            DropdownMenuItem(text = { Text(habit.name) }, onClick = { selectedHabitId = habit.id; categoryMenu = false })
                        }
                    }
                }
                if (breathing) {
                    Surface(color = Pale, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(breathCue, color = Green, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                            Text(String.format(Locale.US, "%02d:%02d", secondsLeft / 60, secondsLeft % 60), color = Ink, fontWeight = FontWeight.Bold, fontSize = 32.sp, modifier = Modifier.padding(top = 5.dp))
                        }
                    }
                    Text("This reflection will be saved under ${selectedHabitId?.let { id -> habits.firstOrNull { it.id == id }?.name } ?: "Global · all habits"} on this device.", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (breathing) onCancel() else breathing = true }, enabled = breathing || feeling.isNotBlank()) {
                Text(if (breathing) "Cancel pause" else "Start 1-minute pause")
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(if (breathing) "Keep session active" else "Not now") } }
    )
}

@Composable
private fun ReflectionsDialog(reflections: List<SessionReflectionEntity>, habits: List<HabitEntity>, onDismiss: () -> Unit) {
    var filter by remember { mutableStateOf("ALL") }
    val visible = when (filter) {
        "GLOBAL" -> reflections.filter { it.habitId == null }
        "ALL" -> reflections
        else -> reflections.filter { it.habitId == filter }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("My reflections") },
        text = {
            if (reflections.isEmpty()) Text("After you end a session early, your reflection will appear here. It stays on this device.", color = Muted)
            else Column {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    item { FilterChip(selected = filter == "ALL", onClick = { filter = "ALL" }, label = { Text("All") }) }
                    item { FilterChip(selected = filter == "GLOBAL", onClick = { filter = "GLOBAL" }, label = { Text("Global") }) }
                    items(habits) { habit -> FilterChip(selected = filter == habit.id, onClick = { filter = habit.id }, label = { Text(habit.name, maxLines = 1) }) }
                }
                if (visible.isEmpty()) Text("No reflections in this category yet.", color = Muted, modifier = Modifier.padding(vertical = 12.dp))
                else LazyColumn(Modifier.heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(visible, key = { it.id }) { entry ->
                    Surface(color = Pale, shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.fillMaxWidth().padding(13.dp)) {
                            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(entry.createdAt)), color = Muted, style = MaterialTheme.typography.labelSmall)
                            Text(entry.habitId?.let { id -> habits.firstOrNull { it.id == id }?.name } ?: "Global · all habits", color = Green, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 3.dp))
                            Spacer(Modifier.height(5.dp))
                            Text(entry.feeling, color = Ink, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun TodayScreen(habits: List<HabitEntity>, selected: String?, habitName: String?, activityCount: Int, whyCount: Int, supporterCount: Int, onSelectHabit: (String) -> Unit, onCheckIn: () -> Unit, onManage: (String) -> Unit, onAdd: (String) -> Unit, onManageCategories: () -> Unit) {
    var picker by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(34.dp))
        Text("Pause the urge.\nChoose what matters.", fontSize = 34.sp, lineHeight = 39.sp, fontWeight = FontWeight.SemiBold, color = Ink, letterSpacing = (-0.7).sp)
        Spacer(Modifier.height(10.dp))
        Text("A gentle reset, built around your reasons and your people.", color = Muted, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(26.dp))
        if (habitName != null) {
            Text("CHECKING IN ABOUT", color = Muted, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.4.sp)
            TextButton(onClick = { picker = true }, contentPadding = PaddingValues(0.dp)) { Text("$habitName  ▾", color = Green, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
        } else {
            Text("Start with one habit. Physical urges use a manual check-in.", color = Muted)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { onAdd("habit") }) { Text("Add a habit") }
        }
        TextButton(onClick = onManageCategories, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)) { Text("Manage categories", color = Green) }
        Button(onClick = onCheckIn, enabled = habitName != null, modifier = Modifier.fillMaxWidth().height(58.dp), shape = RoundedCornerShape(18.dp)) { Text("I’m feeling tempted", fontSize = 16.sp) }
        Spacer(Modifier.height(24.dp))
        Text("YOUR SUPPORT KIT", color = Muted, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.5.sp)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            FeatureCard("♡", "My Why", "$whyCount personal reminders", { onManage("why") })
            FeatureCard("↗", "Redirect", "$activityCount things I could do", { onManage("activity") })
            FeatureCard("⌁", "Connect", "$supporterCount trusted people", { onManage("supporter") })
        }
        Spacer(Modifier.weight(1f))
        Text("STOP supports your choices. It does not replace professional care.", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 12.dp))
    }
    if (picker) AlertDialog(
        onDismissRequest = { picker = false },
        title = { Text("Choose a temptation category") },
        text = {
            Column {
                habits.forEach { habit ->
                    TextButton(onClick = { onSelectHabit(habit.id); picker = false }) { Text(habit.name) }
                }
                TextButton(onClick = { picker = false; onAdd("habit") }) { Text("+ Add a category") }
                TextButton(onClick = { picker = false; onManageCategories() }) { Text("Edit categories") }
            }
        },
        confirmButton = { TextButton(onClick = { picker = false }) { Text("Done") } }
    )
}

@Composable
private fun HabitCategoriesDialog(
    habits: List<HabitEntity>,
    onAdd: () -> Unit,
    onEdit: (HabitEntity) -> Unit,
    onSetEnabled: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage categories") },
        text = {
            Column {
                Text("Rename a category or archive it when you no longer need it. Archived categories stay attached to past reflections.", color = Muted, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onAdd, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("+ Add category") }
                if (habits.isEmpty()) Text("No categories yet.", color = Muted, modifier = Modifier.padding(vertical = 8.dp))
                else LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(habits, key = { it.id }) { habit ->
                        Surface(color = if (habit.enabled) Pale else Paper, shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(habit.name, color = Ink, fontWeight = FontWeight.Medium)
                                Text("${habit.kind.lowercase().replaceFirstChar(Char::uppercase)}${if (habit.enabled) "" else " · Archived"}", color = Muted, style = MaterialTheme.typography.labelSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { onEdit(habit) }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Edit") }
                                    TextButton(onClick = { onSetEnabled(habit.id, !habit.enabled) }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text(if (habit.enabled) "Archive" else "Restore") }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun HabitCategoryEditDialog(item: HabitEntity, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember(item.id) { mutableStateOf(item.name) }
    var kind by remember(item.id) { mutableStateOf(item.kind) }
    var kindMenu by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Category name") }, singleLine = true)
                Box {
                    OutlinedButton(onClick = { kindMenu = true }) { Text("Type · ${kind.lowercase().replaceFirstChar(Char::uppercase)}") }
                    DropdownMenu(expanded = kindMenu, onDismissRequest = { kindMenu = false }) {
                        listOf("DIGITAL", "PHYSICAL", "CUSTOM").forEach { option ->
                            DropdownMenuItem(text = { Text(option.lowercase().replaceFirstChar(Char::uppercase)) }, onClick = { kind = option; kindMenu = false })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim(), kind) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable private fun FeatureCard(symbol: String, title: String, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(symbol, color = Green, fontSize = 20.sp, modifier = Modifier.width(34.dp))
        Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.SemiBold, color = Ink); Text(detail, style = MaterialTheme.typography.bodySmall, color = Muted) }
        Text("›", color = Muted, fontSize = 23.sp)
    }
}

@Composable
private fun InterventionScreen(habit: String?, attempt: Int, why: String?, activities: List<AlternativeEntity>, supporters: List<SupporterEntity>, onChooseHabit: () -> Unit, onFinish: () -> Unit, onComplete: (String) -> Unit, onSupport: (SupporterEntity, String) -> Unit) {
    val level = if (attempt >= 5) "A note from your future self" else if (attempt >= 3) "Take a moment to reflect" else "You can pause here"
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(22.dp))
        Text("A MOMENT FOR YOU", color = Muted, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.4.sp)
        Spacer(Modifier.height(19.dp))
        Text(level, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        Text(habit?.let { "This check-in is about $it. No judgment, just a little space to choose." } ?: "No pressure. Take one breath and decide what would help.", color = Muted, style = MaterialTheme.typography.bodyLarge)
        TextButton(onClick = onChooseHabit) { Text("Change habit") }
        Spacer(Modifier.height(14.dp))
        Text("A REMINDER YOU WROTE", color = Muted, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(8.dp))
        Surface(color = Pale, shape = RoundedCornerShape(18.dp)) { Text(why ?: "You can add a personal reminder in My Why, whenever you’re ready.", modifier = Modifier.padding(18.dp), color = Ink, style = MaterialTheme.typography.bodyLarge) }
        Spacer(Modifier.height(20.dp))
        Text("A few things you could do", fontWeight = FontWeight.SemiBold, color = Ink)
        if (activities.isEmpty()) Text("Add an enjoyable activity or small reset in Redirect.", color = Muted, modifier = Modifier.padding(top = 8.dp))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(activities, key = { it.id }) { item -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(item.title, color = Ink); Text(item.category.lowercase().replace('_', ' '), color = Muted, style = MaterialTheme.typography.labelSmall) }; TextButton(onClick = { onComplete(item.id) }) { Text("Done") } } }
            if (supporters.isNotEmpty()) item { Text("Need someone?", color = Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 9.dp)) }
            items(supporters, key = { it.id }) { person -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(person.name, color = Ink, modifier = Modifier.weight(1f)); TextButton(onClick = { onSupport(person, "SMS") }) { Text("Ask for support") } } }
        }
        OutlinedButton(onClick = onFinish, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) { Text("I’m okay for now") }
    }
}

@Composable
private fun WhyScreen(items: List<MotivationEntity>, habits: List<HabitEntity>, onAdd: () -> Unit) {
    var filter by remember { mutableStateOf("ALL") }
    val visible = when (filter) {
        "GLOBAL" -> items.filter { it.habitId == null }
        "ALL" -> items
        else -> items.filter { it.habitId == filter }
    }
    Column(Modifier.fillMaxSize()) { PageHeader("My Why", "Your words, for the moments you want to remember.")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            item { FilterChip(selected = filter == "ALL", onClick = { filter = "ALL" }, label = { Text("All") }) }
            item { FilterChip(selected = filter == "GLOBAL", onClick = { filter = "GLOBAL" }, label = { Text("Global") }) }
            items(habits) { habit -> FilterChip(selected = filter == habit.id, onClick = { filter = habit.id }, label = { Text(habit.name, maxLines = 1) }) }
        }
        if (visible.isEmpty()) EmptyMessage(if (items.isEmpty()) "Nothing here yet. Write a reminder that feels true to you." else "No reminders in this category yet.")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { items(visible, key = { it.id }) { item -> Surface(color = Color.White, shape = RoundedCornerShape(16.dp)) { Column(Modifier.padding(16.dp)) { Text(item.text, style = MaterialTheme.typography.bodyLarge, color = Ink); Spacer(Modifier.height(8.dp)); Text("${item.stage.lowercase().replace('_',' ')} · ${item.habitId?.let { id -> habits.firstOrNull { it.id == id }?.name } ?: "Global · all habits"}", style = MaterialTheme.typography.labelSmall, color = Green) } } } }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("Add a reminder") }
    }
}

@Composable
private fun RedirectScreen(items: List<AlternativeEntity>, completed: List<AlternativeEntity>, onAdd: () -> Unit, onComplete: (String) -> Unit, onDelete: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) { PageHeader("Redirect", "It can be something useful, relaxing, or simply enjoyable.")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (items.isEmpty()) item { EmptyMessage("Your list is empty. Add an option you might actually enjoy doing.") }
            items(items, key = { it.id }) { item -> Surface(color = Color.White, shape = RoundedCornerShape(14.dp)) { Row(Modifier.fillMaxWidth().padding(start = 15.dp, end = 7.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(item.title, fontWeight = FontWeight.Medium); Text(item.category.lowercase().replace('_',' '), style = MaterialTheme.typography.labelSmall, color = Muted) }; TextButton(onClick = { onComplete(item.id) }) { Text("Done") }; TextButton(onClick = { onDelete(item.id) }) { Text("×", color = Muted) } } } }
            if (completed.isNotEmpty()) item { Text("Recently completed · ${completed.size}", color = Muted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp)) }
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("Add an alternative") }
    }
}

@Composable
private fun ConnectScreen(people: List<SupporterEntity>, history: List<SupportHistoryEntity>, onAdd: () -> Unit, onCall: (SupporterEntity) -> Unit, onText: (SupporterEntity) -> Unit) {
    Column(Modifier.fillMaxSize()) { PageHeader("Connect", "Trusted people are here when you choose to reach out.")
        if (people.isEmpty()) EmptyMessage("Add someone you trust. STOP will only open a call or message after you tap.")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(people, key = { it.id }) { person -> Surface(color = Color.White, shape = RoundedCornerShape(16.dp)) { Column(Modifier.padding(15.dp)) { Text(person.name, fontWeight = FontWeight.SemiBold); Text(person.phone, color = Muted, style = MaterialTheme.typography.bodySmall); Text(person.message, color = Ink, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)); Row { TextButton(onClick = { onCall(person) }) { Text("Open dialer") }; TextButton(onClick = { onText(person) }) { Text("Prepare text") } } } } }
            if (history.isNotEmpty()) item { Text("Recent support actions", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 7.dp)) }
            items(history.take(5), key = { it.id }) { Text("${it.channel} opened for ${it.supporterName}", color = Muted, style = MaterialTheme.typography.bodySmall) }
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("Add trusted person") }
        Text("Alcohol withdrawal can be medically dangerous. Seek medical advice before stopping suddenly. STOP is not medical treatment.", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
    }
}

@Composable private fun PageHeader(title: String, subtitle: String) { Spacer(Modifier.height(26.dp)); Text(title, fontSize = 31.sp, fontWeight = FontWeight.SemiBold, color = Ink); Text(subtitle, color = Muted, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 7.dp, bottom = 20.dp)) }
@Composable private fun EmptyMessage(message: String) { Text(message, color = Muted, modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp)) }

@Composable
private fun InputDialog(title: String, hint: String, placeholder: String, options: List<String>, onSave: (String, String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }; var option by remember { mutableStateOf(options.first()) }; var expanded by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Column {
        Text(hint, color = Muted, style = MaterialTheme.typography.bodySmall); Spacer(Modifier.height(10.dp))
        OutlinedTextField(value = text, onValueChange = { text = it }, placeholder = { Text(placeholder) }, modifier = Modifier.fillMaxWidth(), minLines = if (title.contains("reminder", true)) 2 else 1)
        Spacer(Modifier.height(8.dp)); Box { OutlinedButton(onClick = { expanded = true }) { Text(option) }; DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) { options.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { option = it; expanded = false }) } } }
    } }, confirmButton = { TextButton(onClick = { onSave(text, option) }, enabled = text.isNotBlank()) { Text("Save") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun MotivationDialog(habits: List<HabitEntity>, onDismiss: () -> Unit, onSave: (String, String, String?) -> Unit) {
    var text by remember { mutableStateOf("") }
    var stage by remember { mutableStateOf("Gentle") }
    var habitId by remember { mutableStateOf<String?>(null) }
    var stageMenu by remember { mutableStateOf(false) }
    var categoryMenu by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a My Why reminder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Use your own words. Choose one temptation category or make this reminder global.", color = Muted, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = text, onValueChange = { text = it }, placeholder = { Text("A reason that matters to me…") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4)
                Box {
                    OutlinedButton(onClick = { stageMenu = true }) { Text("Stage · $stage") }
                    DropdownMenu(expanded = stageMenu, onDismissRequest = { stageMenu = false }) {
                        listOf("Gentle", "Reflective", "Future self").forEach { item -> DropdownMenuItem(text = { Text(item) }, onClick = { stage = item; stageMenu = false }) }
                    }
                }
                Box {
                    OutlinedButton(onClick = { categoryMenu = true }) { Text(habitId?.let { id -> habits.firstOrNull { it.id == id }?.name } ?: "Global · all habits") }
                    DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                        DropdownMenuItem(text = { Text("Global · all habits") }, onClick = { habitId = null; categoryMenu = false })
                        habits.filter { it.enabled }.forEach { habit -> DropdownMenuItem(text = { Text(habit.name) }, onClick = { habitId = habit.id; categoryMenu = false }) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text.trim(), stage.uppercase().replace(" ", "_"), habitId) }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SupporterDialog(onSave: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }; var phone by remember { mutableStateOf("") }; var message by remember { mutableStateOf("Hey, I'm feeling tempted and could use a little support. Could you call me when you can?") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Add trusted person") }, text = { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
        OutlinedTextField(phone, { phone = it }, label = { Text("Phone number") }, singleLine = true)
        OutlinedTextField(message, { message = it }, label = { Text("Your message") }, minLines = 3)
        Text("Calls and messages are never sent automatically.", color = Muted, style = MaterialTheme.typography.labelSmall)
    } }, confirmButton = { TextButton(onClick = { onSave(name, phone, message) }, enabled = name.isNotBlank() && phone.isNotBlank()) { Text("Save") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@OptIn(UnstableApi::class)
@Composable
private fun MyResetScreen(
    media: List<ResetMediaEntity>, collections: List<ResetCollectionEntity>,
    onAddMedia: (String, String, String) -> Unit, onAddCollection: (String, String) -> Unit,
    onFavourite: (String, Boolean) -> Unit, onAssign: (String, String?) -> Unit, onDelete: (String) -> Unit
) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    var category by remember { mutableStateOf("MUSIC") }
    var message by remember { mutableStateOf<String?>(null) }
    var collectionDialog by remember { mutableStateOf(false) }
    var selectedMedia by remember { mutableStateOf<ResetMediaEntity?>(null) }
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var currentTrack by remember { mutableStateOf<String?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    val controllerFuture = remember(context) {
        val token = SessionToken(context, ComponentName(context, app.stop.media.StopPlaybackService::class.java))
        MediaController.Builder(context, token).buildAsync()
    }
    DisposableEffect(controllerFuture) {
        controllerFuture.addListener({ runCatching { controller = controllerFuture.get() } }, ContextCompat.getMainExecutor(context))
        onDispose { MediaController.releaseFuture(controllerFuture); controller = null }
    }
    DisposableEffect(controller) {
        val activeController = controller
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { currentTrack = mediaItem?.mediaMetadata?.title?.toString() }
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { message = "That media file is unavailable. It may have been moved or removed." }
        }
        activeController?.addListener(listener)
        currentTrack = activeController?.currentMediaItem?.mediaMetadata?.title?.toString()
        isPlaying = activeController?.isPlaying == true
        onDispose { activeController?.removeListener(listener) }
    }

    fun savePicked(uri: Uri, type: String) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val title = runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
                }
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: when (type) { "PHOTO" -> "Personal photo"; "VIDEO" -> "Personal video"; else -> "Personal music" }
            onAddMedia(title, uri.toString(), type)
            message = "$type added to My Reset"
        } catch (_: SecurityException) {
            message = "STOP couldn't keep access to that file. Please choose it again from Files or Photos."
        } catch (_: IllegalArgumentException) {
            message = "STOP couldn't keep access to that file. Please choose it again from Files or Photos."
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) savePicked(uri, "MUSIC") }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) savePicked(uri, "VIDEO") }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) savePicked(uri, "PHOTO") }
    val filtered = media.filter { it.type == category }

    Column(Modifier.fillMaxSize()) {
        PageHeader("My Reset", "Keep your own music, videos, and photos close for a reset.")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("MUSIC", "VIDEO", "PHOTO").forEach { type ->
                FilterChip(selected = category == type, onClick = { category = type }, label = { Text(if (type == "PHOTO") "Photos" else type.lowercase().replaceFirstChar(Char::uppercase)) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.padding(bottom = 9.dp)) {
            Button(onClick = { when (category) { "MUSIC" -> audioPicker.launch(arrayOf("audio/*")); "VIDEO" -> videoPicker.launch(arrayOf("video/*")); else -> photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }) { Text("+ Add ${category.lowercase()}") }
            OutlinedButton(onClick = { collectionDialog = true }) { Text("New playlist / collection") }
        }
        if (message != null) Text(message!!, color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 7.dp))
        if (currentTrack != null) {
            Surface(color = Pale, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(currentTrack ?: "Playing music", fontWeight = FontWeight.SemiBold); Text("Media controls are available in your notification shade.", style = MaterialTheme.typography.labelSmall, color = Muted) }
                    TextButton(onClick = { controller?.seekToPreviousMediaItem() }) { Text("|◀") }
                    TextButton(onClick = { if (isPlaying) controller?.pause() else controller?.play() }) { Text(if (isPlaying) "Pause" else "Play") }
                    TextButton(onClick = { controller?.seekToNextMediaItem() }) { Text("▶|") }
                }
            }
        }
        if (collections.isNotEmpty()) {
            Text("YOUR PLAYLISTS & COLLECTIONS", color = Muted, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp, modifier = Modifier.padding(bottom = 8.dp))
            Row(Modifier.fillMaxWidth().heightIn(max = 45.dp)) {
                collections.take(3).forEach { Surface(color = Color.White, shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(end = 6.dp)) { Text(it.name, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), style = MaterialTheme.typography.labelMedium) } }
            }
        }
        if (filtered.isEmpty()) {
            EmptyMessage("Nothing saved here yet. Add your own ${category.lowercase()} when you're ready.")
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.id }) { item ->
                    ResetMediaCard(item, collections,
                        onOpen = { selectedMedia = item },
                        onPlay = {
                            val assigned = collections.firstOrNull { it.id == item.collectionId && it.kind == "PLAYLIST" }
                            val queue = media.filter { it.type == "MUSIC" && (assigned == null || it.collectionId == assigned.id) }
                            val start = queue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                            val entries = queue.map { saved -> MediaItem.Builder().setMediaId(saved.id).setUri(Uri.parse(saved.uri)).setMediaMetadata(MediaMetadata.Builder().setTitle(saved.title).build()).build() }
                            controller?.setMediaItems(entries, start, 0L); controller?.prepare(); controller?.play()
                        },
                        onFavourite = { onFavourite(item.id, !item.isFavourite) },
                        onAssign = { onAssign(item.id, it) }, onDelete = {
                            if (media.none { other -> other.id != item.id && other.uri == item.uri }) runCatching { resolver.releasePersistableUriPermission(Uri.parse(item.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                            onDelete(item.id)
                        })
                }
            }
        }
        Text("Media stays on your device. STOP saves a reference and handles files that later become unavailable.", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp, bottom = 9.dp))
    }
    if (collectionDialog) CollectionDialog(onDismiss = { collectionDialog = false }, onSave = { name, kind -> onAddCollection(name, kind); collectionDialog = false })
    selectedMedia?.let { item ->
        when (item.type) {
            "PHOTO" -> AlertDialog(onDismissRequest = { selectedMedia = null }, title = { Text(item.title) }, text = { AsyncImage(model = Uri.parse(item.uri), contentDescription = item.title, modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp), contentScale = ContentScale.Fit, onError = { message = "This photo is unavailable. It may have been moved or removed." }) }, confirmButton = { TextButton(onClick = { selectedMedia = null }) { Text("Close") } })
            "VIDEO" -> VideoDialog(item = item, onDismiss = { selectedMedia = null }, onUnavailable = { message = "This video couldn't be opened. Choose it again if it was moved." })
            else -> AlertDialog(onDismissRequest = { selectedMedia = null }, title = { Text(item.title) }, text = { Text("Use the play control in the music list to listen, or add it to a playlist.") }, confirmButton = { TextButton(onClick = { selectedMedia = null }) { Text("Close") } })
        }
    }
}

@Composable
private fun ResetMediaCard(item: ResetMediaEntity, collections: List<ResetCollectionEntity>, onOpen: () -> Unit, onPlay: () -> Unit, onFavourite: () -> Unit, onAssign: (String?) -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Surface(color = Color.White, shape = RoundedCornerShape(15.dp)) {
        Row(Modifier.fillMaxWidth().clickable { onOpen() }.padding(start = 12.dp, end = 5.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (item.type == "PHOTO") AsyncImage(model = Uri.parse(item.uri), contentDescription = null, modifier = Modifier.size(54.dp), contentScale = ContentScale.Crop, onError = {})
            else Box(Modifier.size(48.dp).background(Pale, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) { Text(if (item.type == "MUSIC") "♫" else "▶", color = Green, fontSize = 20.sp) }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(item.title, maxLines = 1, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                val collection = collections.firstOrNull { it.id == item.collectionId }
                Text(collection?.name ?: item.type.lowercase(), style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1)
            }
            if (item.type == "MUSIC") TextButton(onClick = onPlay) { Text("Play") }
            if (item.type == "VIDEO" || item.type == "PHOTO") TextButton(onClick = onOpen) { Text("View") }
            TextButton(onClick = onFavourite) { Text(if (item.isFavourite) "★" else "☆", color = Green) }
            Box {
                TextButton(onClick = { menu = true }) { Text("···", color = Muted) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Not in a collection") }, onClick = { onAssign(null); menu = false })
                    collections.forEach { c -> DropdownMenuItem(text = { Text("Add to ${c.name}") }, onClick = { onAssign(c.id); menu = false }) }
                    DropdownMenuItem(text = { Text("Remove from My Reset") }, onClick = { onDelete(); menu = false })
                }
            }
        }
    }
}

@Composable
private fun CollectionDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }; var kind by remember { mutableStateOf("COLLECTION") }; var expanded by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Create a playlist or collection") }, text = { Column {
        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
        Box { OutlinedButton(onClick = { expanded = true }) { Text(if (kind == "PLAYLIST") "Music playlist" else "Media collection") }; DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Music playlist") }, onClick = { kind = "PLAYLIST"; expanded = false })
            DropdownMenuItem(text = { Text("Media collection") }, onClick = { kind = "COLLECTION"; expanded = false })
        } }
    } }, confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, kind) }) { Text("Create") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoDialog(item: ResetMediaEntity, onDismiss: () -> Unit, onUnavailable: () -> Unit) {
    val context = LocalContext.current
    val player = remember(item.uri) { ExoPlayer.Builder(context).build().apply { setMediaItem(MediaItem.fromUri(item.uri)); prepare(); playWhenReady = true; addListener(object : Player.Listener { override fun onPlayerError(error: androidx.media3.common.PlaybackException) { onUnavailable() } }) } }
    DisposableEffect(player) { onDispose { player.release() } }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(item.title) }, text = { AndroidView(factory = { viewContext -> PlayerView(viewContext).apply { this.player = player; useController = true } }, modifier = Modifier.fillMaxWidth().height(250.dp)) }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}
