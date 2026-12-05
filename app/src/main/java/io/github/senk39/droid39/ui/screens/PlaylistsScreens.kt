package io.github.senk39.droid39.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.senk39.droid39.App
import io.github.senk39.droid39.core.Text as T
import io.github.senk39.droid39.data.Library
import io.github.senk39.droid39.data.PlPath
import io.github.senk39.droid39.data.PlaylistGroup
import io.github.senk39.droid39.data.PlaylistIO
import io.github.senk39.droid39.data.PlaylistRow
import io.github.senk39.droid39.ui.Icons39
import io.github.senk39.droid39.ui.Nav
import io.github.senk39.droid39.ui.Route
import io.github.senk39.droid39.ui.components.Loading
import io.github.senk39.droid39.ui.components.Notice
import io.github.senk39.droid39.ui.components.Notices
import io.github.senk39.droid39.ui.components.ScrollColumn
import io.github.senk39.droid39.ui.components.SmallIconButton
import io.github.senk39.droid39.ui.components.rememberLoad
import io.github.senk39.droid39.ui.theme.C39
import io.github.senk39.droid39.ui.theme.LocalAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Playlisty: grupy („komputer”, „telefon”), w każdej foldery i playlisty. */
@Composable
fun PlaylistsScreen() = PlaylistBrowser(folder = null, title = "Playlisty")

/** Folder playlist: podfoldery i playlisty w nim. */
@Composable
fun PlaylistFolderScreen(rel: String, title: String) = PlaylistBrowser(folder = rel, title = title)

private sealed interface PlDialog {
    data class NewPlaylist(val folder: String) : PlDialog
    data class NewFolder(val parent: String) : PlDialog
    data class RenameGroup(val group: PlaylistGroup) : PlDialog
}

@Composable
private fun PlaylistBrowser(folder: String?, title: String) {
    val g = App.graph
    val lib = g.library
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapV by lib.snapVersion.collectAsState()
    val overlay by lib.overlayVersion.collectAsState()
    val data = rememberLoad(snapV, overlay) { Triple(lib.playlistGroups(), lib.playlistFolders(), lib.playlists()) }
    var dialog by remember { mutableStateOf<PlDialog?>(null) }
    var menu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<String?>(null) }
    var importTarget by remember { mutableStateOf("") }
    var exportFolder by remember { mutableStateOf("") }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = "Importowanie playlist…"
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { importPlaylists(ctx, lib, uris, importTarget) }.getOrElse { "Błąd: ${it.message}" } }
            busy = null
            report = text
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        busy = "Eksportowanie playlist…"
        scope.launch {
            val msg = withContext(Dispatchers.IO) { runCatching { exportFolderTo(ctx, lib, exportFolder, tree) }.getOrElse { "Błąd: ${it.message}" } }
            busy = null
            Notices.show(Notice("Eksport playlist", msg, Icons39.PlaylistPlay))
        }
    }
    fun startImport(target: String) { importTarget = target; importer.launch(arrayOf("*/*")) }
    fun startExport(src: String) { exportFolder = src; exporter.launch(null) }

    val root = folder ?: lib.defaultPlaylistFolder()
    Column(Modifier.fillMaxSize()) {
        TopBar(title, extra = {
            SmallIconButton(Icons39.Add, "Nowa playlista", tint = C39.Text) { dialog = PlDialog.NewPlaylist(root) }
            Box {
                SmallIconButton(Icons39.More, "Więcej", tint = C39.Text) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Nowy folder…") }, onClick = { menu = false; dialog = PlDialog.NewFolder(root) },
                        leadingIcon = { Icon(Icons39.Folder, null) })
                    DropdownMenuItem(text = { Text("Importuj playlisty (.m3u8, .m3u)…") }, onClick = { menu = false; startImport(root) },
                        leadingIcon = { Icon(Icons39.Download, null) })
                    DropdownMenuItem(text = { Text(if (folder == null) "Eksportuj playlisty z telefonu…" else "Eksportuj playlisty z folderu…") },
                        onClick = { menu = false; startExport(root) }, leadingIcon = { Icon(Icons39.Share, null) })
                }
            }
        })
        busy?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = LocalAccent.current, fontSize = 13.sp) }
        val (groups, folders, lists) = data ?: run { Loading(); return@Column }
        ScrollColumn {
            if (folder == null) {
                for (gr in groups) {
                    item(key = "g:${gr.id}") {
                        GroupHeader(gr, groups.size > 1,
                            onRename = { dialog = PlDialog.RenameGroup(gr) },
                            onNewPlaylist = { dialog = PlDialog.NewPlaylist(gr.prefix) },
                            onNewFolder = { dialog = PlDialog.NewFolder(gr.prefix) },
                            onImport = { startImport(gr.prefix) },
                            onExport = { startExport(gr.prefix) })
                    }
                    folderContent(gr.prefix, folders, lists, "g${gr.id}")
                    item(key = "g:${gr.id}:end") { Spacer(Modifier.size(8.dp)) }
                }
            } else {
                folderContent(folder, folders, lists, "f")
            }
        }
    }
    when (val d = dialog) {
        is PlDialog.NewPlaylist -> NameDialog("Nowa playlista", "Nazwa", "",
            "Playlista powstanie też w 39player przy synchronizacji." + groupHint(lib, d.folder), { dialog = null }) { name ->
            runCatching { lib.createPlaylist(name, d.folder) }.fold({ dialog = null; null }, { it.message })
        }
        is PlDialog.NewFolder -> NameDialog("Nowy folder playlist", "Nazwa folderu", "", "Folder powstanie też w 39player." + groupHint(lib, d.parent),
            { dialog = null }) { name ->
            runCatching { lib.createPlaylistFolder(d.parent, name) }.fold({ dialog = null; null }, { it.message })
        }
        is PlDialog.RenameGroup -> NameDialog("Nazwa grupy", "Nazwa", d.group.name, "Nazwa zmieni się też w 39player na PC.", { dialog = null }) { name ->
            runCatching { lib.renamePlaylistGroup(d.group.id, name) }.fold({ dialog = null; null }, { it.message })
        }
        null -> {}
    }
    report?.let { text -> ReportDialog("Raport importu playlist", text) { report = null } }
}

private fun groupHint(lib: Library, folder: String): String {
    val gr = lib.playlistGroups().firstOrNull { it.prefix == PlPath.prefix(PlPath.group(folder)) } ?: return ""
    val rest = PlPath.rest(folder)
    return if (lib.playlistGroups().size > 1) " Miejsce: ${gr.name}" + (if (rest.isNotEmpty()) " › ${rest.replace("/", " › ")}" else "") + "." else ""
}

/** Zawartość folderu (albo korzenia grupy): podfoldery, potem playlisty. */
private fun androidx.compose.foundation.lazy.LazyListScope.folderContent(
    folder: String, folders: List<String>, lists: List<PlaylistRow>, keyPrefix: String,
) {
    val subs = folders.filter { PlPath.parent(it) == folder }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { PlPath.name(it) })
    val pls = lists.filter { it.kind != "dir" && PlPath.parent(it.rel) == folder }
    if (subs.isEmpty() && pls.isEmpty()) {
        item(key = "$keyPrefix:empty:$folder") {
            Text("Brak playlist", Modifier.padding(horizontal = 56.dp, vertical = 8.dp), color = C39.Text3, fontSize = 13.sp)
        }
        return
    }
    items(subs.size, key = { "$keyPrefix:d:${subs[it]}" }) { i ->
        val f = subs[i]
        val inside = lists.count { it.kind != "dir" && (PlPath.parent(it.rel) == f || PlPath.parent(it.rel).startsWith("$f/")) }
        FolderRowView(PlPath.name(f), inside) { Nav.go(Route.PlaylistFolder(f, PlPath.name(f))) }
    }
    items(pls.size, key = { "$keyPrefix:p:${pls[it].rel}" }) { i -> PlaylistRowView(pls[i]) }
}

@Composable
private fun GroupHeader(
    gr: PlaylistGroup, showName: Boolean, onRename: () -> Unit, onNewPlaylist: () -> Unit, onNewFolder: () -> Unit,
    onImport: () -> Unit, onExport: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (gr.id == "tel") Icons39.SdCard else Icons39.Computer, null, Modifier.size(18.dp), tint = accent)
        Spacer(Modifier.width(8.dp))
        Text(if (showName) gr.name.uppercase() else "PLAYLISTY", Modifier.weight(1f), color = accent, fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (showName) SmallIconButton(Icons39.Edit, "Zmień nazwę grupy", tint = C39.Text3, size = 18.dp) { onRename() }
        Box {
            SmallIconButton(Icons39.More, "Więcej", tint = C39.Text3, size = 20.dp) { menu = true }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text("Nowa playlista…") }, onClick = { menu = false; onNewPlaylist() })
                DropdownMenuItem(text = { Text("Nowy folder…") }, onClick = { menu = false; onNewFolder() })
                DropdownMenuItem(text = { Text("Importuj playlisty…") }, onClick = { menu = false; onImport() })
                DropdownMenuItem(text = { Text("Eksportuj wszystkie…") }, onClick = { menu = false; onExport() })
                if (showName) DropdownMenuItem(text = { Text("Zmień nazwę grupy…") }, onClick = { menu = false; onRename() })
            }
        }
    }
}

@Composable
private fun FolderRowView(name: String, count: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons39.Folder, null, Modifier.size(24.dp), tint = C39.Gold)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Folder · playlisty: $count", color = C39.Text3, fontSize = 12.sp)
        }
        Icon(Icons39.Chevron, null, Modifier.size(20.dp), tint = C39.Text3)
    }
}

@Composable
private fun PlaylistRowView(p: PlaylistRow) {
    val g = App.graph
    val pinned = g.offline.isPlaylistPinned(p.rel)
    Row(
        Modifier.fillMaxWidth().clickable { Nav.go(Route.Playlist(p.rel, p.name)) }.padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons39.PlaylistPlay, null, Modifier.size(24.dp), tint = LocalAccent.current)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                T.tracks(p.count) + (if (p.missing > 0) " · brakujących plików: ${p.missing}" else "") +
                    (if (p.kind == "local") " · utworzona na telefonie" else ""),
                color = C39.Text3, fontSize = 12.sp,
            )
        }
        if (pinned) Icon(Icons39.DownloadDone, "Offline", Modifier.size(18.dp), tint = LocalAccent.current)
    }
}

/** Okno z polem nazwy; [onConfirm] zwraca komunikat błędu albo null (okno zamyka wywołujący). */
@Composable
internal fun NameDialog(title: String, label: String, initial: String, hint: String?, onDismiss: () -> Unit,
                        onConfirm: (String) -> String?) {
    var name by remember { mutableStateOf(initial) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(name, { name = it; err = null }, label = { Text(label) }, singleLine = true)
                err?.let { Text(it, color = C39.Warn, fontSize = 12.sp) }
                if (hint != null) Text(hint, color = C39.Text3, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        },
        confirmButton = { TextButton(onClick = { err = onConfirm(name) }) { Text("Zapisz") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
internal fun ReportDialog(title: String, text: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text(text, fontSize = 12.sp, color = C39.Text2)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        dismissButton = {
            TextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text)
                ctx.startActivity(Intent.createChooser(send, "Udostępnij raport").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("Udostępnij") }
        },
    )
}

// ------------------------------------------------------------------------------------------------ import / eksport

private fun displayName(ctx: Context, uri: Uri): String =
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "playlista"

/** Import plików playlist do [folder] (korzeń grupy albo folder). Zwraca tekst raportu. */
internal fun importPlaylists(ctx: Context, lib: Library, uris: List<Uri>, folder: String): String {
    val matcher = PlaylistIO.Matcher(lib.allTrackRels())
    val results = ArrayList<PlaylistIO.Imported>()
    for (uri in uris.sortedBy { displayName(ctx, it).lowercase() }) {
        val file = displayName(ctx, uri)
        val base = file.substringBeforeLast('.').ifEmpty { file }
        val entries = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { PlaylistIO.parse(PlaylistIO.decode(it.readBytes())) } ?: emptyList()
        }.getOrElse {
            results += PlaylistIO.Imported(file, base, null, 0, emptyList(), emptyList(), 0, it.message); continue
        }
        val (ids, matches, dups) = PlaylistIO.matchEntries(entries, matcher)
        val name = lib.uniquePlaylistName(folder, base)
        val res = runCatching {
            val rel = lib.createPlaylist(name, folder)
            if (ids.isNotEmpty()) lib.addToPlaylist(rel, lib.tracks(ids))
            rel
        }
        results += PlaylistIO.Imported(file, name, res.getOrNull(), entries.size, ids, matches, dups, res.exceptionOrNull()?.message)
    }
    return PlaylistIO.report(results, matcher.commonPrefix())
}

/** Eksport jednej playlisty do pliku wskazanego przez użytkownika. Zwraca liczbę utworów. */
internal fun exportPlaylistTo(ctx: Context, lib: Library, rel: String, uri: Uri): Int {
    val rows = lib.playlistTracks(rel)
    val prefix = PlaylistIO.phonePrefix(App.graph.settings.mirrorList().firstOrNull())
    ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(PlaylistIO.format(rows, prefix).toByteArray(Charsets.UTF_8)) }
        ?: error("Nie można zapisać pliku")
    return rows.size
}

/** Eksport wszystkich playlist folderu (z podfolderami) do folderu wybranego w systemie. Zwraca opis wyniku. */
internal fun exportFolderTo(ctx: Context, lib: Library, folder: String, tree: Uri): String {
    val cr = ctx.contentResolver
    val prefix = PlaylistIO.phonePrefix(App.graph.settings.mirrorList().firstOrNull())
    val rootDoc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    val dirs = HashMap<String, Uri>().apply { put(folder, rootDoc) }
    fun dirFor(f: String): Uri {
        dirs[f]?.let { return it }
        val parent = dirFor(PlPath.parent(f))
        val made = DocumentsContract.createDocument(cr, parent, DocumentsContract.Document.MIME_TYPE_DIR, PlPath.name(f))
            ?: error("Nie można utworzyć folderu ${PlPath.name(f)}")
        dirs[f] = made
        return made
    }
    val lists = lib.playlists().filter {
        it.kind != "dir" && PlPath.group(it.rel) == PlPath.group(folder) &&
            (PlPath.parent(it.rel) == folder || PlPath.parent(it.rel).startsWith(if (PlPath.isGroupRoot(folder)) folder else "$folder/"))
    }
    var n = 0
    for (p in lists) {
        val dir = dirFor(PlPath.parent(p.rel))
        val doc = DocumentsContract.createDocument(cr, dir, "audio/x-mpegurl", "${p.name}.m3u8") ?: continue
        cr.openOutputStream(doc, "wt")?.use { it.write(PlaylistIO.format(lib.playlistTracks(p.rel), prefix).toByteArray(Charsets.UTF_8)) }
        n++
    }
    return "Zapisano playlisty: $n" + (if (prefix.isNotEmpty()) " (ścieżki od $prefix)" else "")
}
