package com.safari.zyra.core.data.audit

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "action_logs",
    indices = [Index(value = ["occurredAt"])]
)
data class ActionLogEntity(
    @PrimaryKey val entryId: String,
    val toolName: String,
    val argumentsSummary: String,
    val status: String,
    val detail: String,
    val occurredAt: Long
)
