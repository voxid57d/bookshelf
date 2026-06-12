package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.database.AppDatabase
import com.example.data.model.AnnotationEntity
import com.example.data.model.BookEntity
import com.example.data.repository.BookRepository
import com.example.utils.PdfMetadataHelper
import com.example.utils.PdfRenderSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BookViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: BookRepository
    val allBooks: StateFlow<List<BookEntity>>

    // Track active reader session
    private val _selectedBookId = MutableStateFlow<Int?>(null)
    val selectedBookId: StateFlow<Int?> = _selectedBookId.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedBook: StateFlow<BookEntity?> = _selectedBookId
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else repository.getBookByIdFlow(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeAnnotations: StateFlow<List<AnnotationEntity>> = _selectedBookId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.getAnnotationsForBookFlow(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        val database = AppDatabase.getDatabase(application)
        repository = BookRepository(database.bookDao())
        
        allBooks = repository.allBooks
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )
    }

    fun openBook(bookId: Int) {
        _selectedBookId.value = bookId
    }

    fun closeReader() {
        _selectedBookId.value = null
    }

    fun importBook(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val context = getApplication<Application>().applicationContext
                
                // CRITICAL: Request persistent URI permissions so the app can access this file after restarts!
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (e: Exception) {
                    Log.w("BookViewModel", "Could not persist URI permission. This is expected if file isn't from system picker.", e)
                }

                // Query metadata to get title and page count from the PDF
                val title = PdfMetadataHelper.getPdfMetadata(context, uri)
                
                var totalPages = 0
                try {
                    PdfRenderSession(context, uri).use { session ->
                        totalPages = session.pageCount
                    }
                } catch (e: Exception) {
                    Log.e("BookViewModel", "Failed to compute total pages of imported PDF", e)
                }

                if (totalPages == 0) {
                    Log.w("BookViewModel", "Page count is 0, skipping import.")
                    return@launch
                }

                // Store in DB
                repository.importBook(
                    uriString = uri.toString(),
                    title = title,
                    author = "Local PDF Document",
                    totalPages = totalPages
                )
            } catch (e: Exception) {
                Log.e("BookViewModel", "Import failed", e)
            }
        }
    }

    fun updateReadingPosition(bookId: Int, pageIndex: Int, totalPages: Int, forceComplete: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateReadingProgress(bookId, pageIndex, totalPages, forceComplete)
        }
    }

    fun toggleBookCompleted(book: BookEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = book.copy(
                isCompleted = !book.isCompleted,
                currentPage = if (!book.isCompleted) book.totalPages - 1 else book.currentPage,
                lastReadTimestamp = System.currentTimeMillis()
            )
            repository.updateBook(updated)
        }
    }

    fun saveAnnotation(bookId: Int, pageIndex: Int, note: String, color: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            if (note.isNotBlank()) {
                repository.addAnnotation(bookId, pageIndex, note, color)
            }
        }
    }

    fun deleteAnnotation(annotation: AnnotationEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteAnnotation(annotation)
        }
    }

    fun deleteBook(book: BookEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteBook(book)
        }
    }
}

class BookViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(BookViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return BookViewModel(application) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
