package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.PdfReaderScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.BookViewModel
import com.example.ui.viewmodel.BookViewModelFactory

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      MyApplicationTheme {
        val viewModel: BookViewModel = viewModel(
          factory = BookViewModelFactory(application)
        )
        val selectedBookId by viewModel.selectedBookId.collectAsState()

        Box(modifier = Modifier.fillMaxSize()) {
          Crossfade(
            targetState = selectedBookId,
            modifier = Modifier.fillMaxSize(),
            label = "ScreenTransition"
          ) { activeBookId ->
            if (activeBookId == null) {
              DashboardScreen(
                viewModel = viewModel,
                onBookSelected = { id -> viewModel.openBook(id) }
              )
            } else {
              PdfReaderScreen(
                viewModel = viewModel,
                bookId = activeBookId,
                onBack = { viewModel.closeReader() }
              )
            }
          }
        }
      }
    }
  }
}
