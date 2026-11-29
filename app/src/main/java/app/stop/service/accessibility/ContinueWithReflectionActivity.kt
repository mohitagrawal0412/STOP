package app.stop.service.accessibility

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stop.MainActivity
import app.stop.data.HabitEntity
import app.stop.data.StopDatabase
import app.stop.data.StopRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import java.util.Locale

private val Ink = Color(0xFF202521)
private val Muted = Color(0xFF707A72)
private val Green = Color(0xFF506B59)
private val Pale = Color(0xFFE8EDE6)
private val Paper = Color(0xFFF6F5F0)

class ContinueWithReflectionActivity : ComponentActivity() {
    private lateinit var repository: StopRepository
    private lateinit var targetPackage: String
    private lateinit var targetLabel: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        targetPackage = intent.getStringExtra(EXTRA_TARGET_PACKAGE).orEmpty()
        targetLabel = intent.getStringExtra(EXTRA_TARGET_LABEL).orEmpty().ifBlank { "the selected app" }
        if (targetPackage.isBlank()) { finish(); return }
        repository = StopRepository(StopDatabase.get(this).stopDao())
        setContent {
            val habits by repository.habits.collectAsState(initial = emptyList())
            MaterialTheme(colorScheme = lightColorScheme(primary = Green, onPrimary = Color.White, background = Paper, surface = Color.White, onSurface = Ink, secondary = Muted)) {
                ContinueReflectionScreen(
                    targetLabel = targetLabel,
                    habits = habits,
                    onCancel = ::returnToStop,
                    onContinue = { feeling, habitId -> continueToTarget(feeling, habitId) }
                )
            }
        }
    }

    private fun returnToStop() {
        AppDetectionService.clearInterceptedPackage(targetPackage)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    private fun continueToTarget(feeling: String, habitId: String?) {
        lifecycleScope.launch {
            repository.saveSessionReflection(feeling, habitId)
            val launchIntent = packageManager.getLaunchIntentForPackage(targetPackage)
            if (launchIntent == null) {
                Toast.makeText(this@ContinueWithReflectionActivity, "That app is no longer available. Your pause session is still active.", Toast.LENGTH_LONG).show()
                returnToStop()
            } else {
                startActivity(launchIntent)
                finish()
            }
        }
    }

    companion object {
        const val EXTRA_TARGET_PACKAGE = "app.stop.TARGET_PACKAGE"
        const val EXTRA_TARGET_LABEL = "app.stop.TARGET_LABEL"
    }
}

@Composable
private fun ContinueReflectionScreen(targetLabel: String, habits: List<HabitEntity>, onCancel: () -> Unit, onContinue: (String, String?) -> Unit) {
    var feeling by remember { mutableStateOf("") }
    var selectedHabitId by remember { mutableStateOf<String?>(null) }
    var categoryMenu by remember { mutableStateOf(false) }
    var breathing by remember { mutableStateOf(false) }
    var secondsLeft by remember { mutableIntStateOf(60) }
    LaunchedEffect(breathing) {
        if (breathing) {
            while (secondsLeft > 0) {
                delay(1_000)
                secondsLeft -= 1
            }
            onContinue(feeling.trim(), selectedHabitId)
        }
    }
    BackHandler(onBack = onCancel)
    val elapsed = 60 - secondsLeft
    val breathCue = when (elapsed % 10) {
        in 0..3 -> "Breathe in gently"
        4 -> "Pause softly"
        else -> "Breathe out slowly"
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.Center) {
        Text("STOP", color = Green, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        Spacer(Modifier.height(24.dp))
        Text(if (breathing) "Stay with this moment" else "Before you continue", fontSize = 30.sp, color = Ink, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(if (breathing) "Follow the breath for one minute. When the pause ends, $targetLabel will open." else "You chose to continue to $targetLabel. Take one minute to notice what you’re feeling first.", color = Muted, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = feeling,
            onValueChange = { feeling = it },
            enabled = !breathing,
            placeholder = { Text("I’m feeling…") },
            label = { Text("Write your current feeling") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 4
        )
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.layout.Box {
            OutlinedButton(onClick = { if (!breathing) categoryMenu = true }, enabled = !breathing) {
                Text(selectedHabitId?.let { id -> habits.firstOrNull { it.id == id }?.name ?: "Selected habit" } ?: "Global · all habits")
            }
            DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                DropdownMenuItem(text = { Text("Global · all habits") }, onClick = { selectedHabitId = null; categoryMenu = false })
                habits.filter { it.enabled }.forEach { habit -> DropdownMenuItem(text = { Text(habit.name) }, onClick = { selectedHabitId = habit.id; categoryMenu = false }) }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (breathing) {
            Surface(color = Pale, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(breathCue, color = Green, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                    Text(String.format(Locale.US, "%02d:%02d", secondsLeft / 60, secondsLeft % 60), color = Ink, fontWeight = FontWeight.Bold, fontSize = 38.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Your reflection will be saved on this device. Your session stays active.", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(20.dp))
        if (!breathing) Button(onClick = { breathing = true }, enabled = feeling.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Start 1-minute pause") }
        else Text("The app will open when the timer finishes.", color = Muted, modifier = Modifier.align(Alignment.CenterHorizontally))
        TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Cancel and return to STOP") }
    }
}
