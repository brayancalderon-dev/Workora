package com.workora.app.domain.model

data class TargetCompanyVacancy(
    val id: String,
    val companyId: String,
    val companyName: String,
    val title: String,
    val location: String = "Ubicación no especificada",
    val workMode: String = "No especificado",
    val applyUrl: String,
    val postedDate: String = "Reciente",
    val description: String = ""
)
