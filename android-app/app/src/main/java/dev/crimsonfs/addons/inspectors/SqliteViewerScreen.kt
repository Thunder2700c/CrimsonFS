package dev.crimsonfs.addons.inspectors

import android.database.sqlite.SQLiteDatabase
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val SQL_PAGE_SIZE = 50

/**
 * Read-only SQLite Viewer built on Android's native `SQLiteDatabase` (zero extra DB dependency).
 * Copies the target DB into `cacheDir/sqlite_inspect/` so live databases are never touched or locked.
 */
@Composable
fun SqliteViewerScreen(
    filePath: String,
    onBack: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val srcFile = remember(filePath) { File(filePath) }

    var cachedDb by remember(filePath) { mutableStateOf<File?>(null) }
    var tables by remember(filePath) { mutableStateOf<List<String>>(emptyList()) }
    var selectedTable by remember(filePath) { mutableStateOf<String?>(null) }
    var columns by remember(filePath) { mutableStateOf<List<String>>(emptyList()) }
    var schemaInfo by remember(filePath) { mutableStateOf<List<String>>(emptyList()) }
    var rows by remember(filePath) { mutableStateOf<List<List<String>>>(emptyList()) }
    var page by remember(filePath) { mutableIntStateOf(0) }
    var filterText by remember { mutableStateOf("") }
    var error by remember(filePath) { mutableStateOf<String?>(null) }

    BackHandler { onBack() }

    DisposableEffect(filePath) {
        onDispose { cachedDb?.delete() }
    }

    LaunchedEffect(filePath) {
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "sqlite_inspect").apply { mkdirs() }
                val copy = File(dir, "inspect_${System.nanoTime()}.db")
                srcFile.inputStream().use { inp -> copy.outputStream().use { out -> inp.copyTo(out, 256 * 1024) } }
                val names = mutableListOf<String>()
                SQLiteDatabase.openDatabase(copy.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name", null).use { c ->
                        while (c.moveToNext()) names += c.getString(0)
                    }
                }
                copy to names
            }
        }
        res.onSuccess { (copy, names) ->
            cachedDb = copy
            tables = names
            selectedTable = names.firstOrNull()
        }.onFailure { error = it.message ?: "Not a valid SQLite database." }
    }

    LaunchedEffect(cachedDb, selectedTable, page, filterText) {
        val dbFile = cachedDb ?: return@LaunchedEffect
        val tbl = selectedTable ?: return@LaunchedEffect
        val safeTbl = "\"" + tbl.replace("\"", "\"\"") + "\""
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    val cols = mutableListOf<String>()
                    val schema = mutableListOf<String>()
                    db.rawQuery("PRAGMA table_info($safeTbl)", null).use { c ->
                        while (c.moveToNext()) {
                            val name = c.getString(1)
                            val type = c.getString(2) ?: "ANY"
                            val pk = if (c.getInt(5) != 0) " PK" else ""
                            cols += name
                            schema += "$name: $type$pk"
                        }
                    }
                    val offset = page * SQL_PAGE_SIZE
                    val dataRows = mutableListOf<List<String>>()
                    db.rawQuery("SELECT * FROM $safeTbl LIMIT $SQL_PAGE_SIZE OFFSET $offset", null).use { c ->
                        while (c.moveToNext()) {
                            val row = List(c.columnCount) { idx ->
                                runCatching { c.getString(idx) ?: "NULL" }.getOrDefault("<BLOB>")
                            }
                            if (filterText.isBlank() || row.any { it.contains(filterText, ignoreCase = true) }) {
                                dataRows += row
                            }
                        }
                    }
                    Triple(cols, schema, dataRows)
                }
            }
        }
        loaded.onSuccess { (cols, schema, dataRows) ->
            columns = cols
            schemaInfo = schema
            rows = dataRows
        }.onFailure { error = it.message ?: "Failed querying table." }
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = palette.text)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("SQLite Viewer (read-only)", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(srcFile.name, color = palette.muted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        error?.let {
            Text(it, color = palette.danger, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
        }

        if (tables.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(tables) { tbl ->
                    val active = tbl == selectedTable
                    Surface(
                        color = if (active) palette.accentSoft else palette.surface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (active) palette.accent else palette.border),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                            selectedTable = tbl
                            page = 0
                        },
                    ) {
                        Text(
                            tbl,
                            color = if (active) palette.accent else palette.text,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            if (schemaInfo.isNotEmpty()) {
                Text(
                    schemaInfo.joinToString(" · "),
                    color = palette.muted,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }

            OutlinedTextField(
                value = filterText,
                onValueChange = { filterText = it },
                placeholder = { Text("Filter current page rows", fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )

            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                if (columns.isNotEmpty()) {
                    item {
                        Text(
                            columns.joinToString(" | "),
                            color = palette.accent,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        )
                    }
                }
                items(rows) { r ->
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.5.dp, palette.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            r.joinToString(" | "),
                            color = palette.text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(8.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(enabled = page > 0, onClick = { page -= 1 }) { Text("Prev") }
                Text("Page ${page + 1} (${rows.size} rows)", color = palette.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                OutlinedButton(enabled = rows.size >= SQL_PAGE_SIZE, onClick = { page += 1 }) { Text("Next") }
            }
        }
    }
}
