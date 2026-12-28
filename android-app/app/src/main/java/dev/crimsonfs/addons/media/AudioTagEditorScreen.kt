package dev.crimsonfs.addons.media

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.images.ArtworkFactory
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Audio Tag Editor powered by `com.github.Adonai:jaudiotagger:2.3.13` (LGPL-2.1+).
 * Writes via a sibling `.crimson.tmp` copy and atomically replaces the original on commit.
 */
@Composable
fun AudioTagEditorScreen(
    filePath: String,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioFile = remember(filePath) { File(filePath) }

    var title by remember(filePath) { mutableStateOf("") }
    var artist by remember(filePath) { mutableStateOf("") }
    var album by remember(filePath) { mutableStateOf("") }
    var year by remember(filePath) { mutableStateOf("") }
    var track by remember(filePath) { mutableStateOf("") }
    var genre by remember(filePath) { mutableStateOf("") }
    var coverBytes by remember(filePath) { mutableStateOf<ByteArray?>(null) }
    var coverMime by remember(filePath) { mutableStateOf("image/jpeg") }
    var coverDirty by remember(filePath) { mutableStateOf(false) }
    var error by remember(filePath) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Could not read selected image.")
                    bytes to mime
                }
            }
            loaded.onSuccess { (b, m) ->
                coverBytes = b
                coverMime = m
                coverDirty = true
            }.onFailure { onMessage(it.message ?: "Could not load cover art.") }
        }
    }

    BackHandler { onBack() }

    LaunchedEffect(filePath) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val af = AudioFileIO.read(audioFile)
                val tag = af.tag
                listOf(
                    tag?.getFirst(FieldKey.TITLE) ?: "",
                    tag?.getFirst(FieldKey.ARTIST) ?: "",
                    tag?.getFirst(FieldKey.ALBUM) ?: "",
                    tag?.getFirst(FieldKey.YEAR) ?: "",
                    tag?.getFirst(FieldKey.TRACK) ?: "",
                    tag?.getFirst(FieldKey.GENRE) ?: "",
                ) to tag?.firstArtwork?.binaryData
            }
        }
        loaded.onSuccess { (fields, art) ->
            title = fields[0]; artist = fields[1]; album = fields[2]
            year = fields[3]; track = fields[4]; genre = fields[5]
            coverBytes = art
            error = null
        }.onFailure { error = it.message ?: "Could not read audio tags." }
    }

    val coverBitmap = remember(coverBytes) {
        coverBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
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
                Text("Audio Tag Editor", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(audioFile.name, color = palette.muted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            error?.let { Text(it, color = palette.danger, fontSize = 13.sp) }

            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (coverBitmap != null) {
                        Image(
                            bitmap = coverBitmap.asImageBitmap(),
                            contentDescription = "Cover art",
                            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)),
                        )
                    } else {
                        Surface(
                            color = palette.bg,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(64.dp),
                        ) {
                            Text("No art", color = palette.muted, fontSize = 10.sp, modifier = Modifier.padding(14.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    OutlinedButton(onClick = { coverPicker.launch("image/*") }) {
                        Text("Replace cover art", color = palette.accent)
                    }
                }
            }

            OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(artist, { artist = it }, label = { Text("Artist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(album, { album = it }, label = { Text("Album") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(year, { year = it }, label = { Text("Year") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(track, { track = it }, label = { Text("Track") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            OutlinedTextField(genre, { genre = it }, label = { Text("Genre") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            Spacer(Modifier.height(4.dp))
            Button(
                enabled = !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            val ext = audioFile.extension.ifEmpty { "mp3" }
                            val tmp = File(audioFile.parentFile, ".${audioFile.nameWithoutExtension}.crimson.tmp.$ext")
                            runCatching {
                                FileInputStream(audioFile).use { inp ->
                                    FileOutputStream(tmp).use { out -> inp.copyTo(out, 256 * 1024); out.fd.sync() }
                                }
                                val af = AudioFileIO.read(tmp)
                                val tag = af.tagOrCreateAndSetDefault
                                tag.setField(FieldKey.TITLE, title)
                                tag.setField(FieldKey.ARTIST, artist)
                                tag.setField(FieldKey.ALBUM, album)
                                tag.setField(FieldKey.YEAR, year)
                                tag.setField(FieldKey.TRACK, track)
                                tag.setField(FieldKey.GENRE, genre)
                                if (coverDirty && coverBytes != null) {
                                    tag.deleteArtworkField()
                                    val art = ArtworkFactory.getNew().apply {
                                        binaryData = coverBytes
                                        mimeType = coverMime
                                    }
                                    tag.setField(art)
                                }
                                af.commit()
                                check(tmp.renameTo(audioFile) || (audioFile.delete() && tmp.renameTo(audioFile))) {
                                    "Could not commit updated audio file."
                                }
                            }.onFailure { tmp.delete() }
                        }
                        saving = false
                        res.onSuccess {
                            coverDirty = false
                            onMessage("Saved tags for ${audioFile.name}")
                        }.onFailure { onMessage(it.message ?: "Failed saving tags.") }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (saving) "Saving…" else "Save tags atomically", fontWeight = FontWeight.Bold)
            }
            Text("Powered by jaudiotagger 2.3.13 (LGPL-2.1+).", color = palette.muted, fontSize = 11.sp)
        }
    }
}
