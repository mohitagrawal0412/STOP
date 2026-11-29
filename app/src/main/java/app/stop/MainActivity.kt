package app.stop

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.stop.data.*
import app.stop.ui.StopViewModel

private val Ink = Color(0xFF202521)
private val Muted = Color(0xFF707A72)
private val Paper = Color(0xFFF6F5F0)
private val Green = Color(0xFF506B59)
private val Pale = Color(0xFFE8EDE6)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = StopRepository(StopDatabase.get(this).stopDao())
        setContent {
            val model: StopViewModel = viewModel(factory = StopViewModel.factory(repository))
            MaterialTheme(colorScheme = lightColorScheme(primary = Green, onPrimary = Color.White, background = Paper, surface = Color.White, onSurface = Ink, secondary = Muted)) {
                StopApp(model) { intent -> runCatching { startActivity(intent) } }
            }
        }
    }
}

@Composable
private fun StopApp(model: StopViewModel, open: (Intent) -> Unit) {
    val habits by model.habits.collectAsState()
    val whys by model.motivations.collectAsState()
    val activities by model.alternatives.collectAsState()
    val completed by model.completed.collectAsState()
    val supporters by model.supporters.collectAsState()
    val history by model.history.collectAsState()
    var tab by remember { mutableStateOf("Today") }
    var selectedHabit by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var intervention by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val habitName = habits.firstOrNull { it.id == selectedHabit }?.name ?: habits.firstOrNull()?.name
    val currentWhy = whys.firstOrNull { it.stage == if (attempt >= 5) "FUTURE_SELF" else if (attempt >= 3) "REFLECTIVE" else "GENTLE" }
        ?: whys.firstOrNull()
    val suggested = activities.filter { it.enabled && it.completedAt == null }.let { list ->
        val enjoyed = list.filter { it.category == "ENJOYMENT" || it.category == "QUICK_ACTIVITY" }
        if (attempt % 2 == 0 && enjoyed.isNotEmpty()) enjoyed else list
    }.take(3)

    Scaffold(containerColor = Paper, bottomBar = {
        NavigationBar(containerColor = Paper) {
            listOf("Today", "My Why", "Redirect", "Connect").forEach { item ->
                NavigationBarItem(selected = tab == item, onClick = { tab = item }, icon = { Text(when(item) { "Today" -> "○"; "My Why" -> "♡"; "Redirect" -> "↗"; else -> "⌁" }, fontSize = 19.sp) }, label = { Text(item) })
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 22.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("STOP", color = Green, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, fontSize = 13.sp)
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
                "Today" -> TodayScreen(habits, selectedHabit, habitName, activities.size, whys.size, supporters.size,
                    onSelectHabit = { selectedHabit = it }, onCheckIn = { attempt++; intervention = true },
                    onManage = { dialog = it }, onAdd = { dialog = it })
                "My Why" -> WhyScreen(whys, onAdd = { dialog = "why" })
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
        "why" -> InputDialog("Add a reminder", "Use your own words. STOP will never invent personal memories.", "A reason that matters to me…", listOf("Gentle", "Reflective", "Future self"), { text, stage -> model.addWhy(text, stage.uppercase().replace(" ", "_")); dialog = null }, { dialog = null })
        "activity" -> InputDialog("Add an alternative", "A small option for when an urge shows up.", "Take a short walk", listOf("Priority", "Enjoyment", "Quick activity", "Healthy habit"), { title, category -> model.addActivity(title, category.uppercase().replace(" ", "_"), null); dialog = null }, { dialog = null })
        "supporter" -> SupporterDialog(onSave = { name, phone, message -> model.addSupporter(name, phone, message); dialog = null }, onDismiss = { dialog = null })
    }
}

@Composable
private fun TodayScreen(habits: List<HabitEntity>, selected: String?, habitName: String?, activityCount: Int, whyCount: Int, supporterCount: Int, onSelectHabit: (String) -> Unit, onCheckIn: () -> Unit, onManage: (String) -> Unit, onAdd: (String) -> Unit) {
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
    if (picker) AlertDialog(onDismissRequest = { picker = false }, title = { Text("Choose a habit") }, text = { Column { habits.forEach { TextButton(onClick = { onSelectHabit(it.id); picker = false }) { Text(it.name) } }; TextButton(onClick = { picker = false; onAdd("habit") }) { Text("+ Add a habit") } } }, confirmButton = { TextButton(onClick = { picker = false }) { Text("Done") } })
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
private fun WhyScreen(items: List<MotivationEntity>, onAdd: () -> Unit) {
    Column(Modifier.fillMaxSize()) { PageHeader("My Why", "Your words, for the moments you want to remember.")
        if (items.isEmpty()) EmptyMessage("Nothing here yet. Write a reminder that feels true to you.")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { items(items, key = { it.id }) { item -> Surface(color = Color.White, shape = RoundedCornerShape(16.dp)) { Column(Modifier.padding(16.dp)) { Text(item.text, style = MaterialTheme.typography.bodyLarge, color = Ink); Spacer(Modifier.height(8.dp)); Text(item.stage.lowercase().replace('_',' '), style = MaterialTheme.typography.labelSmall, color = Green) } } } }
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
private fun SupporterDialog(onSave: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }; var phone by remember { mutableStateOf("") }; var message by remember { mutableStateOf("Hey, I'm feeling tempted and could use a little support. Could you call me when you can?") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Add trusted person") }, text = { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
        OutlinedTextField(phone, { phone = it }, label = { Text("Phone number") }, singleLine = true)
        OutlinedTextField(message, { message = it }, label = { Text("Your message") }, minLines = 3)
        Text("Calls and messages are never sent automatically.", color = Muted, style = MaterialTheme.typography.labelSmall)
    } }, confirmButton = { TextButton(onClick = { onSave(name, phone, message) }, enabled = name.isNotBlank() && phone.isNotBlank()) { Text("Save") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
