package com.workora.app.domain.model

data class TargetCompany(
    val id: String,
    val name: String,
    val jobPortalUrl: String,
    val createdAt: Long = System.currentTimeMillis()
)
