package app.stop.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.stop.data.StopRepository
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
    fun addHabit(name: String, type: String) = viewModelScope.launch { if (name.isNotBlank()) repository.addHabit(name, type) }
    fun addWhy(text: String, stage: String) = viewModelScope.launch { if (text.isNotBlank()) repository.addWhy(text, stage) }
    fun addActivity(title: String, category: String, minutes: Int?) = viewModelScope.launch { if (title.isNotBlank()) repository.addActivity(title, category, minutes) }
    fun addSupporter(name: String, phone: String, message: String) = viewModelScope.launch { if (name.isNotBlank() && phone.isNotBlank()) repository.addSupporter(name, phone, message) }
    fun complete(id: String) = viewModelScope.launch { repository.complete(id) }
    fun delete(id: String) = viewModelScope.launch { repository.deleteActivity(id) }
    fun recordSupport(name: String, channel: String) = viewModelScope.launch { repository.recordSupport(name, channel) }

    companion object {
        fun factory(repository: StopRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = StopViewModel(repository) as T
        }
    }
}
