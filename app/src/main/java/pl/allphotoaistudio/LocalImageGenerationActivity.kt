package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.*
import androidx.documentfile.provider.DocumentFile
import com.google.mediapipe.framework.image.BitmapExtractor
import com.google.mediapipe.tasks.vision.imagegenerator.ImageGenerator
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import java.util.concurrent.atomic.AtomicBoolean

/** On-device Stable Diffusion 1.5 generation through MediaPipe Image Generator. */
class LocalImageGenerationActivity : Activity() {
    private val folderRequest = 9821
    private lateinit var prompt: EditText
    private lateinit var status: TextView
    private lateinit var preview: ImageView
    private lateinit var generateButton: Button
    private lateinit var downloadButton: Button
    private lateinit var steps: Spinner
    private var resultBitmap: Bitmap? = null
    private var generator: ImageGenerator? = null
    private val busy = AtomicBoolean(false)
    private val modelDir by lazy { File(filesDir, "image_generator/bins") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
            setBackgroundColor(0xFF10141D.toInt())
        }
        root.addView(TextView(this).apply {
            text = "LOKALNE GENEROWANIE OBRAZÓW AI"
            textSize = 21f
            setTextColor(Color.WHITE)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Silnik MediaPipe Image Generator (Stable Diffusion 1.5). Generowanie odbywa się na telefonie, bez wysyłania promptu ani obrazu do serwera. Przy pierwszym użyciu trzeba zaimportować katalog modelu przekonwertowanego do formatu MediaPipe."
            textSize = 13f
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 8, 0, 10)
        }, wrap())
        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(0xFF293344.toInt())
            contentDescription = "Wynik lokalnego generowania obrazu"
        }
        root.addView(preview, LinearLayout.LayoutParams(-1, dp(300)))
        prompt = EditText(this).apply {
            hint = "Opisz obraz, który ma utworzyć AI"
            setText("photorealistic cinematic landscape, detailed, natural lighting")
            minLines = 3
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF9EADBF.toInt())
        }
        root.addView(prompt, wrap())
        root.addView(TextView(this).apply {
            text = "Liczba kroków generowania"
            setTextColor(Color.WHITE)
        }, wrap())
        steps = Spinner(this).apply {
            adapter = ArrayAdapter(this@LocalImageGenerationActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("20", "25", "30", "40"))
            setSelection(1)
        }
        root.addView(steps, wrap())
        downloadButton = Button(this).apply {
            text = "Pobierz gotowy model SD 1.5 (ok. 2,07 GB)"
            isAllCaps = false
            setOnClickListener { downloadVerifiedModel() }
        }
        root.addView(downloadButton, wrap())
        addButton(root, "Importuj własny katalog modelu MediaPipe") { chooseModelFolder() }
        generateButton = Button(this).apply {
            text = "Generuj obraz lokalnie"
            isAllCaps = false
            setOnClickListener { generate() }
        }
        root.addView(generateButton, wrap())
        addButton(root, "Zapisz wynik w Galerii") { saveResult() }
        status = TextView(this).apply {
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 12, 0, 8)
            text = modelStatus()
        }
        root.addView(status, wrap())
        root.addView(TextView(this).apply {
            text = "Ważne: potrzebny jest kompletny katalog plików modelu Stable Diffusion 1.5 zgodnego z MediaPipe Image Generator, a nie zwykły plik .safetensors/.ckpt ani pojedynczy .tflite. Model musi być legalnie pozyskany i wcześniej przekonwertowany oficjalnym skryptem. Ta integracja uruchamia generowanie tekst-na-obraz; edycja konkretnego zdjęcia (np. zmiana ubrań lub sylwetki) wymaga dodatkowego modelu warunkującego/inpainting i nie jest jeszcze udostępniona w tym ekranie. Silnik jest eksperymentalny i może zużywać dużo RAM oraz energii."
            textSize = 11f
            setTextColor(0xFFFFCC80.toInt())
            setPadding(0, 12, 0, 0)
        }, wrap())
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    companion object {
        private const val MODEL_ARCHIVE_URL = "https://huggingface.co/cuesetac/sd15-mediapipe/resolve/main/sd15-mediapipe.zip"
        private const val MODEL_ARCHIVE_SHA256 = "b8de2f5c339b63d9b9fb6c17d56b73128597e1189bda43965d86bc829b3cfc96"
        private const val MAX_ARCHIVE_BYTES = 3L * 1024 * 1024 * 1024
        private const val MAX_EXPANDED_BYTES = 4L * 1024 * 1024 * 1024
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun addButton(root: LinearLayout, label: String, action: () -> Unit) {
        root.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() } }, wrap())
    }

    private fun chooseModelFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, folderRequest)
    }

    @Deprecated("Compatibility with Android document picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != folderRequest || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
        status.text = "Importowanie modelu…"
        generateButton.isEnabled = false
        downloadButton.isEnabled = false
        Thread {
            try {
                val tree = DocumentFile.fromTreeUri(this, uri) ?: error("Nie można otworzyć wybranego katalogu")
                val staging = File(filesDir, "image_generator/importing").apply { deleteRecursively(); mkdirs() }
                val counter = CopyCounter()
                copyDirectory(tree, staging, counter)
                val binCount = staging.walkTopDown().count { it.isFile && it.extension.equals("bin", true) }
                if (binCount < 3) error("Katalog nie wygląda na kompletny model MediaPipe: znaleziono tylko $binCount plików .bin.")
                val target = modelDir
                target.deleteRecursively()
                target.parentFile?.mkdirs()
                if (!staging.renameTo(target)) {
                    staging.copyRecursively(target, overwrite = true)
                    staging.deleteRecursively()
                }
                runOnUiThread {
                    status.text = "Zaimportowano ${counter.files} plików (${formatBytes(counter.bytes)}). $binCount plików .bin. " + modelStatus()
                    generateButton.isEnabled = true
                    downloadButton.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Nie udało się zaimportować modelu: ${e.message}"
                    generateButton.isEnabled = true
                    downloadButton.isEnabled = true
                }
            }
        }.start()
    }

    private data class CopyCounter(var files: Int = 0, var bytes: Long = 0L)

    private fun copyDirectory(source: DocumentFile, target: File, counter: CopyCounter) {
        if (!source.isDirectory) error("Wybierz katalog zawierający pliki modelu")
        target.mkdirs()
        for (child in source.listFiles()) {
            val name = child.name ?: continue
            if (name == "." || name == ".." || name.contains('/') || name.contains('\\')) continue
            if (child.isDirectory) {
                copyDirectory(child, File(target, name), counter)
            } else if (child.isFile) {
                if (++counter.files > 4096) error("Model zawiera zbyt wiele plików (limit bezpieczeństwa: 4096).")
                val out = File(target, name)
                contentResolver.openInputStream(child.uri)?.use { input ->
                    FileOutputStream(out).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            counter.bytes += n
                            if (counter.bytes > 6L * 1024 * 1024 * 1024) error("Model przekracza limit importu 6 GB.")
                            if (filesDir.usableSpace < 512L * 1024 * 1024) error("Za mało wolnego miejsca. Zostaw co najmniej 512 MB zapasu.")
                            output.write(buffer, 0, n)
                        }
                    }
                } ?: error("Nie można odczytać pliku: $name")
            }
        }
    }


    /**
     * Downloads a community-converted SD 1.5 model and verifies its published SHA-256
     * before extracting any model data. The APK never redistributes the weights.
     */
    private fun downloadVerifiedModel() {
        AlertDialog.Builder(this)
            .setTitle("Licencja modelu Stable Diffusion 1.5")
            .setMessage("Pobierany model społecznościowy jest udostępniany na licencji CreativeML OpenRAIL-M. Przed pobraniem zapoznaj się z jej warunkami i ograniczeniami zastosowań. Model nie jest częścią APK; jest pobierany bezpośrednio z Hugging Face i weryfikowany sumą SHA-256.")
            .setPositiveButton("Akceptuję warunki — pobierz") { _, _ -> downloadVerifiedModelAfterConsent() }
            .setNeutralButton("Otwórz licencję") { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://huggingface.co/spaces/CompVis/stable-diffusion-license")))
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun downloadVerifiedModelAfterConsent() {
        if (!busy.compareAndSet(false, true)) return
        val requiredSpace = 6L * 1024 * 1024 * 1024
        if (filesDir.usableSpace < requiredSpace) {
            busy.set(false)
            return toast("Potrzeba co najmniej 6 GB wolnego miejsca na pobranie i rozpakowanie modelu.")
        }
        generateButton.isEnabled = false
        downloadButton.isEnabled = false
        status.text = "Przygotowuję pobieranie modelu SD 1.5…"
        Thread {
            val archive = File(filesDir, "image_generator/sd15-mediapipe.zip.part")
            val staging = File(filesDir, "image_generator/sd15-extracted")
            try {
                archive.parentFile?.mkdirs()
                archive.delete()
                val connection = (URL(MODEL_ARCHIVE_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 30000
                    readTimeout = 600000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "ALL-Photo-AI-Studio/1.8")
                }
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                try {
                    connection.connect()
                    if (connection.responseCode !in 200..299) error("Serwer modelu zwrócił HTTP ${connection.responseCode}.")
                    connection.inputStream.use { input ->
                        FileOutputStream(archive).use { output ->
                            val buffer = ByteArray(1024 * 1024)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                downloaded += n
                                if (downloaded > MAX_ARCHIVE_BYTES) error("Pobrany plik przekracza dozwolony rozmiar.")
                                digest.update(buffer, 0, n)
                                output.write(buffer, 0, n)
                                if (downloaded % (64L * 1024 * 1024) < n) {
                                    val progress = downloaded / (1024L * 1024)
                                    runOnUiThread { status.text = "Pobieranie modelu: ${progress} MB…" }
                                }
                            }
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualHash.equals(MODEL_ARCHIVE_SHA256, ignoreCase = true)) {
                    archive.delete()
                    error("Suma SHA-256 modelu nie pasuje. Plik został odrzucony.")
                }
                statusOnUi("Pobieranie zakończone. Bezpieczne rozpakowywanie modelu…")
                staging.deleteRecursively()
                staging.mkdirs()
                extractZipSafely(archive, staging)
                val modelRoot = staging.walkTopDown().filter { it.isDirectory }.firstOrNull { dir ->
                    dir.walkTopDown().count { it.isFile && it.extension.equals("bin", true) } >= 3 &&
                        File(dir, "bpe_simple_vocab_16e6.txt").isFile
                } ?: error("Archiwum nie zawiera oczekiwanego katalogu SD 1.5 MediaPipe.")
                modelDir.deleteRecursively()
                modelDir.parentFile?.mkdirs()
                if (!modelRoot.renameTo(modelDir)) {
                    modelRoot.copyRecursively(modelDir, overwrite = true)
                }
                staging.deleteRecursively()
                archive.delete()
                runOnUiThread {
                    status.text = "Model SD 1.5 pobrany i sprawdzony (SHA-256 zgodne). ${modelStatus()}"
                    generateButton.isEnabled = true
                    downloadButton.isEnabled = true
                    busy.set(false)
                }
            } catch (e: Exception) {
                archive.delete()
                staging.deleteRecursively()
                runOnUiThread {
                    status.text = "Nie udało się pobrać/rozpakować modelu: ${e.message}"
                    generateButton.isEnabled = true
                    downloadButton.isEnabled = true
                    busy.set(false)
                }
            }
        }.start()
    }

    private fun statusOnUi(message: String) = runOnUiThread { status.text = message }

    private fun extractZipSafely(zipFile: File, destination: File) {
        val root = destination.canonicalFile
        var entries = 0
        var expanded = 0L
        ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > 4096) error("Archiwum zawiera zbyt wiele elementów.")
                val output = File(destination, entry.name).canonicalFile
                if (output != root && !output.path.startsWith(root.path + File.separator)) {
                    error("Archiwum zawiera niedozwoloną ścieżkę.")
                }
                if (entry.isDirectory) {
                    output.mkdirs()
                } else {
                    output.parentFile?.mkdirs()
                    FileOutputStream(output).use { stream ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            val n = zip.read(buffer)
                            if (n < 0) break
                            expanded += n
                            if (expanded > MAX_EXPANDED_BYTES) error("Rozpakowany model przekracza limit bezpieczeństwa.")
                            if (filesDir.usableSpace < 512L * 1024 * 1024) error("Za mało wolnego miejsca podczas rozpakowywania.")
                            stream.write(buffer, 0, n)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun modelStatus(): String {
        if (!modelDir.isDirectory) return "Brak modelu. Zaimportuj katalog bins z kompletnymi plikami MediaPipe."
        val bins = modelDir.walkTopDown().count { it.isFile && it.extension.equals("bin", true) }
        return if (bins >= 3) "Katalog modelu jest dostępny ($bins plików .bin). Silnik zweryfikuje pełną zgodność podczas inicjalizacji."
        else "Katalog modelu jest niekompletny ($bins plików .bin)."
    }

    private fun formatBytes(value: Long): String = when {
        value >= 1024L * 1024 * 1024 -> String.format("%.2f GB", value / (1024.0 * 1024 * 1024))
        value >= 1024L * 1024 -> String.format("%.1f MB", value / (1024.0 * 1024))
        else -> "$value B"
    }

    private fun generate() {
        val text = prompt.text.toString().trim()
        if (text.isBlank()) return toast("Wpisz opis obrazu.")
        if (!busy.compareAndSet(false, true)) return
        generateButton.isEnabled = false
        downloadButton.isEnabled = false
        status.text = "Inicjalizowanie silnika i generowanie na urządzeniu…"
        val iterationCount = (steps.selectedItem?.toString()?.toIntOrNull() ?: 25).coerceIn(1, 60)
        val seed = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        Thread {
            try {
                if (!modelDir.isDirectory || modelDir.walkTopDown().count { it.isFile && it.extension.equals("bin", true) } < 3) {
                    error("Brak kompletnego modelu MediaPipe. Najpierw zaimportuj katalog bins.")
                }
                generator?.close()
                val options = ImageGenerator.ImageGeneratorOptions.builder()
                    .setImageGeneratorModelDirectory(modelDir.absolutePath)
                    .build()
                val active = ImageGenerator.createFromOptions(this, options)
                generator = active
                val generated = active.generate(text, iterationCount, seed)
                val image = generated?.generatedImage() ?: error("Silnik nie zwrócił obrazu.")
                val bitmap = BitmapExtractor.extract(image) ?: error("Nie można przekształcić wyniku na bitmapę.")
                runOnUiThread {
                    resultBitmap?.takeIf { !it.isRecycled }?.recycle()
                    resultBitmap = bitmap
                    preview.setImageBitmap(bitmap)
                    status.text = "Gotowe. Wygenerowano lokalnie (${bitmap.width} × ${bitmap.height}), seed: $seed."
                    generateButton.isEnabled = true
                    downloadButton.isEnabled = true
                    busy.set(false)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Błąd silnika AI: ${e.message ?: e.javaClass.simpleName}"
                    generateButton.isEnabled = true
                    downloadButton.isEnabled = true
                    busy.set(false)
                }
            }
        }.start()
    }

    private fun saveResult() {
        val bitmap = resultBitmap ?: return toast("Najpierw wygeneruj obraz.")
        try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "ALL_LOCAL_AI_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ALL Photo AI Studio")
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Nie można utworzyć pliku w Galerii.")
            contentResolver.openOutputStream(uri)?.use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) error("Nie udało się zapisać obrazu.")
            } ?: error("Nie można otworzyć pliku do zapisu.")
            toast("Zapisano wynik w Galerii.")
        } catch (e: Exception) { toast("Błąd zapisu: ${e.message}") }
    }

    override fun onDestroy() {
        try { generator?.close() } catch (_: Exception) {}
        generator = null
        preview.setImageDrawable(null)
        resultBitmap?.takeIf { !it.isRecycled }?.recycle()
        resultBitmap = null
        super.onDestroy()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
