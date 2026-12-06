package app.stop.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.stop.data.StopRepository
import app.stop.data.BlockedAppEntity
import app.stop.data.CommitmentSessionEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StopViewModel(private val repository: StopRepository) : ViewModel() {
    val habits = repository.habits.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val motivations = repository.motivations.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val alternatives = repository.alternatives.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val completed = repository.completed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val supporters = repository.supporters.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val history = repository.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val resetMedia = repository.resetMedia.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val collections = repository.collections.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val selectedBlockedApps = repository.selectedBlockedApps.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val activeSession = repository.activeSession.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val sessionReflections = repository.sessionReflections.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun addHabit(name: String, type: String) = viewModelScope.launch { if (name.isNotBlank()) repository.addHabit(name, type) }
    fun updateHabit(item: app.stop.data.HabitEntity, name: String, type: String) = viewModelScope.launch { if (name.isNotBlank()) repository.updateHabit(item, name, type) }
    fun setHabitEnabled(id: String, enabled: Boolean) = viewModelScope.launch { repository.setHabitEnabled(id, enabled) }
    fun addWhy(text: String, stage: String, habitId: String?) = viewModelScope.launch { if (text.isNotBlank()) repository.addWhy(text, stage, habitId) }
    fun addActivity(title: String, category: String, minutes: Int?) = viewModelScope.launch { if (title.isNotBlank()) repository.addActivity(title, category, minutes) }
    fun addSupporter(name: String, phone: String, message: String) = viewModelScope.launch { if (name.isNotBlank() && phone.isNotBlank()) repository.addSupporter(name, phone, message) }
    fun complete(id: String) = viewModelScope.launch { repository.complete(id) }
    fun delete(id: String) = viewModelScope.launch { repository.deleteActivity(id) }
    fun recordSupport(name: String, channel: String) = viewModelScope.launch { repository.recordSupport(name, channel) }
    fun addMedia(title: String, uri: String, type: String) = viewModelScope.launch { repository.addMedia(title, uri, type) }
    fun addCollection(name: String, kind: String) = viewModelScope.launch { if (name.isNotBlank()) repository.addCollection(name, kind) }
    fun setFavourite(id: String, value: Boolean) = viewModelScope.launch { repository.setFavourite(id, value) }
    fun assignCollection(id: String, collectionId: String?) = viewModelScope.launch { repository.assignCollection(id, collectionId) }
    fun deleteMedia(id: String) = viewModelScope.launch { repository.deleteMedia(id) }
    fun setBlockedApp(packageName: String, label: String, selected: Boolean) = viewModelScope.launch {
        repository.saveBlockedApp(BlockedAppEntity(packageName = packageName, label = label, selected = selected))
    }
    fun startSession(session: CommitmentSessionEntity) = viewModelScope.launch { repository.startSession(session) }
    fun endSession(reflection: String? = null, habitId: String? = null) = viewModelScope.launch { repository.endSession(reflection, habitId) }

    companion object {
        fun factory(repository: StopRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = StopViewModel(repository) as T
        }
    }
}
