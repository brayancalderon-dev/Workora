package com.workora.app.presentation.targetcompanies

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workora.app.domain.model.TargetCompany
import com.workora.app.domain.repository.TargetCompanyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

sealed interface TargetCompaniesUiState {
    data object Idle : TargetCompaniesUiState
    data class Error(val message: String) : TargetCompaniesUiState
    data class Success(val message: String) : TargetCompaniesUiState
}

@HiltViewModel
class TargetCompaniesViewModel @Inject constructor(
    private val repository: TargetCompanyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<TargetCompaniesUiState>(TargetCompaniesUiState.Idle)
    val uiState: StateFlow<TargetCompaniesUiState> = _uiState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val targetCompanies: StateFlow<List<TargetCompany>> = repository.getTargetCompanies()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredTargetCompanies: StateFlow<List<TargetCompany>> = combine(
        targetCompanies,
        _searchQuery
    ) { list, query ->
        if (query.isBlank()) {
            list
        } else {
            val q = query.trim().lowercase()
            list.filter {
                it.name.lowercase().contains(q) || it.jobPortalUrl.lowercase().contains(q)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearUiState() {
        _uiState.value = TargetCompaniesUiState.Idle
    }

    fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        return if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            "https://$trimmed"
        } else {
            trimmed
        }
    }

    fun isValidUrl(url: String): Boolean {
        val normalized = normalizeUrl(url)
        val regex = Regex("(?i)^(https?://)[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(/.*)?$")
        return normalized.matches(regex)
    }

    fun isDuplicate(name: String, url: String, excludeId: String? = null): Boolean {
        val normName = name.trim().lowercase()
        val normUrl = normalizeUrl(url).lowercase().trimEnd('/')
        return targetCompanies.value.any { existing ->
            existing.id != excludeId && (
                    existing.name.trim().lowercase() == normName ||
                            existing.jobPortalUrl.lowercase().trimEnd('/') == normUrl
                    )
        }
    }

    fun addCompany(name: String, rawUrl: String): Boolean {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            _uiState.value = TargetCompaniesUiState.Error("El nombre de la empresa no puede estar vacío.")
            return false
        }

        if (!isValidUrl(rawUrl)) {
            _uiState.value = TargetCompaniesUiState.Error("La URL del portal de empleos no tiene un formato válido.")
            return false
        }

        val normalizedUrl = normalizeUrl(rawUrl)

        if (isDuplicate(cleanName, normalizedUrl)) {
            _uiState.value = TargetCompaniesUiState.Error("Ya existe una empresa registrada con ese nombre o URL.")
            return false
        }

        viewModelScope.launch {
            try {
                val newCompany = TargetCompany(
                    id = UUID.randomUUID().toString(),
                    name = cleanName,
                    jobPortalUrl = normalizedUrl,
                    createdAt = System.currentTimeMillis()
                )
                repository.saveTargetCompany(newCompany)
                _uiState.value = TargetCompaniesUiState.Success("Empresa '${cleanName}' agregada con éxito.")
            } catch (e: Exception) {
                _uiState.value = TargetCompaniesUiState.Error("No se pudo guardar la empresa: ${e.message}")
            }
        }
        return true
    }

    fun updateCompany(id: String, name: String, rawUrl: String): Boolean {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            _uiState.value = TargetCompaniesUiState.Error("El nombre de la empresa no puede estar vacío.")
            return false
        }

        if (!isValidUrl(rawUrl)) {
            _uiState.value = TargetCompaniesUiState.Error("La URL del portal de empleos no tiene un formato válido.")
            return false
        }

        val normalizedUrl = normalizeUrl(rawUrl)

        if (isDuplicate(cleanName, normalizedUrl, excludeId = id)) {
            _uiState.value = TargetCompaniesUiState.Error("Ya existe otra empresa registrada con ese nombre o URL.")
            return false
        }

        viewModelScope.launch {
            try {
                val updatedCompany = TargetCompany(
                    id = id,
                    name = cleanName,
                    jobPortalUrl = normalizedUrl,
                    createdAt = System.currentTimeMillis()
                )
                repository.updateTargetCompany(updatedCompany)
                _uiState.value = TargetCompaniesUiState.Success("Empresa '${cleanName}' actualizada.")
            } catch (e: Exception) {
                _uiState.value = TargetCompaniesUiState.Error("No se pudo actualizar la empresa: ${e.message}")
            }
        }
        return true
    }

    fun deleteCompany(company: TargetCompany) {
        viewModelScope.launch {
            try {
                repository.deleteTargetCompany(company.id)
                _uiState.value = TargetCompaniesUiState.Success("Empresa '${company.name}' eliminada.")
            } catch (e: Exception) {
                _uiState.value = TargetCompaniesUiState.Error("No se pudo eliminar la empresa: ${e.message}")
            }
        }
    }
}
