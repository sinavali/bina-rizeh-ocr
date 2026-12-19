package app.bina.ocr

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.util.Log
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.bina.ocr.archive.ArchiveEntry
import app.bina.ocr.archive.ArchiveStore
import app.bina.ocr.export.DocumentExporter
import app.bina.ocr.documents.DocumentRenderer
import app.bina.ocr.model.ModelDownloader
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
    var selectedModel by remember { mutableStateOf("میکروسکوپی · LiteRT") }
    var selectedTab by remember { mutableIntStateOf(0) }
    var currentDocument by remember { mutableStateOf<ScanItem?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewLoading by remember { mutableStateOf(false) }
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
            }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "سند"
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
            previewLoading = true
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
                    snackbar.showSnackbar("پیش‌نمایش سند باز نشد. فرمت یا دسترسی فایل را بررسی کنید.")
                } finally {
                    previewLoading = false
                }
            }
        }
    }
    val saveMarkdown = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        val entry = exportEntry
        if (uri != null && entry != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                it.write(DocumentExporter.markdown(entry))
            } ?: error("باز کردن محل ذخیره ممکن نیست.")
        }.onFailure { scope.launch { snackbar.showSnackbar("ذخیرهٔ فایل Markdown انجام نشد.") } }
    }
    val saveDocx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document")) { uri ->
        val entry = exportEntry
        if (uri != null && entry != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.use {
                DocumentExporter.docx(entry, it)
            } ?: error("باز کردن محل ذخیره ممکن نیست.")
        }.onFailure { scope.launch { snackbar.showSnackbar("ذخیرهٔ فایل Word انجام نشد.") } }
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF245B4A), onPrimary = Color.White, secondary = Color(0xFFB36B3C), background = Color(0xFFF7F5F0), surface = Color.White, onSurface = Color(0xFF20231F))) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(if (selectedTab == 3) "ویرایش متن" else "بینای OCR")
                            Text("استخراج متن فارسی از تصویر و PDF", style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    actions = {
                        if (selectedTab != 3) IconButton(onClick = { selectedTab = 1 }) {
                            Icon(Icons.Default.Archive, contentDescription = "رفتن به بایگانی")
                        }
                    }
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Icon(Icons.Default.DocumentScanner, contentDescription = "اسکن") }, label = { Text("اسکن") })
                    NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, icon = { Icon(Icons.Default.Archive, contentDescription = "بایگانی") }, label = { Text("بایگانی") })
                    NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, icon = { Icon(Icons.Default.Settings, contentDescription = "مدل‌ها") }, label = { Text("مدل‌ها") })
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
                        Text("اسکن تازه", style = MaterialTheme.typography.headlineMedium)
                        Text("تصویر یا فایل PDF را انتخاب کنید. پردازش اسناد روی همین دستگاه انجام می‌شود.", style = MaterialTheme.typography.bodyMedium)
                    }
                    item {
                        Card {
                            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("مدل انتخاب‌شده", style = MaterialTheme.typography.titleMedium)
                                Text(selectedModel, style = MaterialTheme.typography.bodyLarge)
                                Text(if (installed) "مدل میکروسکوپی نصب و آمادهٔ اجراست." else "برای استفادهٔ آفلاین، مدل را یک‌بار دریافت کنید.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = { pickDocument.launch(arrayOf("image/*", "application/pdf")) },
                            modifier = Modifier.fillMaxWidth().height(64.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "افزودن سند")
                            Spacer(Modifier.width(8.dp))
                            Text("انتخاب تصویر یا PDF")
                        }
                    }
                    currentDocument?.let { doc ->
                        item {
                            Card {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(doc.name, style = MaterialTheme.typography.titleMedium)
                                    Text(doc.kind.uppercase(), style = MaterialTheme.typography.labelSmall)
                                    if (previewLoading) { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()); Text("در حال آماده‌سازی پیش‌نمایش…", style = MaterialTheme.typography.bodySmall) }
                                    previewBitmap?.let { bitmap ->
                                        Image(
                                            bitmap = bitmap.asImageBitmap(),
                                            contentDescription = "پیش‌نمایش سند انتخاب‌شده",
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
                                            ) { Text("قبلی") }
                                            Text(app.bina.ocr.core.PersianText.normalize("صفحه ${pdfPageIndex + 1} از $pdfPageCount"), style = MaterialTheme.typography.labelMedium)
                                            TextButton(
                                                enabled = pdfPageIndex < pdfPageCount - 1,
                                                onClick = {
                                                    val next = pdfPageIndex + 1
                                                    pdfPageIndex = next
                                                    scope.launch {
                                                        previewBitmap = documentRenderer.renderPdfPage(doc.uri, next)
                                                    }
                                                }
                                            ) { Text("بعدی") }
                                        }
                                    }
                                    Button(
                                        enabled = selectedModel.startsWith("میکروسکوپی") && installed && !ocrRunning && previewBitmap != null,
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
                                                        editorText = app.bina.ocr.core.PersianText.normalize(result.text)
                                                        editingEntry = null
                                                        selectedTab = 3
                                                        snackbar.showSnackbar("${result.lines.size} سطر با موتور ${if (result.detector == "main") "اصلی" else "چاپی"} بازشناسی شد.")
                                                    } catch (error: Exception) {
                                                        Log.e("BinaOCR", "Microscopy OCR inference failed", error)
                                                        val detail = error.message?.take(120)
                                                        snackbar.showSnackbar(if (detail.isNullOrBlank()) "بازشناسی متن انجام نشد. گزارش خطا در گزارش تشخیصی ثبت شد." else "بازشناسی انجام نشد: $detail")
                                                    } finally {
                                                        ocrRunning = false
                                                    }
                                                }
                                            }
                                        }
                                    ) { Text(if (ocrRunning) "در حال بازشناسی…" else "شروع بازشناسی متن") }
                                    if (!selectedModel.startsWith("میکروسکوپی")) Text("این مدل هنوز موتور اجرایی اندروید ندارد. از بخش مدل‌ها، میکروسکوپی را انتخاب کنید.", style = MaterialTheme.typography.bodySmall)
                                    else if (!installed) Text("برای شروع، ابتدا مدل میکروسکوپی را از بخش مدل‌ها دریافت کنید.", style = MaterialTheme.typography.bodySmall)
                                    OutlinedButton(
                                        onClick = { editorTitle = doc.name; editorText = ""; editingEntry = null; selectedTab = 3 },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "ویرایش متن")
                                        Spacer(Modifier.width(8.dp))
                                        Text("باز کردن ویرایشگر متن")
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text("اسناد اخیر", style = MaterialTheme.typography.titleLarge)
                        if (archiveEntries.isEmpty()) Text("اسناد ذخیره‌شده در این بخش نمایش داده می‌شوند.", style = MaterialTheme.typography.bodyMedium)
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
                    item { Text("بایگانی", style = MaterialTheme.typography.headlineMedium) }
                    if (archiveEntries.isEmpty()) item { Text("هنوز سندی ذخیره نشده است.") }
                    items(archiveEntries, key = { it.id }) { entry ->
                        Card {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(entry.title, style = MaterialTheme.typography.titleMedium)
                                Text("${entry.modelId} · ${java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, java.util.Locale("fa", "IR")).format(java.util.Date(entry.createdAt))}", style = MaterialTheme.typography.labelSmall)
                                Text(entry.text.take(180), style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = {
                                        editingEntry = entry
                                        editorTitle = entry.title
                                        editorText = entry.text
                                        selectedTab = 3
                                    }) { Text("ویرایش") }
                                    TextButton(onClick = {
                                        exportEntry = entry
                                        saveMarkdown.launch("${entry.title}.md")
                                    }) { Text("Markdown") }
                                    TextButton(onClick = {
                                        exportEntry = entry
                                        saveDocx.launch("${entry.title}.docx")
                                    }) { Text("Word") }
                                    IconButton(onClick = {
                                        archiveStore.delete(entry.id)
                                        archiveEntries = archiveStore.list()
                                    }) { Icon(Icons.Default.Delete, contentDescription = "حذف سند") }
                                }
                            }
                        }
                    }
                }
                2 -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("کتابخانهٔ مدل‌ها", style = MaterialTheme.typography.headlineMedium)
                    listOf("ریزه", "کوچک", "میکروسکوپی · LiteRT").forEach { model ->
                        val available = model.startsWith("میکروسکوپی")
                        Card(onClick = { if (available) selectedModel = model }, enabled = available) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = selectedModel == model, onClick = { if (available) selectedModel = model }, enabled = available)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(model, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (model.startsWith("میکروسکوپی")) "موتور بومی LiteRT · آمادهٔ دریافت و اجرا" else "به‌زودی · موتور اندروید هنوز پیاده‌سازی نشده است",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                    Text(if (installed) "مدل میکروسکوپی نصب شده و به‌صورت آفلاین در دسترس است." else "فایل‌های مدل از نسخهٔ ثابت‌شدهٔ مخزن دریافت می‌شوند.", style = MaterialTheme.typography.bodySmall)
                    if (downloading) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Text(progressLabel, style = MaterialTheme.typography.labelSmall)
                    }
                    Button(
                        enabled = selectedModel.startsWith("میکروسکوپی") && !downloading && !installed,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            downloading = true
                            progress = 0f
                            scope.launch {
                                try {
                                    downloader.download(ModelDownloader.MICROSCOPY) { file, done, total ->
                                        if (total > 0) progress = (done.toFloat() / total).coerceIn(0f, 1f)
                                        progressLabel = "دریافت $file · ${done / (1024 * 1024)} مگابایت"
                                    }
                                    installed = true
                                    snackbar.showSnackbar("مدل میکروسکوپی دریافت و اعتبارسنجی شد.")
                                } catch (error: Exception) {
                                    snackbar.showSnackbar("دریافت یا اعتبارسنجی مدل ناموفق بود. اتصال اینترنت و فضای ذخیره‌سازی را بررسی کنید.")
                                } finally {
                                    downloading = false
                                }
                            }
                        }
                    ) { Text(if (installed) "مدل نصب شده است" else if (downloading) "در حال دریافت…" else "دریافت مدل میکروسکوپی") }
                    Text("مدل‌های ریزه و کوچک تا زمان آماده‌شدن موتور بومی اندروید قابل اجرا نیستند.", style = MaterialTheme.typography.bodySmall)
                }
                else -> Column(
                    Modifier.fillMaxSize().padding(padding).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(editorTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "متن استخراج‌شده را بازبینی و اصلاح کنید؛ سپس آن را در بایگانی ذخیره کنید.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = editorText,
                        onValueChange = { editorText = it },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        placeholder = { Text("متن بازشناسی‌شده پس از اجرا در این قسمت نمایش داده می‌شود…") },
                        minLines = 8
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { selectedTab = 0 }, modifier = Modifier.weight(1f)) { Text("بازگشت") }
                        Button(
                            enabled = editorText.isNotBlank(),
                            onClick = {
                                val existing = editingEntry
                                val saved = if (existing == null) {
                                    archiveStore.create(
                                        editorTitle.ifBlank { "بدون عنوان" },
                                        currentDocument?.uri?.toString().orEmpty(),
                                        editorText,
                                        selectedModel
                                    )
                                } else {
                                    existing.copy(title = editorTitle, text = editorText).also(archiveStore::save)
                                }
                                archiveEntries = archiveStore.list()
                                editingEntry = saved
                                scope.launch { snackbar.showSnackbar("سند روی دستگاه ذخیره شد.") }
                                selectedTab = 1
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("ذخیره در بایگانی") }
                    }
                }
            }
        }
        }
    }
}
