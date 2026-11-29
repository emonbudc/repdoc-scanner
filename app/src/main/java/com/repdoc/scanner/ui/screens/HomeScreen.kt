package com.repdoc.scanner.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.repdoc.scanner.BuildConfig
import com.repdoc.scanner.R
import com.repdoc.scanner.data.Document
import com.repdoc.scanner.data.Folder
import com.repdoc.scanner.data.SearchHit
import com.repdoc.scanner.util.DocumentFilter
import com.repdoc.scanner.util.UpdateChecker
import com.repdoc.scanner.util.UpdateInfo
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Muted = Color(0xFF9C9C9C)

// Home page tokens (blue theme, CamScanner-style home). The rest of the app
// keeps its teal theme; only the home shell uses these.
private val HomeBlue = Color(0xFF0A5CFF)
private val HomeBlueAccent = Color(0xFF0090D9)
private val HomeTileBlue = Color(0xFF2E7CF6)
private val HomeTileIcon = Color(0xFFDCE8FF)
private val HomeBg = Color(0xFF1C1C1E)
private val HomeSurface = Color(0xFF2C2C2E)
private val HomeButton = Color(0xFF3A3A3C)
private val HomeSecondary = Color(0xFFAEAEB8)

private enum class HomeTab(
    val label: String,
    val normalIcon: Int,
    val selectedIcon: Int
) {
    HOME("Home", R.drawable.ic_tab_home_normal_24px, R.drawable.ic_tab_home_highlight_24px),
    FILES("Files", R.drawable.ic_tab_doc_normal_24px, R.drawable.ic_tab_doc_highlight_24px),
    TOOLS("Tools", R.drawable.ic_tab_tools_normal_24px, R.drawable.ic_tab_tools_highlight_24px),
    ME("Me", R.drawable.ic_tab_me_normal_24px, R.drawable.ic_tab_me_highlight_24px)
}

@Composable
fun HomeScreen(
    documents: List<Document>,
    folders: List<Folder>,
    onOpen: (String) -> Unit,
    onOpenPage: (String, String) -> Unit,
    onScan: () -> Unit,
    onImportImage: () -> Unit,
    onImportPdf: () -> Unit,
    onDelete: (String) -> Unit,
    onExportPdfs: (List<String>) -> Unit,
    onRename: (String, String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onMoveDocument: (String, String?) -> Unit,
    onSearch: (String, String?, String?) -> List<SearchHit>,
    onIdCard: () -> Unit,
    onPassport: () -> Unit,
    onQr: () -> Unit,
    onOffice: () -> Unit,
    onReceiptScan: () -> Unit,
    onPdfTool: (PdfToolType) -> Unit,
    onShareDocument: (Document) -> Unit,
    onExportWord: (Document) -> Unit,
    backgroundProgress: Pair<Int, Int>? = null,
    autoSave: Boolean,
    onAutoSaveChange: (Boolean) -> Unit,
    batchAutoBorder: Boolean,
    onBatchAutoBorderChange: (Boolean) -> Unit,
    batchDefaultFilter: DocumentFilter,
    onBatchDefaultFilterChange: (DocumentFilter) -> Unit,
    selectedTag: String?,
    onSelectTag: (String?) -> Unit,
    unlockedDocumentIds: Set<String>,
    unlockedFolderIds: Set<String>,
    onUnlockDocument: (String) -> Unit,
    onUnlockFolder: (String) -> Unit,
    onSetFolderLock: (String, String?) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var renameDoc by remember { mutableStateOf<Document?>(null) }
    var deleteDoc by remember { mutableStateOf<Document?>(null) }
    var moveDocs by remember { mutableStateOf<List<Document>?>(null) }
    var selectedDocIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleteSelectedOpen by remember { mutableStateOf(false) }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var folderDialog by remember { mutableStateOf(false) }
    var renameFolder by remember { mutableStateOf<Folder?>(null) }
    var deleteFolder by remember { mutableStateOf<Folder?>(null) }
    var folderMenuFor by remember { mutableStateOf<String?>(null) }
    var selectedTabName by rememberSaveable { mutableStateOf(HomeTab.HOME.name) }
    val selectedTab = HomeTab.valueOf(selectedTabName)
    val selectedFolder = folders.firstOrNull { it.id == selectedFolderId }

    LaunchedEffect(folders, selectedFolderId) {
        if (selectedFolderId != null && selectedFolder == null) selectedFolderId = null
    }

    var unlockDoc by remember { mutableStateOf<Document?>(null) }
    var unlockFolder by remember { mutableStateOf<Folder?>(null) }
    var setPinFolder by remember { mutableStateOf<Folder?>(null) }
    var removeLockFolder by remember { mutableStateOf<Folder?>(null) }
    val lockedFolderIds = remember(folders) {
        folders.filter { it.isLocked }.map { it.id }.toSet()
    }
    val filtered = remember(documents, selectedFolderId, selectedTag, lockedFolderIds, unlockedFolderIds) {
        documents
            .filter { selectedFolderId == null || it.folderId == selectedFolderId }
            .filter { selectedTag == null || it.tags.contains(selectedTag) }
            .filter { doc ->
                doc.folderId == null ||
                    !lockedFolderIds.contains(doc.folderId) ||
                    unlockedFolderIds.contains(doc.folderId)
            }
    }
    val hits = remember(documents, query, selectedFolderId, selectedTag, unlockedDocumentIds, unlockedFolderIds) {
        if (query.isBlank()) emptyList()
        else onSearch(query, selectedFolderId, selectedTag).filter { hit ->
            val doc = hit.document
            val docLocked = doc.isLocked && !unlockedDocumentIds.contains(doc.id)
            val folderLocked = doc.folderId != null &&
                lockedFolderIds.contains(doc.folderId) &&
                !unlockedFolderIds.contains(doc.folderId)
            !docLocked && !folderLocked
        }
    }
    val allTags = remember(documents) {
        documents.flatMap { it.tags }.distinct().sorted()
    }
    val context = LocalContext.current
    var pdfToolsOpen by remember { mutableStateOf(false) }
    fun comingSoon() {
        Toast.makeText(context, "শীঘ্রই আসছে", Toast.LENGTH_SHORT).show()
    }
    // The most recent document, shown as the featured Recents card on Home.
    val featuredDoc = if (selectedTab == HomeTab.HOME && selectedFolder == null && query.isBlank()) {
        filtered.firstOrNull()
    } else {
        null
    }
    // "Extract Text" opens OCR on the most recent document's first page.
    val onExtractText: () -> Unit = {
        val doc = documents.firstOrNull()
        val page = doc?.pages?.firstOrNull()
        if (doc != null && page != null) {
            onOpenPage(doc.id, page.id)
        } else {
            Toast.makeText(context, "No documents yet", Toast.LENGTH_SHORT).show()
        }
    }

    BackHandler(enabled = selectedDocIds.isNotEmpty()) {
        selectedDocIds = emptySet()
    }

    Scaffold(
        containerColor = HomeBg,
        topBar = {
            Column {
                HomeHeader(
                    query = query,
                    showFolderAction = selectedTab == HomeTab.FILES,
                    onQueryChange = { query = it },
                    onImportImage = onImportImage,
                    onImportPdf = onImportPdf,
                    onNewFolder = { folderDialog = true },
                    onBackFolder = selectedFolder?.let { { selectedFolderId = null } },
                    folderName = selectedFolder?.name,
                    onCloud = { comingSoon() },
                    onCrown = { comingSoon() }
                )
                if (selectedDocIds.isNotEmpty()) {
                    SelectionBar(
                        count = selectedDocIds.size,
                        onExport = {
                            onExportPdfs(selectedDocIds.toList())
                            selectedDocIds = emptySet()
                        },
                        onMove = {
                            moveDocs = documents.filter { it.id in selectedDocIds }
                        },
                        onDelete = { deleteSelectedOpen = true },
                        onClear = { selectedDocIds = emptySet() }
                    )
                }
                // Background batch progress (phase 3, 4.5).
                if (backgroundProgress != null) {
                    val (done, total) = backgroundProgress
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(HomeSurface)
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            "ব্যাকগ্রাউন্ডে প্রসেস হচ্ছে — $done/$total",
                            fontSize = 12.sp,
                            color = Color.White
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { done.toFloat() / total.coerceAtLeast(1) },
                            color = HomeBlue,
                            trackColor = HomeButton,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        bottomBar = {
            HomeBottomBar(
                selectedTab = selectedTab,
                onSelect = {
                    selectedTabName = it.name
                    if (it != HomeTab.HOME && it != HomeTab.FILES) selectedFolderId = null
                },
                onScan = onScan
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                query.isNotBlank() -> SearchResults(
                    hits = hits,
                    onOpen = { id ->
                        val doc = documents.firstOrNull { it.id == id }
                        if (doc != null && doc.isLocked &&
                            !unlockedDocumentIds.contains(id)
                        ) {
                            unlockDoc = doc
                        } else {
                            onOpen(id)
                        }
                    },
                    onOpenPage = onOpenPage
                )
                selectedTab == HomeTab.TOOLS -> ToolsContent(
                    modifier = Modifier.fillMaxSize(),
                    onScan = onScan,
                    onImport = onImportImage,
                    onQr = onQr,
                    onStitch = onImportImage,
                    onReceipt = onReceiptScan,
                    onOffice = onOffice,
                    onPassport = onPassport,
                    onFiles = { selectedTabName = HomeTab.FILES.name }
                )
                selectedTab == HomeTab.ME -> MeContent(
                    modifier = Modifier.fillMaxSize(),
                    documentCount = documents.size,
                    folderCount = folders.size,
                    autoSave = autoSave,
                    onAutoSaveChange = onAutoSaveChange,
                    batchAutoBorder = batchAutoBorder,
                    onBatchAutoBorderChange = onBatchAutoBorderChange,
                    batchDefaultFilter = batchDefaultFilter,
                    onBatchDefaultFilterChange = onBatchDefaultFilterChange
                )
                documents.isEmpty() && folders.isEmpty() -> Column(Modifier.fillMaxSize()) {
                    if (selectedTab == HomeTab.HOME) {
                        HomeTileGrid(
                            onScan = onScan,
                            onPdfTools = { pdfToolsOpen = true },
                            onImportImage = onImportImage,
                            onImportPdf = onImportPdf,
                            onIdCard = onIdCard,
                            onExtractText = onExtractText,
                            onSolverAi = { comingSoon() },
                            onAll = { selectedTabName = HomeTab.TOOLS.name }
                        )
                    }
                    EmptyHome(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(32.dp)
                    )
                }
                filtered.isEmpty() && selectedFolder == null -> Column(Modifier.fillMaxSize()) {
                    if (selectedTab == HomeTab.HOME) {
                        HomeTileGrid(
                            onScan = onScan,
                            onPdfTools = { pdfToolsOpen = true },
                            onImportImage = onImportImage,
                            onImportPdf = onImportPdf,
                            onIdCard = onIdCard,
                            onExtractText = onExtractText,
                            onSolverAi = { comingSoon() },
                            onAll = { selectedTabName = HomeTab.TOOLS.name }
                        )
                    }
                    EmptyHome(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(32.dp)
                    )
                }
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    if (selectedTab == HomeTab.HOME) {
                        item(key = "home_tiles") {
                            HomeTileGrid(
                                onScan = onScan,
                                onPdfTools = { pdfToolsOpen = true },
                                onImportImage = onImportImage,
                                onImportPdf = onImportPdf,
                                onIdCard = onIdCard,
                                onExtractText = onExtractText,
                                onSolverAi = { comingSoon() },
                                onAll = { selectedTabName = HomeTab.TOOLS.name }
                            )
                        }
                        if (featuredDoc != null) {
                            item(key = "recents_header") {
                                RecentsHeader(
                                    onViewAll = { selectedTabName = HomeTab.FILES.name }
                                )
                            }
                            item(key = "recent_card") {
                                RecentDocCard(
                                    document = featuredDoc,
                                    selected = featuredDoc.id in selectedDocIds,
                                    onToggleSelect = {
                                        selectedDocIds =
                                            if (featuredDoc.id in selectedDocIds) {
                                                selectedDocIds - featuredDoc.id
                                            } else {
                                                selectedDocIds + featuredDoc.id
                                            }
                                    },
                                    onOpen = {
                                        if (selectedDocIds.isNotEmpty()) {
                                            selectedDocIds =
                                                if (featuredDoc.id in selectedDocIds) {
                                                    selectedDocIds - featuredDoc.id
                                                } else {
                                                    selectedDocIds + featuredDoc.id
                                                }
                                        } else if (featuredDoc.isLocked &&
                                            !unlockedDocumentIds.contains(featuredDoc.id)
                                        ) {
                                            unlockDoc = featuredDoc
                                        } else {
                                            onOpen(featuredDoc.id)
                                        }
                                    },
                                    onShare = { onShareDocument(featuredDoc) },
                                    onExportWord = { onExportWord(featuredDoc) }
                                )
                            }
                        }
                    }
                    if (folders.isNotEmpty() && selectedFolder == null) {
                        item(key = "folders") {
                            FolderStrip(
                                folders = folders,
                                selectedFolderId = selectedFolderId,
                                menuFor = folderMenuFor,
                                onSelect = { folder ->
                                    if (folder.isLocked &&
                                        !unlockedFolderIds.contains(folder.id)
                                    ) {
                                        unlockFolder = folder
                                    } else {
                                        selectedFolderId = folder.id
                                    }
                                },
                                onMenu = { folderMenuFor = it.id },
                                onDismissMenu = { folderMenuFor = null },
                                onRename = {
                                    folderMenuFor = null
                                    renameFolder = it
                                },
                                onDelete = {
                                    folderMenuFor = null
                                    deleteFolder = it
                                },
                                onLock = {
                                    folderMenuFor = null
                                    setPinFolder = it
                                },
                                onRemoveLock = {
                                    folderMenuFor = null
                                    removeLockFolder = it
                                },
                                onNewFolder = { folderDialog = true }
                            )
                        }
                    }
                    if (allTags.isNotEmpty()) {
                        item(key = "tags") {
                            TagStrip(
                                tags = allTags,
                                selectedTag = selectedTag,
                                onSelect = onSelectTag
                            )
                        }
                    }
                    if (filtered.isEmpty()) {
                        item(key = "empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (selectedFolder != null) "No documents in this folder"
                                    else "No documents yet",
                                    color = Muted
                                )
                            }
                        }
                    } else {
                        // On Home the most recent document is already shown in
                        // the featured Recents card above; don't list it twice.
                        val listDocs = if (selectedTab == HomeTab.HOME) {
                            filtered.filter { it.id != featuredDoc?.id }
                        } else {
                            filtered
                        }
                        items(listDocs, key = { it.id }) { doc ->
                            DocumentRow(
                                document = doc,
                                selected = doc.id in selectedDocIds,
                                menuOpen = menuFor == doc.id,
                                onOpen = {
                                    if (selectedDocIds.isNotEmpty()) {
                                        selectedDocIds = if (doc.id in selectedDocIds) {
                                            selectedDocIds - doc.id
                                        } else {
                                            selectedDocIds + doc.id
                                        }
                                    } else if (doc.isLocked &&
                                        !unlockedDocumentIds.contains(doc.id)
                                    ) {
                                        unlockDoc = doc
                                    } else {
                                        onOpen(doc.id)
                                    }
                                },
                                onLongClick = {
                                    selectedDocIds = selectedDocIds + doc.id
                                },
                                onMenu = { menuFor = doc.id },
                                onDismissMenu = { menuFor = null },
                                onRename = {
                                    menuFor = null
                                    renameDoc = doc
                                },
                                onDelete = {
                                    menuFor = null
                                    deleteDoc = doc
                                },
                                onMove = {
                                    menuFor = null
                                    moveDocs = listOf(doc)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    unlockDoc?.let { doc ->
        UnlockDialog(
            title = "Unlock document",
            ownerId = doc.id,
            passwordHash = doc.passwordHash,
            onUnlock = {
                onUnlockDocument(doc.id)
                unlockDoc = null
                onOpen(doc.id)
            },
            onDismiss = { unlockDoc = null }
        )
    }
    unlockFolder?.let { folder ->
        UnlockDialog(
            title = "Unlock folder",
            ownerId = folder.id,
            passwordHash = folder.passwordHash,
            onUnlock = {
                onUnlockFolder(folder.id)
                unlockFolder = null
                selectedFolderId = folder.id
            },
            onDismiss = { unlockFolder = null }
        )
    }
    setPinFolder?.let { folder ->
        SetPinDialog(
            title = "Lock folder",
            onSave = { pin ->
                onSetFolderLock(folder.id, pin)
                setPinFolder = null
            },
            onDismiss = { setPinFolder = null }
        )
    }
    removeLockFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { removeLockFolder = null },
            title = { Text("Remove lock?") },
            text = { Text("“${folder.name}” will no longer need a PIN to open.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSetFolderLock(folder.id, null)
                        removeLockFolder = null
                    }
                ) { Text("Remove lock") }
            },
            dismissButton = {
                TextButton(onClick = { removeLockFolder = null }) { Text("Cancel") }
            }
        )
    }

    if (folderDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { folderDialog = false },
            title = { Text("New folder") },
            text = {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Folder name") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) onCreateFolder(name)
                        folderDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { folderDialog = false }) { Text("Cancel") }
            }
        )
    }

    renameFolder?.let { folder ->
        var name by remember(folder.id) { mutableStateOf(folder.name) }
        AlertDialog(
            onDismissRequest = { renameFolder = null },
            title = { Text("Rename folder") },
            text = {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Folder name") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameFolder(folder.id, name)
                        renameFolder = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameFolder = null }) { Text("Cancel") }
            }
        )
    }

    deleteFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { deleteFolder = null },
            title = { Text("Delete folder?") },
            text = { Text("Documents in \"${folder.name}\" will move back to Files.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteFolder(folder.id)
                        if (selectedFolderId == folder.id) selectedFolderId = null
                        deleteFolder = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteFolder = null }) { Text("Cancel") }
            }
        )
    }

    renameDoc?.let { doc ->
        var name by remember(doc.id) { mutableStateOf(doc.name) }
        AlertDialog(
            onDismissRequest = { renameDoc = null },
            title = { Text("Rename document") },
            text = {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Document name") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRename(doc.id, name)
                        renameDoc = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameDoc = null }) { Text("Cancel") }
            }
        )
    }

    if (deleteSelectedOpen) {
        val count = selectedDocIds.size
        AlertDialog(
            onDismissRequest = { deleteSelectedOpen = false },
            title = { Text("Delete $count documents?") },
            text = { Text("This removes the selected documents and their pages from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedDocIds.forEach { onDelete(it) }
                        selectedDocIds = emptySet()
                        deleteSelectedOpen = false
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteSelectedOpen = false }) { Text("Cancel") }
            }
        )
    }

    deleteDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { deleteDoc = null },
            title = { Text("Delete document?") },
            text = { Text("This removes \"${doc.name}\" and its pages from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(doc.id)
                        deleteDoc = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteDoc = null }) { Text("Cancel") }
            }
        )
    }

    moveDocs?.let { docs ->
        AlertDialog(
            onDismissRequest = { moveDocs = null },
            title = { Text(if (docs.size == 1) "Move to folder" else "Move ${docs.size} documents") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    TextButton(
                        onClick = {
                            docs.forEach { onMoveDocument(it.id, null) }
                            moveDocs = null
                            selectedDocIds = emptySet()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("No folder", modifier = Modifier.fillMaxWidth())
                    }
                    folders.forEach { folder ->
                        TextButton(
                            onClick = {
                                docs.forEach { onMoveDocument(it.id, folder.id) }
                                moveDocs = null
                                selectedDocIds = emptySet()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(folder.name, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { moveDocs = null }) { Text("Cancel") }
            }
        )
    }

    // PDF Tools tile opens a picker with every PDF tool (the old home grid
    // listed them all; the new home has a single "PDF Tools" tile).
    if (pdfToolsOpen) {
        AlertDialog(
            onDismissRequest = { pdfToolsOpen = false },
            title = { Text("PDF Tools") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfToolType.entries.chunked(2).forEach { rowTools ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowTools.forEach { tool ->
                                PdfToolMiniCard(
                                    tool = tool,
                                    onClick = {
                                        pdfToolsOpen = false
                                        onPdfTool(tool)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(2 - rowTools.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pdfToolsOpen = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun HomeHeader(
    query: String,
    showFolderAction: Boolean,
    onQueryChange: (String) -> Unit,
    onImportImage: () -> Unit,
    onImportPdf: () -> Unit,
    onNewFolder: () -> Unit,
    onBackFolder: (() -> Unit)?,
    folderName: String?,
    onCloud: () -> Unit,
    onCrown: () -> Unit
) {
    var importMenu by remember { mutableStateOf(false) }

    Surface(color = HomeBg) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBackFolder != null) {
                    IconButton(
                        onClick = onBackFolder,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Outlined.ArrowBack,
                            contentDescription = "Back to files",
                            tint = Color.White
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(HomeSurface)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_search_16_v665),
                        contentDescription = null,
                        tint = Muted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 15.sp
                        ),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                Text(
                                    "Search",
                                    color = Muted,
                                    fontSize = 15.sp
                                )
                            }
                            inner()
                        }
                    )
                }
                Spacer(Modifier.width(4.dp))
                if (showFolderAction) {
                    IconButton(onClick = onNewFolder) {
                        Icon(
                            Icons.Outlined.CreateNewFolder,
                            contentDescription = "New folder",
                            tint = Color.White
                        )
                    }
                    Box {
                        IconButton(onClick = { importMenu = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_import_663),
                                contentDescription = "Import",
                                tint = Color.White
                            )
                        }
                        DropdownMenu(expanded = importMenu, onDismissRequest = { importMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Import image") },
                                onClick = {
                                    importMenu = false
                                    onImportImage()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Import PDF") },
                                onClick = {
                                    importMenu = false
                                    onImportPdf()
                                }
                            )
                        }
                    }
                } else {
                    IconButton(onClick = onCloud) {
                        Icon(
                            Icons.Filled.Cloud,
                            contentDescription = "Cloud",
                            tint = HomeBlueAccent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    IconButton(onClick = onCrown) {
                        Image(
                            painter = painterResource(R.drawable.ic_crown),
                            contentDescription = "Premium",
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
            if (folderName != null) {
                Text(
                    text = folderName,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun TagStrip(
    tags: List<String>,
    selectedTag: String?,
    onSelect: (String?) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "tag_all") {
            TagChip(label = "All", selected = selectedTag == null, onClick = { onSelect(null) })
        }
        items(tags, key = { "tag_$it" }) { tag ->
            TagChip(label = tag, selected = selectedTag == tag, onClick = { onSelect(tag) })
        }
    }
}

@Composable
private fun TagChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) HomeBlue else HomeSurface
            )
            .border(
                1.dp,
                if (selected) HomeBlue else HomeButton,
                RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = Color.White
        )
    }
}

@Composable
private fun FolderStrip(
    folders: List<Folder>,
    selectedFolderId: String?,
    menuFor: String?,
    onSelect: (Folder) -> Unit,
    onMenu: (Folder) -> Unit,
    onDismissMenu: () -> Unit,
    onRename: (Folder) -> Unit,
    onDelete: (Folder) -> Unit,
    onLock: (Folder) -> Unit,
    onRemoveLock: (Folder) -> Unit,
    onNewFolder: () -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "folder_new") {
            NewFolderCard(onClick = onNewFolder)
        }
        items(folders, key = { it.id }) { folder ->
            FolderCard(
                folder = folder,
                selected = folder.id == selectedFolderId,
                menuOpen = menuFor == folder.id,
                onClick = { onSelect(folder) },
                onMenu = { onMenu(folder) },
                onDismissMenu = onDismissMenu,
                onRename = { onRename(folder) },
                onDelete = { onDelete(folder) },
                onLock = { onLock(folder) },
                onRemoveLock = { onRemoveLock(folder) }
            )
        }
    }
}

@Composable
private fun NewFolderCard(onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(112.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(HomeSurface)
            .border(1.dp, HomeButton, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Icon(
            Icons.Outlined.CreateNewFolder,
            contentDescription = null,
            tint = HomeBlueAccent,
            modifier = Modifier.size(28.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "New folder",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FolderCard(
    folder: Folder,
    selected: Boolean,
    menuOpen: Boolean,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onLock: () -> Unit,
    onRemoveLock: () -> Unit
) {
    Box {
        Column(
            modifier = Modifier
                .width(112.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    if (selected) HomeBlue.copy(alpha = 0.18f)
                    else HomeSurface
                )
                .border(
                    1.dp,
                    if (selected) HomeBlue else HomeButton,
                    RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onClick)
                .padding(14.dp)
        ) {
            Icon(
                Icons.Outlined.CreateNewFolder,
                contentDescription = null,
                tint = HomeBlueAccent,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (folder.isLocked) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = "Locked",
                        tint = Muted,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    text = folder.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(
            onClick = onMenu,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(28.dp)
        ) {
            Icon(
                Icons.Default.MoreVert,
                contentDescription = "Folder actions",
                tint = Muted,
                modifier = Modifier.size(16.dp)
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = onDismissMenu) {
            DropdownMenuItem(text = { Text("Rename") }, onClick = onRename)
            DropdownMenuItem(text = { Text("Delete") }, onClick = onDelete)
            if (folder.isLocked) {
                DropdownMenuItem(text = { Text("Remove lock") }, onClick = onRemoveLock)
            } else {
                DropdownMenuItem(text = { Text("Lock folder") }, onClick = onLock)
            }
        }
    }
}

@Composable
private fun SearchResults(
    hits: List<SearchHit>,
    onOpen: (String) -> Unit,
    onOpenPage: (String, String) -> Unit
) {
    if (hits.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No results", color = Muted)
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(hits, key = { it.document.id + (it.page?.id ?: "") }) { hit ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val page = hit.page
                        if (page != null) onOpenPage(hit.document.id, page.id)
                        else onOpen(hit.document.id)
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = hit.document.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (hit.snippet.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = hit.snippet,
                        fontSize = 12.sp,
                        color = HomeSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(
                color = HomeButton,
                thickness = 1.dp
            )
        }
    }
}

@Composable
private fun HomeBottomBar(
    selectedTab: HomeTab,
    onSelect: (HomeTab) -> Unit,
    onScan: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Floating scan button at the bottom-right, above the bar (mockup).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 20.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.End
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(HomeBlue)
                    .clickable(onClick = onScan),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_tab_scan_24px),
                    contentDescription = "Scan",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = HomeSurface,
            shadowElevation = 12.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(68.dp)
                    .padding(horizontal = 6.dp)
            ) {
                HomeTab.entries.forEach { tab ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable { onSelect(tab) }
                            .padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                painter = painterResource(
                                    if (tab == selectedTab) tab.selectedIcon else tab.normalIcon
                                ),
                                contentDescription = tab.label,
                                tint = if (tab == selectedTab) HomeBlue else Muted,
                                modifier = Modifier.size(24.dp)
                            )
                            if (tab == HomeTab.ME) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = 10.dp, y = (-4).dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFFE53935))
                                        .padding(horizontal = 3.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = "EDU",
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = tab.label,
                            fontSize = 12.sp,
                            color = if (tab == selectedTab) HomeBlue else Muted,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Eight round blue tool tiles, two rows of four (CamScanner-style home). */
@Composable
private fun HomeTileGrid(
    onScan: () -> Unit,
    onPdfTools: () -> Unit,
    onImportImage: () -> Unit,
    onImportPdf: () -> Unit,
    onIdCard: () -> Unit,
    onExtractText: () -> Unit,
    onSolverAi: () -> Unit,
    onAll: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            HomeTile(label = "Smart Scan", onClick = onScan, modifier = Modifier.weight(1f)) {
                Icon(
                    painter = painterResource(R.drawable.ic_tab_scan_24px),
                    contentDescription = null,
                    tint = HomeTileIcon,
                    modifier = Modifier.size(28.dp)
                )
            }
            HomeTile(label = "PDF Tools", onClick = onPdfTools, modifier = Modifier.weight(1f)) {
                Image(
                    painter = painterResource(R.drawable.ic_tile_pdf),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp)
                )
            }
            HomeTile(label = "Import Images", onClick = onImportImage, modifier = Modifier.weight(1f)) {
                Icon(
                    Icons.Outlined.Image,
                    contentDescription = null,
                    tint = HomeTileIcon,
                    modifier = Modifier.size(28.dp)
                )
            }
            HomeTile(label = "Import Files", onClick = onImportPdf, modifier = Modifier.weight(1f)) {
                Icon(
                    Icons.Outlined.InsertDriveFile,
                    contentDescription = null,
                    tint = HomeTileIcon,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            HomeTile(label = "ID Cards", onClick = onIdCard, modifier = Modifier.weight(1f)) {
                Icon(
                    Icons.Outlined.CreditCard,
                    contentDescription = null,
                    tint = HomeTileIcon,
                    modifier = Modifier.size(28.dp)
                )
            }
            HomeTile(label = "Extract Text", onClick = onExtractText, modifier = Modifier.weight(1f)) {
                Icon(
                    Icons.Outlined.TextFields,
                    contentDescription = null,
                    tint = HomeTileIcon,
                    modifier = Modifier.size(28.dp)
                )
            }
            HomeTile(label = "Solver AI", onClick = onSolverAi, modifier = Modifier.weight(1f)) {
                Icon(
                    Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = HomeTileIcon,
                    modifier = Modifier.size(28.dp)
                )
            }
            HomeTile(label = "All", onClick = onAll, modifier = Modifier.weight(1f)) {
                Icon(
                    Icons.Filled.GridView,
                    contentDescription = null,
                    tint = HomeTileIcon,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun HomeTile(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(HomeTileBlue),
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RecentsHeader(onViewAll: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Recents",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "View All ›",
            fontSize = 14.sp,
            color = Muted,
            modifier = Modifier.clickable(onClick = onViewAll)
        )
    }
}

/** Featured card for the most recent document, with quick actions. */
@Composable
private fun RecentDocCard(
    document: Document,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onExportWord: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(HomeSurface)
            .clickable(onClick = onOpen)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(width = 76.dp, height = 96.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(HomeButton),
                contentAlignment = Alignment.Center
            ) {
                val firstPage = document.pages.firstOrNull()
                if (firstPage != null) {
                    AsyncImage(
                        model = File(firstPage.imagePath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.ic_imgpage_ocr_small),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = formatRecentDate(document.updatedAt),
                        fontSize = 13.sp,
                        color = Muted
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Outlined.InsertDriveFile,
                        contentDescription = null,
                        tint = Muted,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "${document.pageCount}",
                        fontSize = 13.sp,
                        color = Muted
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (selected) HomeBlue else Color.Transparent)
                    .border(
                        2.dp,
                        if (selected) HomeBlue else Muted,
                        RoundedCornerShape(6.dp)
                    )
                    .clickable(onClick = onToggleSelect),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RecentActionButton(
                label = "Share",
                onClick = onShare,
                modifier = Modifier.weight(1f)
            )
            RecentActionButton(
                label = "To Word",
                onClick = onExportWord,
                modifier = Modifier.weight(1f)
            )
            RecentActionButton(
                label = "View",
                onClick = onOpen,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun RecentActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(HomeButton)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White
        )
    }
}

private fun formatRecentDate(timestamp: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))

@Composable
private fun PdfToolMiniCard(
    tool: PdfToolType,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(HomeSurface)
            .border(1.dp, HomeButton, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Icon(
            painter = painterResource(tool.icon),
            contentDescription = null,
            tint = HomeBlue,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = tool.title,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ToolsContent(
    modifier: Modifier,
    onScan: () -> Unit,
    onImport: () -> Unit,
    onQr: () -> Unit,
    onStitch: () -> Unit,
    onReceipt: () -> Unit,
    onOffice: () -> Unit,
    onPassport: () -> Unit,
    onFiles: () -> Unit
) {
    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolCard(
                title = "Scan",
                subtitle = "Capture a new document",
                icon = R.drawable.ic_tab_scan_24px,
                onClick = onScan,
                modifier = Modifier.weight(1f)
            )
            ToolCard(
                title = "Import",
                subtitle = "Add images from gallery",
                icon = R.drawable.ic_import_663,
                onClick = onImport,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolCard(
                title = "Files",
                subtitle = "Open your documents",
                icon = R.drawable.ic_tab_doc_normal_24px,
                onClick = onFiles,
                modifier = Modifier.weight(1f)
            )
            ToolCard(
                title = "OCR",
                subtitle = "Recognize text from pages",
                icon = R.drawable.ic_imgpage_ocr_small,
                onClick = onFiles,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolCard(
                title = "QR Scan",
                subtitle = "Read QR and barcodes",
                icon = R.drawable.ic_qr_scan,
                onClick = onQr,
                modifier = Modifier.weight(1f)
            )
            ToolCard(
                title = "Stitch",
                subtitle = "Join long photos into one",
                icon = R.drawable.ic_stitch,
                onClick = onStitch,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolCard(
                title = "Receipt",
                subtitle = "Scan a receipt, read its total",
                icon = R.drawable.ic_receipt,
                onClick = onReceipt,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolCard(
                title = "Office",
                subtitle = "Open Word, Excel or PPT",
                icon = R.drawable.ic_word,
                onClick = onOffice,
                modifier = Modifier.weight(1f)
            )
            ToolCard(
                title = "Passport",
                subtitle = "Scan both pages of an open passport",
                icon = R.drawable.ic_book,
                onClick = onPassport,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ToolCard(
    title: String,
    subtitle: String,
    icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(HomeSurface)
            .border(1.dp, HomeButton, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(HomeBlue.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = HomeBlue,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = subtitle,
            fontSize = 12.sp,
            color = HomeSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MeContent(
    modifier: Modifier,
    documentCount: Int,
    folderCount: Int,
    autoSave: Boolean,
    onAutoSaveChange: (Boolean) -> Unit,
    batchAutoBorder: Boolean,
    onBatchAutoBorderChange: (Boolean) -> Unit,
    batchDefaultFilter: DocumentFilter,
    onBatchDefaultFilterChange: (DocumentFilter) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var showReleaseFallback by remember { mutableStateOf(false) }
    var filterDialog by remember { mutableStateOf(false) }

    fun checkForUpdates() {
        if (checkingUpdate) return
        checkingUpdate = true
        scope.launch {
            val result = UpdateChecker.latest()
            checkingUpdate = false
            result.onSuccess { info ->
                if (UpdateChecker.isNewer(info.versionName, BuildConfig.VERSION_NAME)) {
                    updateInfo = info
                } else {
                    updateMessage = "You're running the latest version of Repdoc Scanner."
                    showReleaseFallback = false
                }
            }.onFailure {
                updateMessage = "Couldn't check for updates. Open the releases page to download the latest APK."
                showReleaseFallback = true
            }
        }
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.ic_launcher),
                contentDescription = null,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = "Repdoc Scanner",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Offline document scanner",
                    fontSize = 12.sp,
                    color = Muted
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        MeRow("Documents", documentCount.toString())
        MeRow("Folders", folderCount.toString())
        MeToggleRow(
            label = "Auto-save scans",
            detail = "Save with Magic Color after crop",
            checked = autoSave,
            onCheckedChange = onAutoSaveChange
        )
        MeToggleRow(
            label = "Auto border detection",
            detail = "Detect page edges in batch scans",
            checked = batchAutoBorder,
            onCheckedChange = onBatchAutoBorderChange
        )
        MeRow(
            label = "Batch default filter",
            value = batchDefaultFilter.displayName,
            onClick = { filterDialog = true }
        )
        MeRow("Storage", "On this device")
        MeRow("Version", BuildConfig.VERSION_NAME)
        MeRow(
            label = "Check for updates",
            value = if (checkingUpdate) "Checking…" else "Latest",
            onClick = { checkForUpdates() }
        )
    }

    if (filterDialog) {
        AlertDialog(
            onDismissRequest = { filterDialog = false },
            title = { Text("Default filter for batch scans") },
            text = {
                Column {
                    DocumentFilter.entries.forEach { filter ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onBatchDefaultFilterChange(filter)
                                    filterDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = filter == batchDefaultFilter,
                                onClick = {
                                    onBatchDefaultFilterChange(filter)
                                    filterDialog = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(filter.displayName, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { filterDialog = false }) { Text("Close") }
            }
        )
    }

    updateInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { updateInfo = null },
            title = { Text("Update available") },
            text = {
                Column {
                    Text("Version ${info.versionName}")
                    if (info.notes.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = info.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (info.apkUrl != null) {
                            val started = UpdateChecker.downloadUpdate(context, info)
                            updateInfo = null
                            updateMessage = if (started) {
                                "Download started. Open the notification when it finishes."
                            } else {
                                "Couldn't start the download. Open the releases page instead."
                            }
                            showReleaseFallback = !started
                        } else {
                            UpdateChecker.openReleasePage(context)
                            updateInfo = null
                        }
                    }
                ) {
                    Text(if (info.apkUrl != null) "Download" else "Open releases")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        UpdateChecker.openReleasePage(context)
                        updateInfo = null
                    }
                ) {
                    Text("Release page")
                }
            }
        )
    }

    updateMessage?.let { message ->
        AlertDialog(
            onDismissRequest = {
                updateMessage = null
                showReleaseFallback = false
            },
            title = { Text(if (showReleaseFallback) "Update" else "Up to date") },
            text = { Text(message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (showReleaseFallback) UpdateChecker.openReleasePage(context)
                        updateMessage = null
                        showReleaseFallback = false
                    }
                ) {
                    Text(if (showReleaseFallback) "Open releases" else "OK")
                }
            },
            dismissButton = if (showReleaseFallback) {
                {
                    TextButton(
                        onClick = {
                            updateMessage = null
                            showReleaseFallback = false
                        }
                    ) {
                        Text("Cancel")
                    }
                }
            } else {
                null
            }
        )
    }
}

@Composable
private fun MeToggleRow(
    label: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = detail,
                fontSize = 10.sp,
                color = Muted
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
        thickness = 1.dp
    )
}

@Composable
private fun MeRow(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(MaterialTheme.colorScheme.surface)
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick)
                else Modifier
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            fontSize = 13.sp,
            color = Muted
        )
    }
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
        thickness = 1.dp
    )
}

@Composable
private fun EmptyHome(modifier: Modifier) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.img_home_nodoc),
                contentDescription = null,
                modifier = Modifier.fillMaxWidth(0.72f)
            )
            Spacer(Modifier.height(20.dp))
            Text(
                "No documents yet",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Tap the scan button to capture your first page.",
                style = MaterialTheme.typography.bodyMedium,
                color = Muted
            )
        }
    }
}

/** Toolbar shown while documents are multi-selected on Home. */
@Composable
private fun SelectionBar(
    count: Int,
    onExport: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit
) {
    Surface(
        color = HomeSurface,
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClear) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Clear selection",
                    tint = Color.White
                )
            }
            Text(
                text = "$count selected",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onExport) { Text("PDF", color = HomeBlueAccent) }
            TextButton(onClick = onMove) { Text("Move", color = HomeBlueAccent) }
            TextButton(onClick = onDelete) { Text("Delete", color = HomeBlueAccent) }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun DocumentRow(
    document: Document,
    selected: Boolean,
    menuOpen: Boolean,
    onOpen: () -> Unit,
    onLongClick: () -> Unit,
    onMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (selected) HomeBlue.copy(alpha = 0.12f)
                else HomeSurface
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) HomeBlue else HomeButton,
                shape = RoundedCornerShape(18.dp)
            )
            .combinedClickable(onClick = onOpen, onLongClick = onLongClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 94.dp, height = 76.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(HomeButton),
            contentAlignment = Alignment.Center
        ) {
            val firstPage = document.pages.firstOrNull()
            if (firstPage != null) {
                AsyncImage(
                    model = File(firstPage.imagePath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Image(
                    painter = painterResource(R.drawable.ic_imgpage_ocr_small),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp)
                )
            }
            if (document.isLocked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x99000000))
                        .padding(5.dp)
                ) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = "Locked",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .padding(2.dp)
                ) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "Selected",
                        tint = HomeBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = document.name,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatDate(document.updatedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(HomeBlue.copy(alpha = 0.18f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (document.pageCount == 1) "1 page"
                        else "${document.pageCount} pages",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = HomeBlueAccent
                    )
                }
            }
            if (document.tags.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.LocalOffer,
                        contentDescription = null,
                        tint = HomeBlueAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = document.tags.joinToString(", "),
                        fontSize = 12.sp,
                        color = HomeBlueAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Box {
            IconButton(onClick = onMenu) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "More",
                    tint = Muted
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = onDismissMenu) {
                DropdownMenuItem(text = { Text("Move to folder") }, onClick = onMove)
                DropdownMenuItem(text = { Text("Rename") }, onClick = onRename)
                DropdownMenuItem(text = { Text("Delete") }, onClick = onDelete)
            }
        }
    }
}

private fun formatDate(timestamp: Long): String =
    SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(timestamp))
