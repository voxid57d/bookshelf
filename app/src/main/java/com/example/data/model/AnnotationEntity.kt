package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "annotations")
data class AnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val bookId: Int,
    val pageIndex: Int,
    val note: String,
    val highlightColor: Int = 0xFFFFFF00.toInt(), // default light yellow
    val timestamp: Long = System.currentTimeMillis()
)
