package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val uriString: String,
    val title: String,
    val author: String,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val lastReadTimestamp: Long = System.currentTimeMillis(),
    val isCompleted: Boolean = false,
    val addedTimestamp: Long = System.currentTimeMillis()
)
