package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

/** Generative image editing through a user-configured OpenAI-compatible image-edit endpoint. */
class AiRetouchActivity : Activity() {
    private val pickCode = 9301
    private var sourceUri: Uri? = null
    private lateinit var endpointField: EditText
    private lateinit var modelField: EditText
    private lateinit var keyField: EditText
    private lateinit var promptField: EditText
    private lateinit var status: TextView
    private val prefs by lazy { getSharedPreferences("secure_ai_settings", MODE_PRIVATE) }
    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(180, TimeUnit.SECONDS)
            .callTimeout(240, TimeUnit.SECONDS)
            .build()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
            setBackgroundColor(0xFF10141D.toInt())
        }
        root.addView(TextView(this).apply {
            text = "GENERATYWNY RETUSZ AI"
            textSize = 22f
            setTextColor(-1)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Generatywna edycja istniejących zdjęć: realistyczna zmiana ubrań, subtelna korekta sylwetki, nowe tło, retusz i poprawa jakości. Presety pomagają zachować twarz, pozę i naturalne światło. Wymaga zgodnego endpointu API i klucza."
            textSize = 13f
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 8, 0, 12)
        }, wrap())
        addButton(root, "Wybierz zdjęcie do edycji") { chooseImage() }
        endpointField = field("Adres HTTPS endpointu", prefs.getString("endpoint", "https://api.openai.com/v1/images/edits")!!)
        modelField = field("Model obrazowy", prefs.getString("model", "gpt-image-1")!!)
        keyField = field("Klucz API (zapisany szyfrowany)", "")
        keyField.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        promptField = field("Co zmienić na zdjęciu?", "Usuń wskazany obiekt i naturalnie odtwórz tło. Zachowaj pozostałe elementy bez zmian.")
        promptField.minLines = 3
        root.addView(endpointField, wrap())
        root.addView(modelField, wrap())
        root.addView(keyField, wrap())
        root.addView(promptField, wrap())
        root.addView(TextView(this).apply {
            text = "SZYBKIE PRESETY REALISTYCZNEJ EDYCJI"
            textSize = 14f
            setTextColor(0xFF80CBC4.toInt())
            setPadding(0, 12, 0, 4)
        }, wrap())
        addButton(root, "Zmień ubranie — realistycznie") { applyPreset("clothes") }
        addButton(root, "Popraw sylwetkę — naturalnie") { applyPreset("body") }
        addButton(root, "Zmień tło — realistyczna fotografia") { applyPreset("background") }
        addButton(root, "Zmień ubranie, sylwetkę i tło") { applyPreset("all") }
        addButton(root, "Zachowaj osobę, popraw jakość zdjęcia") { applyPreset("restore") }
        addButton(root, "Zapisz ustawienia usługi") { saveSettings() }
        addButton(root, "Wykonaj generatywny retusz") { runEdit() }
        status = TextView(this).apply {
            text = if (SecureTextStore.read(this@AiRetouchActivity, prefs.getString("key", null)) != null)
                "Klucz API jest zapisany na tym urządzeniu." else "Wymagany jest klucz API dostawcy."
            setTextColor(0xFFB7C4D8.toInt())
            setPadding(0, 12, 0, 0)
        }
        root.addView(status, wrap())
        root.addView(TextView(this).apply {
            text = "Uwaga: aplikacja nie zapewnia darmowego ani nieograniczonego API. Dostawca może naliczać opłaty i stosować limity. Używaj wyłącznie endpointu, do którego masz uprawnienia. Zdjęcie jest wysyłane do wybranego dostawcy."
            textSize = 11f
            setTextColor(0xFFFFCC80.toInt())
            setPadding(0, 12, 0, 0)
        }, wrap())
        setContentView(android.widget.ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun field(hintText: String, value: String): EditText =
        EditText(this).apply {
            hint = hintText
            setText(value)
            setSingleLine(false)
            textSize = 14f
        }

    private fun addButton(root: LinearLayout, label: String, action: () -> Unit) {
        root.addView(Button(this).apply {
            text = label; isAllCaps = false; setOnClickListener { action() }
        }, wrap())
    }

    private fun chooseImage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, pickCode)
    }

    @Deprecated("Kept for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != pickCode || resultCode != RESULT_OK) return
        sourceUri = data?.data ?: return
        try { contentResolver.takePersistableUriPermission(sourceUri!!, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
        status.text = "Zdjęcie wybrane. Wpisz polecenie retuszu."
    }

    private fun applyPreset(kind: String) {
        val identity = "Zachowaj tę samą osobę, rozpoznawalną twarz, fryzurę, odcień skóry, pozę, anatomię, proporcje i kadr. Nie zmieniaj tożsamości ani liczby osób. Wynik ma wyglądać jak prawdziwe zdjęcie wykonane aparatem, bez efektu ilustracji, plastiku, CGI ani filtrów beauty. Zachowaj naturalną teksturę skóry, realistyczne dłonie, palce, fałdy materiału, cienie, odbicia i kierunek światła. "
        val task = when (kind) {
            "clothes" -> "Zmień wyłącznie ubranie na: [WPISZ DOKŁADNIE JAKI STRÓJ]. Ubranie ma naturalnie układać się na ciele, mieć realistyczny krój, szwy, fakturę i fałdy. Strój ma w pełni zakrywać intymne części ciała. Nie zmieniaj sylwetki, twarzy, pozy ani tła."
            "body" -> "Wykonaj subtelną, wiarygodną korektę sylwetki: [OPISZ ZMIANĘ]. Zachowaj realistyczną anatomię i naturalne proporcje. Nie deformuj kończyn ani ubrania. Nie zmieniaj twarzy, pozy, stroju ani tła."
            "background" -> "Zmień wyłącznie tło na: [OPISZ MIEJSCE LUB SCENERIĘ]. Dopasuj perspektywę, głębię ostrości, temperaturę barwową, oświetlenie i cienie do fotografowanej osoby. Nie zmieniaj osoby, stroju ani pierwszego planu."
            "all" -> "Wprowadź następujące zmiany: strój [OPISZ], sylwetka [OPISZ], tło [OPISZ]. Każdą zmianę wykonaj spójnie z perspektywą i oświetleniem zdjęcia. Nie modyfikuj elementów, których nie wymieniono. Ubranie ma pozostać w pełni zakrywające."
            else -> "Popraw jakość fotografii: naturalny balans bieli, ekspozycję, szczegółowość i redukcję szumu. Nie zmieniaj wyglądu osoby, ubrań, sylwetki, pozy ani tła. Nie wygładzaj nadmiernie skóry i nie dodawaj nowych elementów."
        }
        promptField.setText(identity + task + " Jeśli nie da się wykonać zmiany bez naruszenia pozostałych elementów, zachowaj oryginał tych elementów.")
        status.text = "Wstawiono preset. Uzupełnij pola [W NAWIASACH] i uruchom retusz."
    }

    private fun saveSettings() {
        val endpoint = endpointField.text.toString().trim()
        val model = modelField.text.toString().trim()
        if (!endpoint.startsWith("https://")) return toast("Endpoint musi używać HTTPS")
        if (model.isBlank()) return toast("Wpisz nazwę modelu")
        try {
            prefs.edit().putString("endpoint", endpoint).putString("model", model).apply()
            val entered = keyField.text.toString().trim()
            if (entered.isNotBlank()) {
                SecureTextStore.write(this, entered, prefs)
                keyField.setText("")
            }
            status.text = "Ustawienia zapisane. Klucz jest przechowywany szyfrowany w Android Keystore."
            toast("Zapisano ustawienia")
        } catch (e: Exception) {
            status.text = "Nie udało się zabezpieczyć klucza: ${e.message}"
        }
    }

    private fun runEdit() {
        val uri = sourceUri ?: return toast("Najpierw wybierz zdjęcie")
        val prompt = promptField.text.toString().trim()
        if (prompt.isBlank()) return toast("Wpisz polecenie edycji")
        saveSettings()
        val key = try { SecureTextStore.read(this, prefs.getString("key", null)) } catch (_: Exception) { null }
            ?: return toast("Wpisz i zapisz klucz API")
        val endpoint = endpointField.text.toString().trim()
        val model = modelField.text.toString().trim()
        if (!endpoint.startsWith("https://")) return toast("Endpoint musi używać HTTPS")
        status.text = "Wysyłanie zdjęcia i generowanie…"
        setControlsEnabled(false)
        Thread {
            try {
                val input = File(cacheDir, "ai-input-${System.currentTimeMillis()}.img")
                contentResolver.openInputStream(uri)?.use { src -> input.outputStream().use { src.copyTo(it) } }
                    ?: error("Nie można odczytać zdjęcia")
                val mime = contentResolver.getType(uri) ?: "image/jpeg"
                val imageBody = input.asRequestBody(mime.toMediaTypeOrNull())
                val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("model", model)
                    .addFormDataPart("prompt", prompt)
                    .addFormDataPart("n", "1")
                    .addFormDataPart("size", "1024x1024")
                    .addFormDataPart("input_fidelity", "high")
                    .addFormDataPart("image", "source-image", imageBody)
                    .build()
                val request = Request.Builder().url(endpoint)
                    .header("Authorization", "Bearer $key")
                    .post(multipart).build()
                http.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) error("Usługa zwróciła HTTP ${response.code}: ${body.take(500)}")
                    val data = JSONObject(body).optJSONArray("data") ?: error("Odpowiedź nie zawiera tablicy data")
                    val item = data.optJSONObject(0) ?: error("Brak wyniku obrazu")
                    val imageBytes = item.optString("b64_json").takeIf { it.isNotBlank() }?.let {
                        Base64.decode(it, Base64.DEFAULT)
                    } ?: item.optString("url").takeIf { it.startsWith("https://") }?.let { downloadImage(it) }
                    ?: error("Usługa nie zwróciła b64_json ani bezpiecznego URL")
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, "ALL-PHOTO-AI-RETOUCH-${System.currentTimeMillis()}.png")
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ALL Photo AI Studio")
                    }
                    val outputUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Nie można utworzyć pliku w Galerii")
                    contentResolver.openOutputStream(outputUri)?.use { it.write(imageBytes) }
                        ?: error("Nie można zapisać obrazu wynikowego")
                }
                input.delete()
                runOnUiThread { status.text = "Gotowe. Wynik zapisano w Galerii."; setControlsEnabled(true); toast("Retusz AI zakończony") }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Błąd retuszu: ${e.message}"; setControlsEnabled(true); toast("Nie udało się wykonać retuszu") }
            }
        }.start()
    }

    private fun downloadImage(url: String): ByteArray {
        http.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
            if (!response.isSuccessful) error("Nie udało się pobrać wyniku: HTTP ${response.code}")
            return response.body?.bytes() ?: error("Pusta odpowiedź obrazu")
        }
    }

    private fun setControlsEnabled(enabled: Boolean) {
        endpointField.isEnabled = enabled
        modelField.isEnabled = enabled
        keyField.isEnabled = enabled
        promptField.isEnabled = enabled
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}

/** AES-GCM encryption backed by Android Keystore; only ciphertext and IV are persisted. */
private object SecureTextStore {
    private const val ALIAS = "all_photo_ai_api_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun write(activity: Activity, value: String, prefs: android.content.SharedPreferences) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val encoded = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        prefs.edit().putString("key", encoded).apply()
    }

    fun read(activity: Activity, stored: String?): String? {
        if (stored.isNullOrBlank()) return null
        val parts = stored.split(":", limit = 2)
        if (parts.size != 2) return null
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }
}
