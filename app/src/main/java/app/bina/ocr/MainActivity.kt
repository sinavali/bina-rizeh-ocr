package app.bina.ocr

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.bina.ocr.archive.ArchiveEntry
import app.bina.ocr.archive.ArchiveStore
import app.bina.ocr.export.DocumentExporter
import app.bina.ocr.documents.DocumentRenderer
import app.bina.ocr.model.ModelDownloader
import app.bina.ocr.model.ModelValidator
import app.bina.ocr.model.MicroscopyOcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BinaApp() }
    }
}

private data class ScanItem(val uri: Uri, val name: String, val kind: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BinaApp() {
    val context = LocalContext.current
    val downloader = remember(context) { ModelDownloader(context) }
    val archiveStore = remember(context) { ArchiveStore(context) }
    val documentRenderer = remember(context) { DocumentRenderer(context.contentResolver) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var selectedModel by remember { mutableStateOf("Microscopy · LiteRT") }
    var selectedTab by remember { mutableIntStateOf(0) }
    var currentDocument by remember { mutableStateOf<ScanItem?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pdfPageCount by remember { mutableIntStateOf(0) }
    var pdfPageIndex by remember { mutableIntStateOf(0) }
    var archiveEntries by remember { mutableStateOf(archiveStore.list()) }
    var editingEntry by remember { mutableStateOf<ArchiveEntry?>(null) }
    var editorText by remember { mutableStateOf("") }
    var editorTitle by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf(false) }
    var ocrRunning by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf(downloader.isInstalled(ModelDownloader.MICROSCOPY)) }
    var progress by remember { mutableFloatStateOf(0f) }
    var progressLabel by remember { mutableStateOf("") }
    var exportEntry by remember { mutableStateOf<ArchiveEntry?>(null) }

    val pickDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val displayName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Document"
            val mimeType = context.contentResolver.getType(uri)
            val isPdf = mimeType == "application/pdf" || displayName.endsWith(".pdf", ignoreCase = true)
            val selected = ScanItem(
                uri,
                displayName,
                if (isPdf) "pdf" else mimeType?.substringAfter('/') ?: displayName.substringAfterLast('.', "image")
            )
            currentDocument = selected
            editingEntry = null
            editorTitle = selected.name
            editorText = ""
            previewBitmap = null
            pdfPageIndex = 0
            scope.launch {
                try {
                    pdfPageCount = if (selected.kind.equals("pdf", ignoreCase = true)) {
                        documentRenderer.pdfPageCount(uri)
                    } else 1
                    previewBitmap = if (selected.kind.equals("pdf", ignoreCase = true)) {
                        if (pdfPageCount > 0) documentRenderer.renderPdfPage(uri, 0) else null
                    } else {
                        documentRenderer.renderImage(uri)
                    }
                } catch (error: Exception) {
                    snackbar.showSnackbar(error.message ?: "Could not preview document")
                }
            }
        }
    }
    val saveMarkdown = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        val entry = exportEntry
        if (uri != null && entry != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                it.write(DocumentExporter.markdown(entry))
            } ?: error("Cannot open destination")
        }.onFailure { scope.launch { snackbar.showSnackbar(it.message ?: "Markdown export failed") } }
    }
    val saveDocx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document")) { uri ->
        val entry = exportEntry
        if (uri != null && entry != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.use {
                DocumentExporter.docx(entry, it)
            } ?: error("Cannot open destination")
        }.onFailure { scope.launch { snackbar.showSnackbar(it.message ?: "DOCX export failed") } }
    }

    MaterialTheme(colorScheme = lightColorScheme()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(if (selectedTab == 3) "Text editor" else "Bina OCR")
                            Text("Persian document reader", style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    actions = {
                        if (selectedTab != 3) IconButton(onClick = { selectedTab = 1 }) {
                            Icon(Icons.Default.Archive, "Archive")
                        }
                    }
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Icon(Icons.Default.DocumentScanner, null) }, label = { Text("Scan") })
                    NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, icon = { Icon(Icons.Default.Archive, null) }, label = { Text("Archive") })
                    NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Models") })
                }
            }
        ) { padding ->
            when (selectedTab) {
                0 -> LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        Text("New scan", style = MaterialTheme.typography.headlineMedium)
                        Text("Import a photo or PDF. Documents stay on this device.", style = MaterialTheme.typography.bodyMedium)
                    }
                    item {
                        Card {
                            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Selected model", style = MaterialTheme.typography.titleMedium)
                                Text(selectedModel, style = MaterialTheme.typography.bodyLarge)
                                Text(if (installed) "Microscopy model installed" else "Download the model once to use it offline.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = { pickDocument.launch(arrayOf("image/*", "application/pdf")) },
                            modifier = Modifier.fillMaxWidth().height(64.dp)
                        ) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Choose image or PDF")
                        }
                    }
                    currentDocument?.let { doc ->
                        item {
                            Card {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(doc.name, style = MaterialTheme.typography.titleMedium)
                                    Text(doc.kind.uppercase(), style = MaterialTheme.typography.labelSmall)
                                    previewBitmap?.let { bitmap ->
                                        Image(
                                            bitmap = bitmap.asImageBitmap(),
                                            contentDescription = "Selected document preview",
                                            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                                            contentScale = ContentScale.Fit
                                        )
                                    }
                                    if (doc.kind.equals("pdf", ignoreCase = true) && pdfPageCount > 1) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TextButton(
                                                enabled = pdfPageIndex > 0,
                                                onClick = {
                                                    val next = pdfPageIndex - 1
                                                    pdfPageIndex = next
                                                    scope.launch {
                                                        previewBitmap = documentRenderer.renderPdfPage(doc.uri, next)
                                                    }
                                                }
                                            ) { Text("Previous") }
                                            Text("Page ${pdfPageIndex + 1} of $pdfPageCount", style = MaterialTheme.typography.labelMedium)
                                            TextButton(
                                                enabled = pdfPageIndex < pdfPageCount - 1,
                                                onClick = {
                                                    val next = pdfPageIndex + 1
                                                    pdfPageIndex = next
                                                    scope.launch {
                                                        previewBitmap = documentRenderer.renderPdfPage(doc.uri, next)
                                                    }
                                                }
                                            ) { Text("Next") }
                                        }
                                    }
                                    Button(
                                        enabled = installed && !ocrRunning && previewBitmap != null,
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = {
                                            val bitmap = previewBitmap
                                            if (bitmap != null) {
                                                ocrRunning = true
                                                scope.launch {
                                                    try {
                                                        val result = withContext(Dispatchers.IO) {
                                                            MicroscopyOcrEngine(
                                                                File(File(context.filesDir, "models"), "microscopy"),
                                                                singleDetector = false
                                                            ).use { it.recognize(bitmap) }
                                                        }
                                                        editorTitle = doc.name
                                                        editorText = result.text
                                                        editingEntry = null
                                                        selectedTab = 3
                                                        snackbar.showSnackbar("Recognized " + result.lines.size + " lines with " + result.detector + " detector.")
                                                    } catch (error: Exception) {
                                                        snackbar.showSnackbar(error.message ?: "OCR failed.")
                                                    } finally {
                                                        ocrRunning = false
                                                    }
                                                }
                                            }
                                        }
                                    ) { Text(if (ocrRunning) "Recognizing…" else "Run OCR") }
                                    if (!installed) Text("Download Microscopy in Models before running OCR.", style = MaterialTheme.typography.bodySmall)
                                    OutlinedButton(
                                        onClick = { editorTitle = doc.name; editorText = ""; editingEntry = null; selectedTab = 3 },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.Edit, null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Open text editor")
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text("Recent documents", style = MaterialTheme.typography.titleLarge)
                        if (archiveEntries.isEmpty()) Text("Completed scans will appear here.", style = MaterialTheme.typography.bodyMedium)
                        else archiveEntries.take(3).forEach { entry ->
                            TextButton(onClick = {
                                editingEntry = entry
                                editorTitle = entry.title
                                editorText = entry.text
                                selectedTab = 3
                            }) { Text(entry.title) }
                        }
                    }
                }
                1 -> LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item { Text("Archive", style = MaterialTheme.typography.headlineMedium) }
                    if (archiveEntries.isEmpty()) item { Text("No saved documents yet.") }
                    items(archiveEntries, key = { it.id }) { entry ->
                        Card {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(entry.title, style = MaterialTheme.typography.titleMedium)
                                Text("${entry.modelId} · ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(entry.createdAt))}", style = MaterialTheme.typography.labelSmall)
                                Text(entry.text.take(180), style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = {
                                        editingEntry = entry
                                        editorTitle = entry.title
                                        editorText = entry.text
                                        selectedTab = 3
                                    }) { Text("Edit") }
                                    TextButton(onClick = {
                                        exportEntry = entry
                                        saveMarkdown.launch("${entry.title}.md")
                                    }) { Text("Markdown") }
                                    TextButton(onClick = {
                                        exportEntry = entry
                                        saveDocx.launch("${entry.title}.docx")
                                    }) { Text("DOCX") }
                                    IconButton(onClick = {
                                        archiveStore.delete(entry.id)
                                        archiveEntries = archiveStore.list()
                                    }) { Icon(Icons.Default.Delete, "Delete") }
                                }
                            }
                        }
                    }
                }
                2 -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Model library", style = MaterialTheme.typography.headlineMedium)
                    listOf("Rizeh", "Koochik", "Microscopy · LiteRT").forEach { model ->
                        Card(onClick = { selectedModel = model }) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = selectedModel == model, onClick = { selectedModel = model })
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(model, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (model.startsWith("Microscopy")) "LiteRT · model download available" else "Python reference · Android port pending",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                    Text(if (installed) "Microscopy is installed and available offline." else "Microscopy model files are downloaded from the pinned Hugging Face revision.", style = MaterialTheme.typography.bodySmall)
                    if (downloading) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Text(progressLabel, style = MaterialTheme.typography.labelSmall)
                    }
                    Button(
                        enabled = !downloading && !installed,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            downloading = true
                            progress = 0f
                            scope.launch {
                                try {
                                    val modelDirectory = downloader.download(ModelDownloader.MICROSCOPY) { file, done, total ->
                                        if (total > 0) progress = (done.toFloat() / total).coerceIn(0f, 1f)
                                        progressLabel = "$file · ${done / (1024 * 1024)} MB"
                                    }
                                    ModelValidator.validate(context, modelDirectory)
                                    installed = true
                                    snackbar.showSnackbar("Microscopy model downloaded and validated.")
                                } catch (error: Exception) {
                                    snackbar.showSnackbar(error.message ?: "Model download failed.")
                                } finally {
                                    downloading = false
                                }
                            }
                        }
                    ) { Text(if (installed) "Model installed" else if (downloading) "Downloading…" else "Download Microscopy model") }
                    Text("Rizeh and Koochik need native runtime ports before they can run on Android.", style = MaterialTheme.typography.bodySmall)
                }
                else -> Column(
                    Modifier.fillMaxSize().padding(padding).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(editorTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "OCR engine integration is pending. This editor supports manual text entry and later correction.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = editorText,
                        onValueChange = { editorText = it },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        placeholder = { Text("Text will appear here after OCR…") },
                        minLines = 8
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { selectedTab = 0 }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        Button(
                            enabled = editorText.isNotBlank(),
                            onClick = {
                                val existing = editingEntry
                                val saved = if (existing == null) {
                                    archiveStore.create(
                                        editorTitle.ifBlank { "Untitled" },
                                        currentDocument?.uri?.toString().orEmpty(),
                                        editorText,
                                        selectedModel
                                    )
                                } else {
                                    existing.copy(title = editorTitle, text = editorText).also(archiveStore::save)
                                }
                                archiveEntries = archiveStore.list()
                                editingEntry = saved
                                scope.launch { snackbar.showSnackbar("Saved to this device.") }
                                selectedTab = 1
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Save to archive") }
                    }
                }
            }
        }
    }
}
