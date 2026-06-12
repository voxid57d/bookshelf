package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.model.AnnotationEntity
import com.example.ui.viewmodel.BookViewModel
import com.example.utils.PdfRenderSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChanged
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    viewModel: BookViewModel,
    bookId: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bookState by viewModel.selectedBook.collectAsState()
    val annotations by viewModel.activeAnnotations.collectAsState()
    
    val coroutineScope = rememberCoroutineScope()
    
    // Create & manage the native PdfRenderSession across the lifecycle of this screen
    var renderSession by remember { mutableStateOf<PdfRenderSession?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(bookId) {
        viewModel.openBook(bookId)
    }

    LaunchedEffect(bookState?.id) {
        val book = bookState
        renderSession?.close()
        renderSession = null
        loadError = null

        if (book != null) {
            val loadResult: Pair<PdfRenderSession?, String?> = withContext(Dispatchers.IO) {
                try {
                    val uri = android.net.Uri.parse(book.uriString)
                    val session = PdfRenderSession(context, uri)
                    if (session.pageCount > 0) {
                        session to null
                    } else {
                        session.close()
                        null to "Could not parse PDF file pages."
                    }
                } catch (e: Exception) {
                    null to "Error loading PDF file: ${e.message}"
                }
            }

            renderSession = loadResult.first
            loadError = loadResult.second
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            renderSession?.close()
        }
    }

    val book = bookState
    if (book == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val errorMessage = loadError
    if (errorMessage != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(64.dp))
                Spacer(modifier = Modifier.height(16.dp))
                Text(errorMessage, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(24.dp))
                Button(onClick = onBack) {
                    Text("Go Back")
                }
            }
        }
        return
    }

    val session = renderSession
    if (session == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    "Opening native PDF reader...",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                )
            }
        }
        return
    }

    // Scroll state initialized at the book's auto-saved currentPage position.
    val startPage = book.currentPage.coerceIn(0, (session.pageCount - 1).coerceAtLeast(0))
    val lazyListState = rememberLazyListState(initialFirstVisibleItemIndex = startPage)
    
    val firstVisiblePage = lazyListState.firstVisibleItemIndex
    LaunchedEffect(lazyListState, book.id, session.pageCount) {
        snapshotFlow { lazyListState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { page ->
                if (page in 0 until session.pageCount) {
                    viewModel.updateReadingPosition(book.id, page, session.pageCount)
                }
            }
    }

    var showAddNoteDialogPage by remember { mutableStateOf<Int?>(null) }
    var showAllNotesDialog by remember { mutableStateOf(false) }
    var isFullViewMode by remember { mutableStateOf(false) }
    var rotationAngle by remember { mutableStateOf(0f) }
    var globalZoomScale by remember { mutableStateOf(1f) }

    Scaffold(
        modifier = modifier,
        topBar = {
            if (!isFullViewMode) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = book.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Page ${firstVisiblePage + 1} of ${session.pageCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("back_to_dashboard")) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Go back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        },
        bottomBar = {
            if (!isFullViewMode) {
                Surface(
                    tonalElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        // Slider to scrub pages instantly
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Page ${firstVisiblePage + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Slider(
                                value = firstVisiblePage.toFloat(),
                                onValueChange = { pageVal ->
                                    coroutineScope.launch {
                                        lazyListState.scrollToItem(pageVal.toInt())
                                    }
                                },
                                valueRange = 0f..(session.pageCount - 1).coerceAtLeast(0).toFloat(),
                                modifier = Modifier.weight(1f).testTag("page_slider")
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "${session.pageCount}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }

                        Divider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )

                        // Primary reading actions.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Page Annotations list with badge
                            IconButton(onClick = { showAllNotesDialog = true }, modifier = Modifier.testTag("list_notes_button")) {
                                BadgedBox(
                                    badge = {
                                        if (annotations.isNotEmpty()) {
                                            Badge { Text(annotations.size.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.MenuBook, contentDescription = "Page Annotations list")
                                }
                            }

                            IconButton(
                                onClick = {
                                    coroutineScope.launch {
                                        lazyListState.animateScrollToItem((firstVisiblePage - 1).coerceAtLeast(0))
                                    }
                                },
                                enabled = firstVisiblePage > 0,
                                modifier = Modifier.testTag("previous_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = "Previous page",
                                    tint = if (firstVisiblePage > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                )
                            }

                            // Mark Completed Toggle state
                            IconButton(
                                onClick = { viewModel.toggleBookCompleted(book) },
                                modifier = Modifier.testTag("toggle_complete_icon")
                            ) {
                                Icon(
                                    imageVector = if (book.isCompleted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = "Toggle Complete",
                                    tint = if (book.isCompleted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }

                            // Add note button for current page
                            IconButton(
                                onClick = { showAddNoteDialogPage = firstVisiblePage },
                                modifier = Modifier.testTag("floating_annotate_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Add progress annotation"
                                )
                            }

                            IconButton(
                                onClick = {
                                    coroutineScope.launch {
                                        lazyListState.animateScrollToItem((firstVisiblePage + 1).coerceAtMost(session.pageCount - 1))
                                    }
                                },
                                enabled = firstVisiblePage < session.pageCount - 1,
                                modifier = Modifier.testTag("next_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Next page",
                                    tint = if (firstVisiblePage < session.pageCount - 1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {

                            // Rotate button
                            IconButton(
                                onClick = { rotationAngle = (rotationAngle + 90f) % 360f },
                                modifier = Modifier.testTag("rotate_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RotateRight,
                                    contentDescription = "Rotate PDF page"
                                )
                            }

                            // Zoom Out button
                            IconButton(
                                onClick = { globalZoomScale = (globalZoomScale - 0.25f).coerceIn(1f, 4f) },
                                enabled = globalZoomScale > 1f,
                                modifier = Modifier.testTag("zoom_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomOut,
                                    contentDescription = "Zoom Out",
                                    tint = if (globalZoomScale > 1f) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                )
                            }

                            // Zoom In button
                            IconButton(
                                onClick = { globalZoomScale = (globalZoomScale + 0.25f).coerceIn(1f, 4f) },
                                enabled = globalZoomScale < 4f,
                                modifier = Modifier.testTag("zoom_in_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomIn,
                                    contentDescription = "Zoom In",
                                    tint = if (globalZoomScale < 4f) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                )
                            }

                            // Zoom Reset button (only shown if zoomed)
                            if (globalZoomScale > 1f) {
                                IconButton(
                                    onClick = { globalZoomScale = 1f },
                                    modifier = Modifier.testTag("zoom_reset_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ZoomOutMap,
                                        contentDescription = "Reset Zoom to Fit",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            // Full Screen Mode button
                            IconButton(
                                onClick = { isFullViewMode = true },
                                modifier = Modifier.testTag("enter_full_view_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fullscreen,
                                    contentDescription = "Enter full view mode"
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.95f))
                .then(
                    if (isFullViewMode) {
                        Modifier // bypass padding to let content bleed fullscreen
                    } else {
                        Modifier.padding(innerPadding)
                    }
                )
        ) {
            val horizontalPagePadding = if (isFullViewMode) 0.dp else 12.dp
            val verticalPagePadding = if (isFullViewMode) 0.dp else 12.dp
            val targetWidthPx = with(LocalDensity.current) {
                (constraints.maxWidth - (horizontalPagePadding * 2).roundToPx()).coerceAtLeast(1)
            }
            
            LazyColumn(
                state = lazyListState,
                modifier = Modifier
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = horizontalPagePadding, vertical = verticalPagePadding),
                verticalArrangement = Arrangement.spacedBy(if (isFullViewMode) 0.dp else 16.dp)
            ) {
                itemsIndexed((0 until session.pageCount).toList()) { _, pageIndex ->
                    // Gather page wise annotations
                    val pageAnnotations = annotations.filter { it.pageIndex == pageIndex }
                    
                    PdfPage(
                        session = session,
                        pageIndex = pageIndex,
                        targetWidthPx = targetWidthPx,
                        annotations = pageAnnotations,
                        rotationAngle = rotationAngle,
                        isFullViewMode = isFullViewMode,
                        globalZoomScale = globalZoomScale,
                        onToggleFullView = { isFullViewMode = !isFullViewMode },
                        onAddAnnotation = { showAddNoteDialogPage = pageIndex },
                        onDeleteAnnotation = { viewModel.deleteAnnotation(it) }
                    )
                }
            }

            // Elegant, floating overlays in full view mode so readers can annotate and navigate seamlessly!
            if (isFullViewMode) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 24.dp)
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Page progress indicator
                    Card(
                        modifier = Modifier.testTag("full_view_page_indicator"),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Text(
                            text = "Page ${firstVisiblePage + 1} of ${session.pageCount}",
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                        )
                    }

                    // Floating action pill controls (placed ergonomically at the bottom center!)
                    Card(
                        modifier = Modifier.testTag("full_view_overlay_controls"),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = { isFullViewMode = false },
                                modifier = Modifier.size(36.dp).testTag("exit_full_screen_overlay")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FullscreenExit,
                                    contentDescription = "Exit Immersive View",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    coroutineScope.launch {
                                        lazyListState.animateScrollToItem((firstVisiblePage - 1).coerceAtLeast(0))
                                    }
                                },
                                enabled = firstVisiblePage > 0,
                                modifier = Modifier.size(36.dp).testTag("previous_page_overlay")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = "Previous page",
                                    tint = if (firstVisiblePage > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                             
                            IconButton(
                                onClick = { rotationAngle = (rotationAngle + 90f) % 360f },
                                modifier = Modifier.size(36.dp).testTag("rotate_page_overlay")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RotateRight,
                                    contentDescription = "Rotate pages",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    coroutineScope.launch {
                                        lazyListState.animateScrollToItem((firstVisiblePage + 1).coerceAtMost(session.pageCount - 1))
                                    }
                                },
                                enabled = firstVisiblePage < session.pageCount - 1,
                                modifier = Modifier.size(36.dp).testTag("next_page_overlay")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Next page",
                                    tint = if (firstVisiblePage < session.pageCount - 1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = { showAddNoteDialogPage = firstVisiblePage },
                                modifier = Modifier.size(36.dp).testTag("add_annotation_overlay")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Add progress annotation",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {

                            // Zoom Out (floating overlay)
                            IconButton(
                                onClick = { globalZoomScale = (globalZoomScale - 0.25f).coerceIn(1f, 4f) },
                                enabled = globalZoomScale > 1f,
                                modifier = Modifier.size(36.dp).testTag("zoom_out_overlay")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomOut,
                                    contentDescription = "Zoom Out",
                                    tint = if (globalZoomScale > 1f) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Percentage indicator (floating overlay)
                            if (globalZoomScale > 1f) {
                                Text(
                                    text = "${(globalZoomScale * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                            }

                            // Zoom In (floating overlay)
                            IconButton(
                                onClick = { globalZoomScale = (globalZoomScale + 0.25f).coerceIn(1f, 4f) },
                                enabled = globalZoomScale < 4f,
                                modifier = Modifier.size(36.dp).testTag("zoom_in_overlay")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomIn,
                                    contentDescription = "Zoom In",
                                    tint = if (globalZoomScale < 4f) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Zoom Reset (floating overlay)
                            if (globalZoomScale > 1f) {
                                IconButton(
                                    onClick = { globalZoomScale = 1f },
                                    modifier = Modifier.size(36.dp).testTag("zoom_reset_overlay")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ZoomOutMap,
                                        contentDescription = "Reset Zoom to Fit",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Modal to write a note
    showAddNoteDialogPage?.let { pageIdx ->
        AddNoteDialog(
            pageIndex = pageIdx,
            onDismiss = { showAddNoteDialogPage = null },
            onSave = { noteText, noteColor ->
                viewModel.saveAnnotation(book.id, pageIdx, noteText, noteColor)
                showAddNoteDialogPage = null
            }
        )
    }

    // Dialog showing index list of all book notes/history allowing lightning navigation
    if (showAllNotesDialog) {
        AllNotesDialog(
            annotations = annotations,
            onDismiss = { showAllNotesDialog = false },
            onNavigateTargetPage = { pageIdx ->
                showAllNotesDialog = false
                coroutineScope.launch {
                    lazyListState.animateScrollToItem(pageIdx)
                }
            },
            onDelete = { viewModel.deleteAnnotation(it) }
        )
    }
}

@Composable
fun PdfPage(
    session: PdfRenderSession,
    pageIndex: Int,
    targetWidthPx: Int,
    annotations: List<AnnotationEntity>,
    rotationAngle: Float = 0f,
    isFullViewMode: Boolean = false,
    globalZoomScale: Float = 1f,
    onToggleFullView: () -> Unit,
    onAddAnnotation: () -> Unit,
    onDeleteAnnotation: (AnnotationEntity) -> Unit
) {
    // Generate page image off-the-thread
    val bitmapState = produceState<Bitmap?>(initialValue = null, pageIndex, targetWidthPx) {
        value = withContext(Dispatchers.IO) {
            session.renderPage(pageIndex, targetWidthPx)
        }
    }

    // Sync local scaling factor with the global scale; can be pinched/double-tapped independently too!
    var localScale by remember(globalZoomScale) { mutableStateOf(globalZoomScale) }
    var offset by remember(globalZoomScale) { mutableStateOf(Offset.Zero) }

    val doubleTapModifier = Modifier.pointerInput(isFullViewMode, globalZoomScale) {
        detectTapGestures(
            onDoubleTap = {
                if (localScale > 1f) {
                    localScale = 1f
                    offset = Offset.Zero
                } else {
                    localScale = 2.2f
                    offset = Offset.Zero
                }
            },
            onTap = {
                if (isFullViewMode) {
                    onToggleFullView()
                }
            }
        )
    }

    val transformModifier = Modifier.pointerInput(rotationAngle) {
        val widthPx = size.width
        val heightPx = size.height
        detectZoomAndPanGestures(shouldConsumePan = { localScale > 1.05f }) { _, pan: Offset, zoom: Float ->
            localScale = (localScale * zoom).coerceIn(1f, 5f)
            if (localScale > 1f) {
                // Approximate max translation offsets so we don't drag way out of screen borders
                val maxX = (localScale - 1f) * widthPx / 2f
                val maxY = (localScale - 1f) * heightPx / 2f
                offset = Offset(
                    x = (offset.x + pan.x * localScale).coerceIn(-maxX, maxX),
                    y = (offset.y + pan.y * localScale).coerceIn(-maxY, maxY)
                )
            } else {
                offset = Offset.Zero
            }
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pdf_page_card_$pageIndex"),
        colors = CardDefaults.cardColors(
            containerColor = if (isFullViewMode) Color.Transparent else MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(if (isFullViewMode) 0.dp else 8.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isFullViewMode) 0.dp else 2.dp)
    ) {
        Column {
            if (!isFullViewMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Ref. Page ${pageIndex + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    IconButton(onClick = onAddAnnotation, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Default.AddComment,
                            contentDescription = "Annotate",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (rotationAngle % 180f != 0f) {
                        val bitmap = bitmapState.value
                        val baseRatio = if (bitmap != null) {
                            bitmap.width.toFloat() / bitmap.height.toFloat()
                        } else {
                            0.707f
                        }
                        1f / baseRatio
                    } else {
                        val bitmap = bitmapState.value
                        if (bitmap != null) {
                            bitmap.width.toFloat() / bitmap.height.toFloat()
                        } else 0.707f
                    })
                    .background(Color.White)
                    .clipToBounds()
                    .then(doubleTapModifier)
                    .then(transformModifier),
                contentAlignment = Alignment.Center
            ) {
                val bMap = bitmapState.value
                if (bMap != null) {
                    Image(
                        bitmap = bMap.asImageBitmap(),
                        contentDescription = "PDF Page View ${pageIndex + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = localScale
                                scaleY = localScale
                                rotationZ = rotationAngle
                                translationX = offset.x
                                translationY = offset.y
                            }
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Rendering native layout...", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    }
                }
            }

            // On page annotations display (only visible when not in full view to hide textual distractions)
            if (annotations.isNotEmpty() && !isFullViewMode) {
                Spacer(modifier = Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.05f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    annotations.forEach { ann ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(Color(ann.highlightColor), RoundedCornerShape(5.dp))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = ann.note,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onDeleteAnnotation(ann) }, modifier = Modifier.size(24.dp)) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Delete Annotation",
                                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.6f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddNoteDialog(
    pageIndex: Int,
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit
) {
    var noteText by remember { mutableStateOf("") }
    
    // Warm, beautiful highlighter colors! (using fully opaque soft pastel alphas)
    val colorOptions = listOf(
        0xFFFFEF99, // Golden yellow
        0xFFCFFF99, // Green tea pastel
        0xFFFF9999, // Soft Coral
        0xFF99D6FF, // Cloud Blue
        0xFFEBA3FF  // Light Lavender
    )
    var selectedColorIdx by remember { mutableStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Annotate Page ${pageIndex + 1}") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Write note / annotation text") },
                    modifier = Modifier.fillMaxWidth().testTag("annotation_input_field"),
                    maxLines = 4,
                    minLines = 2
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Pick Category Color tag:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    colorOptions.forEachIndexed { idx, col ->
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(
                                    Color(col),
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .clickable { selectedColorIdx = idx }
                                .padding(2.dp)
                        ) {
                            if (selectedColorIdx == idx) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.2f), RoundedCornerShape(18.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(noteText, colorOptions[selectedColorIdx].toInt()) },
                enabled = noteText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.testTag("save_annotation_confirm")
            ) {
                Text("Save Note")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun AllNotesDialog(
    annotations: List<AnnotationEntity>,
    onDismiss: () -> Unit,
    onNavigateTargetPage: (Int) -> Unit,
    onDelete: (AnnotationEntity) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.8f)
                .testTag("all_notes_dialog"),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Book Outline & Notes",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close Outline")
                    }
                }
                
                if (annotations.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(Icons.Default.EditCalendar, contentDescription = null, modifier = Modifier.size(48.dp), tint = Color.Gray.copy(alpha = 0.6f))
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                "No annotations saved yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.Gray,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(annotations) { _, ann ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onNavigateTargetPage(ann.pageIndex) },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(16.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Tag indicator
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .background(Color(ann.highlightColor), RoundedCornerShape(6.dp))
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "On Page ${ann.pageIndex + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = ann.note,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    
                                    IconButton(onClick = { onDelete(ann) }, modifier = Modifier.size(32.dp)) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Remove",
                                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.5f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

suspend fun PointerInputScope.detectZoomAndPanGestures(
    shouldConsumePan: () -> Boolean,
    onGesture: (centroid: Offset, pan: Offset, zoom: Float) -> Unit
) {
    awaitEachGesture {
        var zoom = 1f
        var pan = Offset.Zero
        var pastTouchThreshold = false
        val touchSlop = viewConfiguration.touchSlop

        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            val canceled = event.changes.any { it.isConsumed }
            if (!canceled) {
                val zoomChange = event.calculateZoom()
                val panChange = event.calculatePan()

                if (!pastTouchThreshold) {
                    zoom *= zoomChange
                    pan += panChange

                    val centroidSize = event.calculateCentroidSize(useCurrent = false)
                    val zoomMotion = abs(1 - zoom) * centroidSize
                    val panMotion = pan.getDistance()

                    if (zoomMotion > touchSlop || panMotion > touchSlop) {
                        pastTouchThreshold = true
                    }
                }

                if (pastTouchThreshold) {
                    val centroid = event.calculateCentroid(useCurrent = false)
                    if (zoomChange != 1f || panChange != Offset.Zero) {
                        onGesture(centroid, panChange, zoomChange)
                    }
                    event.changes.forEach {
                        if (it.positionChanged()) {
                            // Only consume dragging/zooming pointers if we're zooming (multi-finger),
                            // or if we are already zoomed in (localScale > 1.05f) to allow pan dragging.
                            // Otherwise, allow normal parent scrolling!
                            if (event.changes.size > 1 || shouldConsumePan()) {
                                it.consume()
                            }
                        }
                    }
                }
            }
        } while (!canceled && event.changes.any { it.pressed })
    }
}
