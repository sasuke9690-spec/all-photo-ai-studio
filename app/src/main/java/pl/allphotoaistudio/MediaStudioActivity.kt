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
 * Lightweight media studio. Builds MP4 slideshows from selected photos using Media3's
 * hardware-accelerated media pipeline. The source images are referenced by URI and are
 * not all decoded into app memory at once.
 */
@OptIn(UnstableApi::class)
class MediaStudioActivity : Activity() {
    private val pickImagesRequest = 9101
    private val selectedImages = mutableListOf<Uri>()
    private lateinit var selectionStatus: TextView
    private lateinit var exportStatus: TextView
    private lateinit var exportButton: Button
    private var transformer: Transformer? = null
    private var outputFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
            setBackgroundColor(0xFF10141D.toInt())
        }
        root.addView(TextView(this).apply {
            text = "STUDIO WIDEO I ANIMACJI 2D"
            textSize = 22f
            setTextColor(-1)
            setPadding(0, 0, 0, 12)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Twórz film MP4 z wielu zdjęć. Każde zdjęcie staje się klipem, a Media3 łączy je w jeden materiał. Eksport jest wykonywany asynchronicznie przez Android MediaCodec."
            textSize = 14f
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 0, 0, 16)
        }, wrap())
        addButton(root, "＋ Wybierz wiele zdjęć") { chooseImages() }
        selectionStatus = TextView(this).apply {
            text = "Nie wybrano zdjęć."
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 12, 0, 12)
        }
        root.addView(selectionStatus, wrap())
        exportButton = Button(this).apply {
            text = "Utwórz film MP4 ze zdjęć"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { exportSlideshow() }
        }
        root.addView(exportButton, wrap())
        exportStatus = TextView(this).apply {
            text = "Wybierz co najmniej jedno zdjęcie. Film zostanie zapisany w Galerii."
            setTextColor(0xFFB7C4D8.toInt())
            setPadding(0, 16, 0, 0)
        }
        root.addView(exportStatus, wrap())
        addButton(root, "Wyczyść wybór") {
            selectedImages.clear()
            updateSelection()
        }
        addButton(root, "Informacje o formatach") {
            AlertDialog.Builder(this)
                .setTitle("Obsługa multimediów")
                .setMessage("Ta wersja tworzy filmy MP4 H.264 z sekwencji zdjęć. GIF, wielościeżkowa oś czasu, zaawansowane przejścia, eksport 3D i renderowanie modeli 3D wymagają osobnych modułów i nie są jeszcze dostępne w tym ekranie.")
                .setPositiveButton("OK", null)
                .show()
        }
        setContentView(root)
    }

    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun addButton(root: LinearLayout, label: String, action: () -> Unit) {
        root.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }, wrap())
    }

    private fun chooseImages() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, pickImagesRequest)
    }

    @Deprecated("Kept for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != pickImagesRequest || resultCode != RESULT_OK || data == null) return
        try {
            val flags = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
            data.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) {
                    val uri = clip.getItemAt(i).uri
                    if (!selectedImages.contains(uri)) selectedImages.add(uri)
                    try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) {}
                }
            } ?: data.data?.let { uri ->
                if (!selectedImages.contains(uri)) selectedImages.add(uri)
                try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) {}
            }
            updateSelection()
        } catch (e: Exception) {
            toast("Nie udało się dodać zdjęć: ${e.message}")
        }
    }

    private fun updateSelection() {
        selectionStatus.text = if (selectedImages.isEmpty()) "Nie wybrano zdjęć."
            else "Wybrano zdjęć: ${selectedImages.size}. Kolejność odpowiada kolejności zaznaczenia."
        exportButton.isEnabled = selectedImages.isNotEmpty() && transformer == null
    }

    private fun exportSlideshow() {
        if (selectedImages.isEmpty()) return
        exportButton.isEnabled = false
        exportStatus.text = "Przygotowywanie filmu…"
        val clips = selectedImages.map { uri ->
            val image = MediaItem.Builder()
                .setUri(uri)
                .setImageDurationMs(3000)
                .build()
            EditedMediaItem.Builder(image).setFrameRate(30).build()
        }
        val sequence = EditedMediaItemSequence.withAudioAndVideoFrom(clips)
        val composition = Composition.Builder(sequence).build()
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
                    updateSelection()
                }
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                exportStatus.text = "Nie udało się utworzyć filmu: ${exportException.message}"
                destination.delete()
                transformer = null
                outputFile = null
                updateSelection()
            }
        }

        try {
            val engine = Transformer.Builder(this)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(listener)
                .build()
            transformer = engine
            engine.start(composition, destination.absolutePath)
            exportStatus.text = "Renderowanie MP4… nie zamykaj aplikacji podczas eksportu."
        } catch (e: Exception) {
            destination.delete()
            transformer = null
            outputFile = null
            exportStatus.text = "Błąd uruchomienia eksportu: ${e.message}"
            updateSelection()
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
