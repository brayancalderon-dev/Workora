package com.workora.app.presentation.profile.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workora.app.core.utils.FileHelper
import com.workora.app.domain.model.Profile
import com.workora.app.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface CvUploadStatus {
    data object Idle : CvUploadStatus
    data object Processing : CvUploadStatus
    data class Success(val fileName: String, val textLength: Int) : CvUploadStatus
    data class Error(val message: String) : CvUploadStatus
}

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val repository: ProfileRepository
) : ViewModel() {

    private val _uploadStatus = MutableStateFlow<CvUploadStatus>(CvUploadStatus.Idle)
    val uploadStatus: StateFlow<CvUploadStatus> = _uploadStatus.asStateFlow()

    val profile: StateFlow<Profile?> = repository.getProfile().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    val indexedSkills: StateFlow<List<String>> = profile.map { p ->
        p?.summary.orEmpty().split(Regex("[^\\p{L}\\p{N}+#.]+"))
            .map { it.trim() }
            .filter { it.length >= 3 && it.lowercase() !in commonStopWords }
            .distinctBy { it.lowercase() }
            .take(35)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun clearUploadStatus() {
        _uploadStatus.value = CvUploadStatus.Idle
    }

    fun uploadPdf(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uploadStatus.value = CvUploadStatus.Processing

            try {
                val savedFileName = withContext(Dispatchers.IO) {
                    FileHelper.copyUriToInternalStorage(context, uri)
                }

                if (savedFileName == null) {
                    _uploadStatus.value = CvUploadStatus.Error("No se pudo copiar el archivo PDF seleccionado.")
                    return@launch
                }

                val extractedText = withContext(Dispatchers.IO) {
                    FileHelper.extractPdfText(context, savedFileName)
                }.trim()

                if (extractedText.length < 15) {
                    _uploadStatus.value = CvUploadStatus.Error("No se pudo extraer texto suficiente del PDF. Verifica que el documento contenga texto legible o no esté protegido con contraseña.")
                    return@launch
                }

                val currentProfile = profile.value ?: Profile(name = "Usuario", summary = "")
                val detectedName = if (currentProfile.name == "Usuario" || currentProfile.name.isBlank()) {
                    extractNameFromCv(extractedText) ?: "Usuario"
                } else {
                    currentProfile.name
                }

                repository.saveProfile(
                    currentProfile.copy(
                        name = detectedName,
                        pdfFileName = savedFileName,
                        summary = extractedText,
                        lastUpdated = System.currentTimeMillis()
                    )
                )

                _uploadStatus.value = CvUploadStatus.Success(savedFileName, extractedText.length)
            } catch (e: Exception) {
                Log.e("ProfileViewModel", "Error procesando PDF: ${e.message}", e)
                _uploadStatus.value = CvUploadStatus.Error("Error al procesar el archivo PDF: ${e.message}")
            }
        }
    }

    private fun extractNameFromCv(cvText: String): String? {
        val lines = cvText.lines().map { it.trim() }.filter { it.isNotBlank() }.take(10)
        for (line in lines) {
            if (!line.contains("@") && !line.contains("http") && !line.contains("CV") &&
                !line.contains("Curriculum", ignoreCase = true) && !line.contains("Hoja de Vida", ignoreCase = true) &&
                !line.contains("Perfil", ignoreCase = true) && !line.contains("Experiencia", ignoreCase = true) &&
                line.matches(Regex("^[A-ZÁÉÍÓÚÑa-záréiouseñ\\s.'-]{3,50}$"))
            ) {
                val words = line.split(Regex("\\s+"))
                if (words.size in 2..4) return line
            }
        }
        return null
    }

    private companion object {
        val commonStopWords = setOf(
            "para", "como", "conocimientos", "experiencia", "experto", "experta", "manejo", "trabajo", "empresa",
            "equipo", "perfil", "responsable", "responsabilidades", "requisitos", "deseable", "habilidad",
            "habilidades", "profesional", "nivel", "anos", "anios", "cargo", "puesto", "con", "del", "las", "los",
            "una", "uno", "este", "esta", "desde", "sobre", "entre", "will", "with", "from", "this", "that"
        )
    }
}
