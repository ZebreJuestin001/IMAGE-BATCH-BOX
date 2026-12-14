package com.imagebatchbox.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "image_tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val sourceUri: String,
    val sourceName: String,
    val sourceHash: String?,
    val outputUri: String?,
    val status: String,
    val operation: String,
    val error: String?,
    val warning: String?,
    val createdAt: Long,
    val finishedAt: Long?
)
