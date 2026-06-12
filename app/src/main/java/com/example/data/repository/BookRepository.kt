package com.example.data.repository

import com.example.data.database.BookDao
import com.example.data.model.BookEntity
import com.example.data.model.AnnotationEntity
import kotlinx.coroutines.flow.Flow

class BookRepository(private val bookDao: BookDao) {

    val allBooks: Flow<List<BookEntity>> = bookDao.getAllBooks()

    fun getBookByIdFlow(id: Int): Flow<BookEntity?> = bookDao.getBookByIdFlow(id)

    suspend fun getBookById(id: Int): BookEntity? = bookDao.getBookById(id)

    suspend fun getBookByUri(uriString: String): BookEntity? = bookDao.getBookByUri(uriString)

    suspend fun importBook(uriString: String, title: String, author: String, totalPages: Int): BookEntity {
        val existing = bookDao.getBookByUri(uriString)
        if (existing != null) {
            return existing
        }
        val newBook = BookEntity(
            uriString = uriString,
            title = title,
            author = author,
            totalPages = totalPages,
            currentPage = 0,
            isCompleted = false
        )
        val id = bookDao.insertBook(newBook)
        return newBook.copy(id = id.toInt())
    }

    suspend fun updateBook(book: BookEntity) {
        bookDao.updateBook(book)
    }

    suspend fun updateReadingProgress(bookId: Int, currentPage: Int, totalPages: Int, forceComplete: Boolean = false) {
        val isCompleted = forceComplete || (totalPages > 0 && currentPage >= totalPages - 1)
        bookDao.updateReadProgress(
            bookId = bookId,
            page = currentPage,
            completed = isCompleted,
            timestamp = System.currentTimeMillis()
        )
    }

    suspend fun deleteBook(book: BookEntity) {
        bookDao.deleteBook(book)
    }

    fun getAnnotationsForBookFlow(bookId: Int): Flow<List<AnnotationEntity>> =
        bookDao.getAnnotationsForBookFlow(bookId)

    suspend fun getAnnotationsForBook(bookId: Int): List<AnnotationEntity> =
        bookDao.getAnnotationsForBook(bookId)

    fun getAnnotationsForPageFlow(bookId: Int, pageIndex: Int): Flow<List<AnnotationEntity>> =
        bookDao.getAnnotationsForPageFlow(bookId, pageIndex)

    suspend fun addAnnotation(bookId: Int, pageIndex: Int, note: String, color: Int): AnnotationEntity {
        val annotation = AnnotationEntity(
            bookId = bookId,
            pageIndex = pageIndex,
            note = note,
            highlightColor = color
        )
        val id = bookDao.insertAnnotation(annotation)
        return annotation.copy(id = id.toInt())
    }

    suspend fun deleteAnnotationById(id: Int) {
        bookDao.deleteAnnotationById(id)
    }

    suspend fun deleteAnnotation(annotation: AnnotationEntity) {
        bookDao.deleteAnnotation(annotation)
    }
}
