package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File

/**
 * Multi-asset linear timeline editor. Photos and video clips are kept as URIs and fed
 * sequentially to Media3; optional background audio is a separate looping sequence.
 */
@OptIn(UnstableApi::class)
class MediaStudioActivity : Activity() {
    private data class Clip(val uri: Uri, val isImage: Boolean, val label: String)
    private val pickMediaRequest = 9101
    private val pickAudioRequest = 9102
    private val clips = mutableListOf<Clip>()
    private var backgroundAudio: Uri? = null
    private lateinit var timeline: LinearLayout
    private lateinit var selectionStatus: TextView
    private lateinit var exportStatus: TextView
    private lateinit var exportButton: Button
    private var transformer: Transformer? = null
    private var outputFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
            setBackgroundColor(0xFF10141D.toInt())
        }
        root.addView(TextView(this).apply {
            text = "STUDIO WIDEO — OŚ CZASU"
            textSize = 22f
            setTextColor(-1)
            setPadding(0, 0, 0, 8)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Układaj zdjęcia i filmy w kolejności, przesuwaj klipy, usuwaj je i dodaj osobną ścieżkę muzyczną. Eksport MP4 H.264 wykonuje Media3/MediaCodec w tle."
            textSize = 13f
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 0, 0, 12)
        }, wrap())
        addButton(root, "＋ Dodaj zdjęcia i klipy wideo") { chooseMedia() }
        addButton(root, "♫ Dodaj podkład audio") { chooseAudio() }
        selectionStatus = TextView(this).apply {
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 10, 0, 8)
        }
        root.addView(selectionStatus, wrap())
        timeline = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(timeline, wrap())
        exportButton = Button(this).apply {
            text = "Eksportuj oś czasu do MP4"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { exportTimeline() }
        }
        root.addView(exportButton, wrap())
        exportStatus = TextView(this).apply {
            text = "Dodaj co najmniej jeden klip."
            setTextColor(0xFFB7C4D8.toInt())
            setPadding(0, 12, 0, 0)
        }
        root.addView(exportStatus, wrap())
        addButton(root, "Wyczyść oś czasu") {
            clips.clear()
            backgroundAudio = null
            renderTimeline()
        }
        addButton(root, "Informacje i ograniczenia") {
            AlertDialog.Builder(this).setTitle("Silnik montażu")
                .setMessage("Działa liniowa oś czasu z kolejnością klipów, usuwaniem/przesuwaniem, zdjęciami, filmami i osobną zapętloną ścieżką audio. W tej wersji nie ma jeszcze podglądu klatka-po-klatce, precyzyjnego przycinania uchwytami, wielu nakładających się ścieżek wideo, przejść przenikania ani klatek kluczowych. Niektóre kombinacje kodeków zależą od Android MediaCodec w telefonie.")
                .setPositiveButton("OK", null).show()
        }
        setContentView(android.widget.ScrollView(this).apply { isFillViewport = true; addView(root) })
        renderTimeline()
    }

    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun addButton(root: LinearLayout, label: String, action: () -> Unit) {
        root.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }, wrap())
    }

    private fun chooseMedia() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, pickMediaRequest)
    }

    private fun chooseAudio() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, pickAudioRequest)
    }

    @Deprecated("Kept for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        val flags = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
        if (requestCode == pickAudioRequest) {
            val uri = data.data ?: return
            try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) {}
            backgroundAudio = uri
            renderTimeline()
            return
        }
        if (requestCode != pickMediaRequest) return
        try {
            fun add(uri: Uri) {
                val mime = contentResolver.getType(uri).orEmpty()
                if (!mime.startsWith("image/") && !mime.startsWith("video/")) return
                if (clips.any { it.uri == uri }) return
                try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) {}
                val label = queryName(uri) ?: if (mime.startsWith("image/")) "Zdjęcie" else "Film"
                clips.add(Clip(uri, mime.startsWith("image/"), label))
            }
            data.clipData?.let { clip -> for (i in 0 until clip.itemCount) add(clip.getItemAt(i).uri) }
                ?: data.data?.let { add(it) }
            renderTimeline()
        } catch (e: Exception) {
            toast("Nie udało się dodać materiałów: ${e.message}")
        }
    }

    private fun queryName(uri: Uri): String? {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) return cursor.getString(index)
                }
            }
        return null
    }

    private fun renderTimeline() {
        timeline.removeAllViews()
        selectionStatus.text = "Klipy na osi: ${clips.size} • Podkład audio: ${if (backgroundAudio == null) "brak" else "dodany"}"
        clips.forEachIndexed { index, clip ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(10, 8, 10, 8)
                setBackgroundColor(0xFF222936.toInt())
            }
            row.addView(TextView(this).apply {
                text = "${index + 1}. ${if (clip.isImage) "OBRAZ" else "WIDEO"} — ${clip.label}"
                setTextColor(-1)
                textSize = 14f
            }, wrap())
            val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun control(label: String, action: () -> Unit) {
                controls.addView(Button(this@MediaStudioActivity).apply {
                    text = label; isAllCaps = false; textSize = 11f
                    setOnClickListener { action() }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            control("↑") { if (index > 0) { val item = clips.removeAt(index); clips.add(index - 1, item); renderTimeline() } }
            control("↓") { if (index < clips.lastIndex) { val item = clips.removeAt(index); clips.add(index + 1, item); renderTimeline() } }
            control("Usuń") { clips.removeAt(index); renderTimeline() }
            row.addView(controls, wrap())
            timeline.addView(row, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 6 })
        }
        if (backgroundAudio != null) {
            addButton(timeline, "Usuń podkład audio") { backgroundAudio = null; renderTimeline() }
        }
        exportButton.isEnabled = clips.isNotEmpty() && transformer == null
    }

    private fun exportTimeline() {
        if (clips.isEmpty() || transformer != null) return
        exportButton.isEnabled = false
        exportStatus.text = "Przygotowywanie osi czasu…"
        try {
            val editedClips = clips.map { clip ->
                val item = if (clip.isImage) {
                    MediaItem.Builder().setUri(clip.uri).setImageDurationMs(3000).build()
                } else MediaItem.fromUri(clip.uri)
                EditedMediaItem.Builder(item).build()
            }
            val videoSequence = EditedMediaItemSequence.Builder(
                setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)
            ).addItems(editedClips).build()
            val sequences = mutableListOf(videoSequence)
            backgroundAudio?.let { audioUri ->
                val audioItem = EditedMediaItem.Builder(MediaItem.fromUri(audioUri)).build()
                val audioSequence = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
                    .addItem(audioItem)
                    .setIsLooping(true)
                    .build()
                sequences.add(audioSequence)
            }
            val composition = Composition.Builder(sequences).build()
            val destination = File(cacheDir, "all-photo-ai-${System.currentTimeMillis()}.mp4")
            outputFile = destination
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    try {
                        val values = ContentValues().apply {
                            put(MediaStore.Video.Media.DISPLAY_NAME, "ALL-PHOTO-AI-${System.currentTimeMillis()}.mp4")
                            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/ALL Photo AI Studio")
                        }
                        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                            ?: error("Nie można utworzyć pliku w Galerii")
                        contentResolver.openOutputStream(uri)?.use { out ->
                            destination.inputStream().buffered().use { input -> input.copyTo(out) }
                        } ?: error("Nie można zapisać filmu")
                        exportStatus.text = "Gotowe. Film MP4 zapisano w Galerii."
                        toast("Film został utworzony")
                    } catch (e: Exception) {
                        exportStatus.text = "Eksport zakończony, ale zapis nie powiódł się: ${e.message}"
                        toast("Błąd zapisu filmu")
                    } finally {
                        destination.delete()
                        transformer = null
                        outputFile = null
                        renderTimeline()
                    }
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    exportStatus.text = "Nie udało się utworzyć filmu: ${exportException.message}"
                    destination.delete()
                    transformer = null
                    outputFile = null
                    renderTimeline()
                }
            }
            transformer = Transformer.Builder(this)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(listener)
                .build()
            transformer!!.start(composition, destination.absolutePath)
            exportStatus.text = "Renderowanie MP4… nie zamykaj aplikacji podczas eksportu."
        } catch (e: Exception) {
            outputFile?.delete()
            outputFile = null
            transformer = null
            exportStatus.text = "Błąd uruchomienia eksportu: ${e.message}"
            renderTimeline()
        }
    }

    override fun onDestroy() {
        transformer?.cancel()
        transformer = null
        outputFile?.delete()
        outputFile = null
        super.onDestroy()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
