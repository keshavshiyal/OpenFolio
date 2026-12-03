package com.openfolio.feature.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openfolio.core.data.local.entity.DocumentStatus
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.repository.DocumentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Lightweight ViewModel providing live navigation chrome metadata (Inbox actionable badge count).
 */
@HiltViewModel
class NavigationChromeViewModel @Inject constructor(
    documentRepository: DocumentRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    val pendingInboxCount: StateFlow<Int> = documentRepository.getAllDocuments()
        .map { docs -> docs.count { it.status != DocumentStatus.COMPLETED.name } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0,
        )

    val compactMode: StateFlow<Boolean> = settingsRepository.compactModeFlow
}
