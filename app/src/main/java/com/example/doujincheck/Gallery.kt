package com.example.doujincheck

import android.graphics.BitmapFactory
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.doujincheck.db.DatabaseManager
import com.example.doujincheck.db.DoujinDocument
import com.example.doujincheck.db.DoujinDocument_
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

private const val TAG = "Gallery"
private const val PAGE_SIZE = 24

private enum class SortOrder {
    ID,
    TITLE_ALPHABETICAL,
    TITLE_REVERSE
}

private data class GalleryItem(
    val file: File,
    val document: DoujinDocument?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Gallery(
    onNavigateBack: () -> Unit,
    onNavigateCamera: () -> Unit,
    isDatabaseFull: Boolean = false,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Target folder inside app internal storage for gallery pictures
    val galleryFolder = remember(context) {
        File(context.filesDir, "pictures").apply {
            if (!exists()) {
                mkdirs()
            }
        }
    }

    var refreshTrigger by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTrigger++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var sortOrder by remember { mutableStateOf(SortOrder.ID) }
    var selectedGenreFilter by remember { mutableStateOf<String?>(null) }
    var selectedArtistFilter by remember { mutableStateOf<String?>(null) }
    var selectedParodyFilter by remember { mutableStateOf<String?>(null) }
    var selectedTitleStatusFilter by remember { mutableStateOf<String?>(null) }

    var galleryItems by remember { mutableStateOf<List<GalleryItem>>(emptyList()) }
    var uniqueGenres by remember { mutableStateOf<List<String>>(emptyList()) }
    var uniqueArtists by remember { mutableStateOf<List<String>>(emptyList()) }
    var uniqueParodies by remember { mutableStateOf<List<String>>(emptyList()) }

    var editingFile by remember { mutableStateOf<File?>(null) }
    var editingDocument by remember { mutableStateOf<DoujinDocument?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    var currentPage by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshTrigger) {
        withContext(Dispatchers.IO) {
            val allDocs = DatabaseManager.doujinBox.all
            uniqueGenres = allDocs.flatMap { it.genre }.filter { it.isNotBlank() }.distinct().sorted()
            uniqueArtists = allDocs.flatMap { it.artist }.filter { it.isNotBlank() }.distinct().sorted()
            uniqueParodies = allDocs.flatMap { it.parody }.filter { it.isNotBlank() }.distinct().sorted()
        }
    }

    LaunchedEffect(galleryFolder, refreshTrigger, sortOrder, selectedGenreFilter, selectedArtistFilter, selectedParodyFilter, selectedTitleStatusFilter) {
        val items = withContext(Dispatchers.IO) {
            val files = galleryFolder.listFiles { file ->
                file.isFile && (file.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp"))
            }?.toList() ?: emptyList()

            val allDocs = DatabaseManager.doujinBox.all
            val docMap = allDocs.associateBy { File(it.imageLink).absolutePath }

            files.map { file ->
                GalleryItem(file = file, document = docMap[file.absolutePath] ?: findDocumentForFile(file))
            }
        }

        val filtered = items.filter { item ->
            val doc = item.document
            val genreMatch = when (selectedGenreFilter) {
                null -> true
                "" -> doc == null || doc.genre.isEmpty()
                else -> doc != null && doc.genre.contains(selectedGenreFilter)
            }
            val artistMatch = when (selectedArtistFilter) {
                null -> true
                "" -> doc == null || doc.artist.isEmpty()
                else -> doc != null && doc.artist.contains(selectedArtistFilter)
            }
            val parodyMatch = when (selectedParodyFilter) {
                null -> true
                "" -> doc == null || doc.parody.isEmpty()
                else -> doc != null && doc.parody.contains(selectedParodyFilter)
            }
            val titleStatusMatch = when (selectedTitleStatusFilter) {
                null -> true
                "UNTITLED" -> isGeneratedOrEmptyTitle(doc?.title)
                "NAMED" -> !isGeneratedOrEmptyTitle(doc?.title)
                else -> true
            }
            genreMatch && artistMatch && parodyMatch && titleStatusMatch
        }

        val sorted = when (sortOrder) {
            SortOrder.ID -> filtered.sortedBy { it.document?.id ?: Long.MAX_VALUE }
            SortOrder.TITLE_ALPHABETICAL -> filtered.sortedBy { it.document?.title?.lowercase() ?: it.file.name.lowercase() }
            SortOrder.TITLE_REVERSE -> filtered.sortedByDescending { it.document?.title?.lowercase() ?: it.file.name.lowercase() }
        }

        galleryItems = sorted
    }

    val totalPages = if (galleryItems.isEmpty()) 0 else (galleryItems.size + PAGE_SIZE - 1) / PAGE_SIZE

    // Ensure currentPage is within valid bounds
    LaunchedEffect(galleryItems) {
        if (currentPage >= totalPages && totalPages > 0) {
            currentPage = totalPages - 1
        } else if (totalPages == 0) {
            currentPage = 0
        }
    }

    val currentItems = if (galleryItems.isEmpty()) {
        emptyList()
    } else {
        galleryItems.drop(currentPage * PAGE_SIZE).take(PAGE_SIZE)
    }

    // Thumbnail cache: pageIndex -> Map<File, ImageBitmap?>
    val pageThumbnailsCache = remember { mutableStateMapOf<Int, Map<File, ImageBitmap?>>() }
    var loadingPages by remember { mutableStateOf(setOf<Int>()) }

    val windowPages = AppSettings.slidingWindowPages

    // Load thumbnails for current page and N pages before/after, evicting pages outside window
    LaunchedEffect(currentPage, galleryItems, refreshTrigger, windowPages) {
        if (galleryItems.isEmpty()) return@LaunchedEffect

        val startPage = max(0, currentPage - windowPages)
        val endPage = min(totalPages - 1, currentPage + windowPages)

        // Evict pages outside [startPage, endPage]
        val keysToRemove = pageThumbnailsCache.keys.filter { it !in startPage..endPage }
        keysToRemove.forEach { pageThumbnailsCache.remove(it) }

        // Load current page immediately if not cached
        if (pageThumbnailsCache[currentPage] == null && currentPage !in loadingPages) {
            loadingPages = loadingPages + currentPage
            val pageFiles = galleryItems.drop(currentPage * PAGE_SIZE).take(PAGE_SIZE).map { it.file }
            val loadedMap = withContext(Dispatchers.IO) {
                pageFiles.associateWith { file ->
                    loadOrGenerateThumbnailForFile(context, file)
                }
            }
            pageThumbnailsCache[currentPage] = loadedMap
            loadingPages = loadingPages - currentPage
        }

        // Load neighboring pages in range [startPage, endPage]
        for (p in startPage..endPage) {
            if (p != currentPage && pageThumbnailsCache[p] == null && p !in loadingPages) {
                launch(Dispatchers.IO) {
                    loadingPages = loadingPages + p
                    val pageFiles = galleryItems.drop(p * PAGE_SIZE).take(PAGE_SIZE).map { it.file }
                    val loadedMap = pageFiles.associateWith { file ->
                        loadOrGenerateThumbnailForFile(context, file)
                    }
                    withContext(Dispatchers.Main) {
                        pageThumbnailsCache[p] = loadedMap
                        loadingPages = loadingPages - p
                    }
                }
            }
        }
    }

    val isCurrentPageLoaded = pageThumbnailsCache.containsKey(currentPage)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Gallery (${galleryItems.size})") },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            BottomAppBar {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Back button on the left
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }

                    // Pagination controls in the middle if totalPages > 1
                    if (totalPages > 1) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = { if (currentPage > 0) currentPage-- },
                                enabled = currentPage > 0
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Previous Page"
                                )
                            }
                            Text(
                                text = "${currentPage + 1} / $totalPages",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            IconButton(
                                onClick = { if (currentPage < totalPages - 1) currentPage++ },
                                enabled = currentPage < totalPages - 1
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Next Page"
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    // Camera button on the right
                    IconButton(
                        onClick = onNavigateCamera,
                        enabled = !isDatabaseFull
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = "Camera"
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Filter & Sort Bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterDropdown(
                            label = "Sort",
                            selectedOption = sortOrder,
                            options = listOf(SortOrder.ID, SortOrder.TITLE_ALPHABETICAL, SortOrder.TITLE_REVERSE),
                            optionLabel = { option ->
                                when (option) {
                                    SortOrder.ID -> "ID"
                                    SortOrder.TITLE_ALPHABETICAL -> "Title A-Z"
                                    SortOrder.TITLE_REVERSE -> "Title Z-A"
                                    null -> "ID"
                                }
                            },
                            onOptionSelected = { if (it != null) sortOrder = it },
                            modifier = Modifier.weight(1f)
                        )

                        FilterDropdown(
                            label = "Title Status",
                            selectedOption = selectedTitleStatusFilter,
                            options = listOf(null, "UNTITLED", "NAMED"),
                            optionLabel = { opt ->
                                when (opt) {
                                    null -> "Title: All"
                                    "UNTITLED" -> "Title: Needs Title"
                                    "NAMED" -> "Title: Named"
                                    else -> "Title: All"
                                }
                            },
                            onOptionSelected = { selectedTitleStatusFilter = it },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterDropdown(
                            label = "Genre",
                            selectedOption = selectedGenreFilter,
                            options = listOf<String?>(null, "") + uniqueGenres,
                            optionLabel = { opt ->
                                when (opt) {
                                    null -> "Genre: All"
                                    "" -> "Genre: None/Empty"
                                    else -> "Genre: $opt"
                                }
                            },
                            onOptionSelected = { selectedGenreFilter = it },
                            modifier = Modifier.weight(1f)
                        )

                        FilterDropdown(
                            label = "Artist",
                            selectedOption = selectedArtistFilter,
                            options = listOf<String?>(null, "") + uniqueArtists,
                            optionLabel = { opt ->
                                when (opt) {
                                    null -> "Artist: All"
                                    "" -> "Artist: None/Empty"
                                    else -> "Artist: $opt"
                                }
                            },
                            onOptionSelected = { selectedArtistFilter = it },
                            modifier = Modifier.weight(1f)
                        )

                        FilterDropdown(
                            label = "Parody",
                            selectedOption = selectedParodyFilter,
                            options = listOf<String?>(null, "") + uniqueParodies,
                            optionLabel = { opt ->
                                when (opt) {
                                    null -> "Parody: All"
                                    "" -> "Parody: None/Empty"
                                    else -> "Parody: $opt"
                                }
                            },
                            onOptionSelected = { selectedParodyFilter = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                if (galleryItems.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "No pictures found",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else if (!isCurrentPageLoaded) {
                    CircularProgressIndicator()
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 120.dp),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(currentItems, key = { it.file.absolutePath }) { item ->
                            val bitmap = pageThumbnailsCache[currentPage]?.get(item.file)

                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable {
                                        coroutineScope.launch {
                                            val document = item.document ?: withContext(Dispatchers.IO) {
                                                findDocumentForFile(item.file)
                                            }
                                            if (document != null) {
                                                saveError = null
                                                editingFile = item.file
                                                editingDocument = document
                                            } else {
                                                val newDoc = DoujinDocument(
                                                    title = item.file.nameWithoutExtension,
                                                    imageLink = item.file.absolutePath
                                                )
                                                DatabaseManager.doujinBox.put(newDoc)
                                                editingFile = item.file
                                                editingDocument = newDoc
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (bitmap != null) {
                                    Image(
                                        bitmap = bitmap,
                                        contentDescription = item.file.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = item.file.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(4.dp)
                                    )
                                }

                                if (isGeneratedOrEmptyTitle(item.document?.title)) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.95f),
                                        shape = RoundedCornerShape(topStart = 8.dp, bottomEnd = 8.dp),
                                        modifier = Modifier.align(Alignment.TopStart)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = null,
                                                modifier = Modifier.size(12.dp),
                                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                                            )
                                            Text(
                                                text = "Needs Title",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer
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

    val currentDocument = editingDocument
    val currentFile = editingFile
    if (currentDocument != null && currentFile != null) {
        EditEntryDialog(
            document = currentDocument,
            isSaving = isSaving,
            isDeleting = isDeleting,
            errorMessage = saveError,
            onDismiss = {
                if (!isSaving && !isDeleting) {
                    editingDocument = null
                    editingFile = null
                    saveError = null
                }
            },
            onSave = { newTitle, newGenre, newArtist, newParody ->
                if (isSaving || isDeleting) return@EditEntryDialog
                isSaving = true
                saveError = null

                val trimmedTitle = normalizeUnicodeText(newTitle)
                val genreList = parseTagList(newGenre)
                val artistList = parseTagList(newArtist)
                val parodyList = parseTagList(newParody)

                coroutineScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val updatedFile = renameFileToTitle(currentFile, trimmedTitle)
                            currentDocument.title = trimmedTitle
                            currentDocument.imageLink = updatedFile.absolutePath
                            currentDocument.genre = genreList
                            currentDocument.artist = artistList
                            currentDocument.parody = parodyList

                            // Regenerate thumbnail for updated file/title if needed
                            val newThumbPath = generateAndSaveThumbnailFromFile(context, updatedFile, trimmedTitle)
                            if (currentDocument.thumbnailLink.isNotBlank()) {
                                val oldThumb = File(currentDocument.thumbnailLink)
                                if (oldThumb.exists()) oldThumb.delete()
                            }
                            currentDocument.thumbnailLink = newThumbPath

                            DatabaseManager.doujinBox.put(currentDocument)
                        }
                        isSaving = false
                        editingDocument = null
                        editingFile = null
                        refreshTrigger++
                        snackbarHostState.showSnackbar("Entry updated")
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to update entry", e)
                        saveError = e.localizedMessage ?: "Failed to update entry."
                        isSaving = false
                    }
                }
            },
            onDelete = {
                if (isSaving || isDeleting) return@EditEntryDialog
                isDeleting = true
                saveError = null

                coroutineScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            if (currentFile.exists() && !currentFile.delete()) {
                                throw IllegalStateException("Failed to delete image file: ${currentFile.name}")
                            }
                            if (currentDocument.thumbnailLink.isNotBlank()) {
                                val thumbFile = File(currentDocument.thumbnailLink)
                                if (thumbFile.exists()) {
                                    thumbFile.delete()
                                }
                            }
                            DatabaseManager.doujinBox.remove(currentDocument.id)
                        }
                        isDeleting = false
                        editingDocument = null
                        editingFile = null
                        refreshTrigger++
                        snackbarHostState.showSnackbar("Entry deleted")
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to delete entry", e)
                        saveError = e.localizedMessage ?: "Failed to delete entry."
                        isDeleting = false
                    }
                }
            }
        )
    }

    BackHandler(enabled = editingDocument == null) {
        onNavigateBack.invoke()
    }
}

@Composable
private fun <T> FilterDropdown(
    label: String,
    selectedOption: T?,
    options: List<T?>,
    optionLabel: (T?) -> String,
    onOptionSelected: (T?) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
        ) {
            Text(
                text = optionLabel(selectedOption),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option), style = MaterialTheme.typography.bodySmall) },
                    onClick = {
                        onOptionSelected(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun EditEntryDialog(
    document: DoujinDocument,
    isSaving: Boolean,
    isDeleting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (title: String, genre: String, artist: String, parody: String) -> Unit,
    onDelete: () -> Unit
) {
    var title by remember(document.id) { mutableStateOf(document.title) }
    var genreInput by remember(document.id) { mutableStateOf(document.genre.joinToString(", ")) }
    var artistInput by remember(document.id) { mutableStateOf(document.artist.joinToString(", ")) }
    var parodyInput by remember(document.id) { mutableStateOf(document.parody.joinToString(", ")) }
    var showDeleteConfirmation by remember(document.id) { mutableStateOf(false) }

    val isBusy = isSaving || isDeleting

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Entry") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    supportingText = {
                        if (isGeneratedOrEmptyTitle(title)) {
                            Text(
                                text = "Generated placeholder title. Enter proper title above.",
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = genreInput,
                    onValueChange = { genreInput = it },
                    label = { Text("Genre") },
                    placeholder = { Text("Separate with , 、 or ，") },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = artistInput,
                    onValueChange = { artistInput = it },
                    label = { Text("Artist") },
                    placeholder = { Text("Separate with , 、 or ，") },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = parodyInput,
                    onValueChange = { parodyInput = it },
                    label = { Text("Parody") },
                    placeholder = { Text("Separate with , 、 or ，") },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { showDeleteConfirmation = true },
                    enabled = !isBusy,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Deleting...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Delete Entry")
                    }
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, genreInput, artistInput, parodyInput) },
                enabled = !isBusy
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...")
                } else {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy
            ) {
                Text("Cancel")
            }
        }
    )

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = {
                if (!isDeleting) showDeleteConfirmation = false
            },
            title = { Text("Delete Image?") },
            text = {
                Text(
                    "This will permanently delete \"${document.title.ifBlank { "this entry" }}\" and its image file."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmation = false
                        onDelete()
                    },
                    enabled = !isDeleting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirmation = false },
                    enabled = !isDeleting
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun loadOrGenerateThumbnailForFile(context: android.content.Context, file: File): ImageBitmap? {
    return try {
        val document = findDocumentForFile(file)
        if (document != null && document.thumbnailLink.isNotBlank()) {
            val thumbFile = File(document.thumbnailLink)
            if (thumbFile.isFile) {
                val bitmap = BitmapFactory.decodeFile(thumbFile.absolutePath)
                if (bitmap != null) {
                    return bitmap.asImageBitmap()
                }
            }
        }

        // Fallback: decode/generate thumbnail from file directly and update document if found
        val bitmap = decodeThumbnailFromFile(file, AppSettings.thumbnailSize)
        if (document != null && bitmap != null) {
            val newThumbPath = generateAndSaveThumbnailFromFile(context, file, document.title.ifBlank { file.nameWithoutExtension })
            document.thumbnailLink = newThumbPath
            DatabaseManager.doujinBox.put(document)
        }
        bitmap
    } catch (e: Exception) {
        Log.e(TAG, "Failed to load thumbnail for ${file.name}", e)
        null
    }
}

private fun decodeThumbnailFromFile(file: File, targetSize: Int): ImageBitmap? {
    return try {
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(file.absolutePath, options)

        val photoWidth = options.outWidth
        val photoHeight = options.outHeight

        var scaleFactor = 1
        if (photoWidth > targetSize || photoHeight > targetSize) {
            val halfWidth = photoWidth / 2
            val halfHeight = photoHeight / 2
            while ((halfWidth / scaleFactor) >= targetSize && (halfHeight / scaleFactor) >= targetSize) {
                scaleFactor *= 2
            }
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = scaleFactor
            inJustDecodeBounds = false
        }
        BitmapFactory.decodeFile(file.absolutePath, decodeOptions)?.asImageBitmap()
    } catch (e: Exception) {
        Log.e(TAG, "Failed to decode thumbnail for ${file.name}", e)
        null
    }
}

private fun findDocumentForFile(file: File): DoujinDocument? {
    return DatabaseManager.doujinBox
        .query(DoujinDocument_.imageLink.equal(file.absolutePath))
        .build()
        .use { it.findFirst() }
}

private fun renameFileToTitle(file: File, title: String): File {
    val sanitized = sanitizeFileName(title)
    if (sanitized.isEmpty()) {
        return file
    }
    val parent = file.parentFile ?: return file
    val extension = file.extension.ifEmpty { "jpg" }

    // If the file already matches the target title (without a new collision), keep it as-is.
    if (file.nameWithoutExtension == sanitized) {
        return file
    }

    var target = File(parent, "$sanitized.$extension")
    var suffix = 1
    while (target.exists() && target.absolutePath != file.absolutePath) {
        target = File(parent, "${sanitized}_$suffix.$extension")
        suffix++
    }

    if (target.absolutePath == file.absolutePath) {
        return file
    }

    if (!file.renameTo(target)) {
        throw IllegalStateException("Failed to rename ${file.name} to ${target.name}")
    }
    return target
}
