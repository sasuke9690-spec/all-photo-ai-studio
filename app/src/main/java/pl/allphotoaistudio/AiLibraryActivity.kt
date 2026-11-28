package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * User-managed directory for open models, chatbots, image generators and other AI tools.
 * Imported files are stored privately in the app. Importing a model does not imply that
 * its architecture/runtime is supported; only compatible model formats can be executed.
 */
class AiLibraryActivity : Activity() {
    private data class Entry(
        val id: String,
        val name: String,
        val category: String,
        val url: String = "",
        val localPath: String = "",
        val format: String = ""
    )

    private val prefs by lazy { getSharedPreferences("ai_library", MODE_PRIVATE) }
    private val entries = mutableListOf<Entry>()
    private lateinit var list: LinearLayout
    private val importCode = 7112

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadEntries()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
            setBackgroundColor(0xFF10141D.toInt())
        }
        root.addView(TextView(this).apply {
            text = "BIBLIOTEKA AI — TWOJE MODELE I PROGRAMY"
            textSize = 20f
            setTextColor(-1)
            setPadding(0, 0, 0, 10)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Dodawaj modele open source, chatboty, generatory i narzędzia AI. Import nie oznacza automatycznie możliwości uruchomienia. ONNX/TFLite wymagają zgodnego pojedynczego wejścia i wyjścia FLOAT32; GGUF, .task i checkpointy mogą wymagać osobnego silnika lub konwersji. W tej wersji nie ma jeszcze lokalnego silnika Stable Diffusion/Flux — generatywny retusz działa przez skonfigurowane API."
            textSize = 13f
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 0, 0, 12)
        }, wrap())
        addButton(root, "＋ Dodaj model AI z adresu URL") { addEntry("Model lokalny") }
        addButton(root, "＋ Dodaj chatbota / generator / program") { addEntry("Usługa online") }
        addButton(root, "＋ Importuj plik modelu z telefonu") { importModel() }
        addButton(root, "Otwórz katalog modeli Hugging Face") { open("https://huggingface.co/models") }
        addButton(root, "Otwórz katalog aplikacji i modeli AI") { open("https://github.com/topics/llm-android") }
        root.addView(TextView(this).apply {
            text = "MOJE DODANE POZYCJE"
            setTextColor(-1); textSize = 16f; setPadding(0, 16, 0, 8)
        }, wrap())
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list, wrap())
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
        renderEntries()
    }

    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun addButton(root: LinearLayout, label: String, action: () -> Unit) {
        root.addView(Button(this).apply {
            text = label; isAllCaps = false; setOnClickListener { action() }
        }, wrap())
    }

    private fun addEntry(defaultCategory: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(18, 8, 18, 0)
        }
        val name = EditText(this).apply { hint = "Nazwa, np. Llama / mój chatbot" }
        val url = EditText(this).apply {
            hint = "Adres https://… (opcjonalny dla pliku)"
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        val category = Spinner(this).apply {
            adapter = ArrayAdapter(this@AiLibraryActivity, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("Model open source", "Chatbot", "Generator zdjęć", "Edytor / narzędzie AI", "Inny program"))
        }
        box.addView(name, wrap()); box.addView(url, wrap()); box.addView(category, wrap())
        AlertDialog.Builder(this).setTitle("Dodaj do biblioteki").setView(box)
            .setPositiveButton("Zapisz") { _, _ ->
                val n = name.text.toString().trim()
                val u = url.text.toString().trim()
                if (n.isBlank()) { toast("Wpisz nazwę"); return@setPositiveButton }
                if (u.isNotBlank() && !u.startsWith("https://")) { toast("Dla bezpieczeństwa użyj adresu HTTPS"); return@setPositiveButton }
                val cat = category.selectedItem.toString()
                entries.add(Entry(UUID.randomUUID().toString(), n, cat, url = u))
                saveEntries(); renderEntries()
            }.setNegativeButton("Anuluj", null).show()
    }

    private fun importModel() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                "application/octet-stream", "application/onnx",
                "application/x-tflite", "application/zip"
            ))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, importCode)
    }

    @Deprecated("Kept for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != importCode || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val name = queryDisplayName(uri) ?: "model_${System.currentTimeMillis()}"
            val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val dir = File(filesDir, "models/imported").apply { mkdirs() }
            val destination = File(dir, "${UUID.randomUUID()}_$safeName")
            val available = android.os.StatFs(filesDir.absolutePath).availableBytes
            val reportedSize = contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            val reserve = 256L * 1024L * 1024L
            val maximum = minOf(4L * 1024L * 1024L * 1024L, (available - reserve).coerceAtLeast(0L))
            if (reportedSize > maximum) error("Plik jest za duży lub brakuje miejsca. Wolne miejsce: ${available / (1024L * 1024L)} MB.")
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    destination.outputStream().buffered().use { output ->
                        val buffer = ByteArray(128 * 1024)
                        var copied = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            copied += count
                            if (copied > maximum) error("Import przerwany: przekroczono bezpieczny limit dostępnego miejsca.")
                            output.write(buffer, 0, count)
                        }
                    }
                } ?: error("Nie można odczytać pliku")
                if (destination.length() == 0L) error("Wybrany plik jest pusty.")
            } catch (e: Exception) {
                destination.delete()
                throw e
            }
            val assessment = ModelRuntimeRegistry.inspect(destination)
            val runtime = "${assessment.state} • ${assessment.runtime}: ${assessment.detail}"
            entries.add(Entry(UUID.randomUUID().toString(), name, "Zaimportowany model", localPath = destination.absolutePath, format = runtime))
            saveEntries(); renderEntries()
            toast("Model zapisany. $runtime")
        } catch (e: Exception) { toast("Błąd importu: ${e.message}") }
    }

    private fun queryDisplayName(uri: Uri): String? {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) return cursor.getString(index)
                }
            }
        return null
    }

    private fun renderEntries() {
        list.removeAllViews()
        if (entries.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "Brak własnych pozycji. Użyj przycisków powyżej, aby dodać modele i programy."
                setTextColor(0xFFCDD4E0.toInt())
            }, wrap())
            return
        }
        entries.forEach { entry ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(12, 10, 12, 10)
                setBackgroundColor(0xFF222936.toInt())
            }
            card.addView(TextView(this).apply {
                text = entry.name; textSize = 16f; setTextColor(-1)
            }, wrap())
            card.addView(TextView(this).apply {
                text = entry.category + if (entry.format.isNotBlank()) "\n" + entry.format else ""
                textSize = 12f; setTextColor(0xFFCDD4E0.toInt())
            }, wrap())
            if (entry.url.isNotBlank()) addButton(card, "Otwórz") { open(entry.url) }
            if (entry.localPath.isNotBlank()) addButton(card, "Informacje o pliku") {
                AlertDialog.Builder(this).setTitle(entry.name)
                    .setMessage("Plik zapisany w prywatnym katalogu aplikacji.\n\n${entry.format}\n\nNie każdy format jest jeszcze wykonywalny w tej wersji.")
                    .setPositiveButton("OK", null).show()
            }
            addButton(card, "Usuń z biblioteki") {
                AlertDialog.Builder(this).setMessage("Usunąć tę pozycję?")
                    .setPositiveButton("Usuń") { _, _ ->
                        if (entry.localPath.isNotBlank()) File(entry.localPath).delete()
                        entries.removeAll { it.id == entry.id }; saveEntries(); renderEntries()
                    }.setNegativeButton("Anuluj", null).show()
            }
            list.addView(card, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 })
        }
    }

    private fun open(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) { toast("Nie można otworzyć tego adresu") }
    }

    private fun loadEntries() {
        val array = try { JSONArray(prefs.getString("entries", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            entries.add(Entry(
                o.optString("id"), o.optString("name"), o.optString("category"),
                o.optString("url"), o.optString("localPath"), o.optString("format")
            ))
        }
    }

    private fun saveEntries() {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(JSONObject().put("id", e.id).put("name", e.name).put("category", e.category)
                .put("url", e.url).put("localPath", e.localPath).put("format", e.format))
        }
        prefs.edit().putString("entries", array.toString()).apply()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
