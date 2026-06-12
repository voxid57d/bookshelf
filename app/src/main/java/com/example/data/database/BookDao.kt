package com.example.data.database

import androidx.room.*
import com.example.data.model.BookEntity
import com.example.data.model.AnnotationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {

    // --- Books ---
    @Query("SELECT * FROM books ORDER BY lastReadTimestamp DESC")
    fun getAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :id")
    fun getBookByIdFlow(id: Int): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getBookById(id: Int): BookEntity?

    @Query("SELECT * FROM books WHERE uriString = :uriString LIMIT 1")
    suspend fun getBookByUri(uriString: String): BookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity)

    @Query("UPDATE books SET currentPage = :page, isCompleted = :completed, lastReadTimestamp = :timestamp WHERE id = :bookId")
    suspend fun updateReadProgress(bookId: Int, page: Int, completed: Boolean, timestamp: Long)

    @Delete
    suspend fun deleteBook(book: BookEntity)

    // --- Annotations ---
    @Query("SELECT * FROM annotations WHERE bookId = :bookId ORDER BY pageIndex ASC, timestamp DESC")
    fun getAnnotationsForBookFlow(bookId: Int): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations WHERE bookId = :bookId ORDER BY pageIndex ASC, timestamp DESC")
    suspend fun getAnnotationsForBook(bookId: Int): List<AnnotationEntity>

    @Query("SELECT * FROM annotations WHERE bookId = :bookId AND pageIndex = :pageIndex ORDER BY timestamp DESC")
    fun getAnnotationsForPageFlow(bookId: Int, pageIndex: Int): Flow<List<AnnotationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAnnotation(annotation: AnnotationEntity): Long

    @Query("DELETE FROM annotations WHERE id = :annotationId")
    suspend fun deleteAnnotationById(annotationId: Int)

    @Delete
    suspend fun deleteAnnotation(annotation: AnnotationEntity)
}
