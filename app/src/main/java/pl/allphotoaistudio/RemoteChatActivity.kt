package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.view.ViewGroup
import android.widget.*
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** OpenAI-compatible HTTPS chat with API keys encrypted by Android Keystore AES-GCM. */
class RemoteChatActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("remote_chat_secure", MODE_PRIVATE) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val http by lazy { OkHttpClient.Builder().connectTimeout(25, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).callTimeout(150, TimeUnit.SECONDS).build() }
    private val messages = JSONArray()
    private lateinit var transcript: TextView
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var sendButton: Button
    private var endpoint = "https://openrouter.ai/api/v1"
    private var model = "openrouter/free"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        endpoint = prefs.getString("endpoint", endpoint) ?: endpoint
        model = prefs.getString("model", model) ?: model
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16, 16, 16, 16); setBackgroundColor(0xFF10141D.toInt()) }
        root.addView(TextView(this).apply { text = "CHATBOTY ONLINE — WIELE MODELI"; textSize = 21f; setTextColor(-1) }, wrap())
        root.addView(TextView(this).apply { text = "Dowolny dostawca zgodny z API OpenAI przez HTTPS. Klucz API jest szyfrowany przez Android Keystore. Darmowe modele mogą mieć limity dostawcy."; setTextColor(0xFFCDD4E0.toInt()) }, wrap())
        root.addView(Button(this).apply { text = "Konfiguruj dostawcę / model / klucz API"; isAllCaps = false; setOnClickListener { configureProvider() } }, wrap())
        status = TextView(this).apply { setTextColor(0xFFB7C4D8.toInt()); text = "Dostawca: " + endpoint + "\nModel: " + model; setPadding(0, 8, 0, 8) }
        root.addView(status, wrap())
        transcript = TextView(this).apply { setTextColor(-1); textSize = 15f; setPadding(8, 10, 8, 10); text = "Skonfiguruj dostawcę i klucz API." }
        root.addView(ScrollView(this).apply { addView(transcript) }, LinearLayout.LayoutParams(-1, 0, 1f))
        input = EditText(this).apply { hint = "Napisz wiadomość…"; setTextColor(-1); setHintTextColor(0xFF9AA7BA.toInt()) }
        root.addView(input, wrap())
        sendButton = Button(this).apply { text = "Wyślij"; isAllCaps = false; setOnClickListener { sendMessage() } }
        root.addView(sendButton, wrap())
        root.addView(Button(this).apply { text = "Wyczyść rozmowę"; isAllCaps = false; setOnClickListener { while (messages.length() > 0) messages.remove(0); transcript.text = "Rozmowa wyczyszczona." } }, wrap())
        setContentView(root)
    }

    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun configureProvider() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 0) }
        val url = EditText(this).apply { setText(endpoint); hint = "https://openrouter.ai/api/v1"; setSingleLine() }
        val modelField = EditText(this).apply { setText(model); hint = "openrouter/free"; setSingleLine() }
        val key = EditText(this).apply { hint = if (hasKey()) "Klucz zapisany — wpisz nowy, aby zmienić" else "Wklej klucz API"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine() }
        fun field(label: String, edit: EditText) { box.addView(TextView(this).apply { text = label; setTextColor(0xFF202020.toInt()) }); box.addView(edit, wrap()) }
        field("Adres API HTTPS", url); field("Identyfikator modelu", modelField); field("Klucz API (puste = zachowaj zapisany)", key)
        AlertDialog.Builder(this).setTitle("Konfiguracja chatbota").setView(box)
            .setPositiveButton("Zapisz") { _, _ ->
                val u = url.text.toString().trim().trimEnd('/')
                val m = modelField.text.toString().trim()
                val k = key.text.toString().trim()
                if (!u.startsWith("https://") || m.isBlank()) { toast("Wymagany jest adres HTTPS i model."); return@setPositiveButton }
                try {
                    endpoint = u; model = m
                    prefs.edit().putString("endpoint", endpoint).putString("model", model).apply()
                    if (k.isNotEmpty()) saveKey(k)
                    status.text = "Dostawca: " + endpoint + "\nModel: " + model + "\nKlucz: " + if (hasKey()) "zapisany i zaszyfrowany" else "brak"
                    toast("Konfiguracja zapisana.")
                } catch (_: Exception) { toast("Nie udało się bezpiecznie zapisać klucza.") }
            }
            .setNeutralButton("OpenRouter — darmowe modele") { _, _ -> endpoint = "https://openrouter.ai/api/v1"; model = "openrouter/free"; url.setText(endpoint); modelField.setText(model) }
            .setNegativeButton("Anuluj", null).show()
    }

    private fun sendMessage() {
        val prompt = input.text.toString().trim()
        if (prompt.isEmpty()) return
        val apiKey = try { readKey() } catch (_: Exception) { null }
        if (apiKey.isNullOrBlank()) { toast("Najpierw skonfiguruj klucz API."); configureProvider(); return }
        input.setText(""); transcript.append("\n\nTy: " + prompt)
        messages.put(JSONObject().put("role", "user").put("content", prompt))
        sendButton.isEnabled = false; status.text = "Łączenie z modelem " + model + "…"
        scope.launch {
            try {
                val answer = withContext(Dispatchers.IO) { requestCompletion(apiKey) }
                messages.put(JSONObject().put("role", "assistant").put("content", answer))
                transcript.append("\n\nAI: " + answer); status.text = "Gotowe • " + model
            } catch (e: Exception) {
                if (messages.length() > 0) messages.remove(messages.length() - 1)
                transcript.append("\n\nBłąd: " + (e.message ?: "połączenie nieudane")); status.text = "Nie udało się uzyskać odpowiedzi."
            } finally { sendButton.isEnabled = true }
        }
    }

    private fun requestCompletion(apiKey: String): String {
        val chat = JSONArray().put(JSONObject().put("role", "system").put("content", "Odpowiadaj rzeczowo i w języku użytkownika."))
        for (i in 0 until messages.length()) chat.put(messages.getJSONObject(i))
        val payload = JSONObject().put("model", model).put("messages", chat).put("temperature", 0.7).put("max_tokens", 1200)
        val request = Request.Builder().url(endpoint + "/chat/completions").header("Authorization", "Bearer " + apiKey)
            .header("Content-Type", "application/json").post(payload.toString().toRequestBody("application/json".toMediaType())).build()
        return http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("HTTP " + response.code)
            val content = JSONObject(body).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.opt("content")
            when (content) {
                is String -> content
                is JSONArray -> (0 until content.length()).mapNotNull { i -> content.optJSONObject(i)?.optString("text")?.takeIf { it.isNotBlank() } }.joinToString("\n")
                else -> ""
            }.ifBlank { error("Dostawca nie zwrócił odpowiedzi tekstowej.") }
        }
    }

    private fun hasKey() = prefs.contains("api_key_enc")
    private fun keyStoreKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("all_photo_remote_chat_key", null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder("all_photo_remote_chat_key", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }
    private fun saveKey(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, keyStoreKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString("api_key_enc", Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)).apply()
    }
    private fun readKey(): String? {
        val encoded = prefs.getString("api_key_enc", null) ?: return null
        val bytes = Base64.decode(encoded, Base64.NO_WRAP); require(bytes.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keyStoreKey(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
