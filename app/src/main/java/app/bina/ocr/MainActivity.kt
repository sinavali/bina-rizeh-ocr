package app.bina.ocr

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    var selectedModel by remember { mutableStateOf("Microscopy · LiteRT") }
    var selectedTab by remember { mutableIntStateOf(0) }
    var currentDocument by remember { mutableStateOf<ScanItem?>(null) }
    var notice by remember { mutableStateOf("Choose a document to begin.") }
    var output by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val pickDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            runCatching { /* SAF grants persistable access when supported. */ }
            currentDocument = ScanItem(uri, uri.lastPathSegment ?: "Document", uri.lastPathSegment?.substringAfterLast('.', "file") ?: "file")
            output = ""
            notice = "Document selected. OCR runtime integration is the next implementation milestone."
        }
    }

    MaterialTheme(colorScheme = lightColorScheme()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Column { Text("Bina OCR"); Text("Persian document reader", style = MaterialTheme.typography.labelSmall) } },
                    actions = { IconButton(onClick = { selectedTab = 1 }) { Icon(Icons.Default.Archive, "Archive") } }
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
                        Text("Import a photo or PDF. Your documents remain on this device.", style = MaterialTheme.typography.bodyMedium)
                    }
                    item {
                        Card {
                            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Selected model", style = MaterialTheme.typography.titleMedium)
                                Text(selectedModel, style = MaterialTheme.typography.bodyLarge)
                                Text("Accuracy-first processing • Offline after model installation", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    item {
                        OutlinedButton(onClick = { pickDocument.launch(arrayOf("image/*", "application/pdf")) }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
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
                                    Text(notice, style = MaterialTheme.typography.bodyMedium)
                                    Button(onClick = { scope.launch { snackbar.showSnackbar("OCR is not enabled until the native model pipeline is integrated.") } }, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("Run OCR — integration in progress") }
                                }
                            }
                        }
                    }
                    item {
                        Text("Recent documents", style = MaterialTheme.typography.titleLarge)
                        Text("Completed scans will appear here.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                1 -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Archive", style = MaterialTheme.typography.headlineMedium)
                    Text("No completed scans yet.")
                }
                else -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Model library", style = MaterialTheme.typography.headlineMedium)
                    listOf("Rizeh", "Koochik", "Microscopy · LiteRT").forEach { model ->
                        Card(onClick = { selectedModel = model }) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = selectedModel == model, onClick = { selectedModel = model })
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(model, style = MaterialTheme.typography.titleMedium)
                                    Text(if (model.startsWith("Microscopy")) "LiteRT model • native target" else "Python reference • Android port pending", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    Text("Model downloads and verified installation will be added before enabling inference.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
