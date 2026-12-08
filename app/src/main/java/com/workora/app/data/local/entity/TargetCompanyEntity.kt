package com.workora.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "target_companies")
data class TargetCompanyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val jobPortalUrl: String,
    val createdAt: Long = System.currentTimeMillis()
)
