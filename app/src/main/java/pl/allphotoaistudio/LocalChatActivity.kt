package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.os.StatFs
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Fully on-device chat. The model is downloaded once and then runs without a network connection.
 * No per-message billing, account, API key, or app-imposed message quota.
 */
class LocalChatActivity : Activity() {
    private val modelUrl = "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/Gemma3-1B-IT_multi-prefill-seq_q4_ekv2048.task"
    private val modelFile by lazy { File(File(filesDir, "models"), "gemma3-1b-it-q4.task") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
    private var engine: LlmInference? = null
    private lateinit var transcript: TextView
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var downloadButton: Button
    private lateinit var sendButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 18)
            setBackgroundColor(Color.rgb(16, 20, 29))
        }
        root.addView(TextView(this).apply {
            text = "LOKALNY CHATBOT AI"
            textSize = 23f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); setPadding(0, 4, 0, 12)
        }, wrap())
        status = TextView(this).apply {
            setTextColor(Color.LTGRAY)
            text = "Model Gemma 3 1B działa na telefonie. Pobierz go raz (około 555 MB)."
        }
        root.addView(status, wrap())
        downloadButton = Button(this).apply {
            text = "Pobierz darmowy model AI (ok. 555 MB)"
            isAllCaps = false
            setOnClickListener { downloadModel() }
        }
        root.addView(downloadButton, wrap())
        transcript = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 15f
            text = "Po pobraniu modelu możesz rozmawiać bez internetu."
            setPadding(8, 12, 8, 12)
        }
        val scroll = ScrollView(this).apply { addView(transcript) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        input = EditText(this).apply {
            hint = "Napisz wiadomość…"
            setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
        }
        root.addView(input, wrap())
        sendButton = Button(this).apply {
            text = "Wyślij"; isAllCaps = false
            setOnClickListener { sendMessage() }
        }
        root.addView(sendButton, wrap())
        val clear = Button(this).apply {
            text = "Wyczyść rozmowę"; isAllCaps = false
            setOnClickListener { transcript.text = "Rozmowa wyczyszczona. Model pozostaje w pamięci." }
        }
        root.addView(clear, wrap())
        setContentView(root)
        if (modelFile.isFile && modelFile.length() > 100_000_000L) loadModel()
    }

    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun downloadModel() {
        if (modelFile.exists() && modelFile.length() > 100_000_000L) return loadModel()
        val free = StatFs(filesDir.absolutePath).availableBytes
        if (free < 900L * 1024L * 1024L) {
            status.text = "Za mało wolnego miejsca. Zwolnij co najmniej 1 GB i spróbuj ponownie."
            return
        }
        downloadButton.isEnabled = false
        status.text = "Pobieranie modelu… nie zamykaj aplikacji."
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    modelFile.parentFile?.mkdirs()
                    val part = File(modelFile.parentFile, modelFile.name + ".part")
                    if (part.exists()) part.delete()
                    val request = Request.Builder().url(modelUrl).build()
                    http.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) error("Błąd pobierania: HTTP ${response.code}")
                        val body = response.body ?: error("Brak danych modelu")
                        val total = body.contentLength()
                        body.byteStream().use { input ->
                            part.outputStream().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                var done = 0L
                                while (true) {
                                    ensureActive()
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    output.write(buffer, 0, n)
                                    done += n
                                    if (total > 0) {
                                        val percent = (done * 100 / total).toInt()
                                        withContext(Dispatchers.Main) { status.text = "Pobieranie modelu: $percent%" }
                                    }
                                }
                            }
                        }
                    }
                    if (part.length() < 100_000_000L) error("Pobrany plik jest niekompletny.")
                    if (!part.renameTo(modelFile)) {
                        part.copyTo(modelFile, overwrite = true)
                        part.delete()
                    }
                }
                status.text = "Model pobrany. Uruchamiam lokalną AI…"
                loadModel()
            } catch (e: Exception) {
                status.text = "Nie udało się pobrać modelu: ${e.message}"
                downloadButton.isEnabled = true
            }
        }
    }

    private fun loadModel() {
        status.text = "Wczytywanie modelu AI do pamięci…"
        downloadButton.isEnabled = false
        scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val options = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(modelFile.absolutePath)
                        .setMaxTokens(1024)
                        .build()
                    LlmInference.createFromOptions(this@LocalChatActivity, options)
                }
                engine?.close()
                engine = loaded
                status.text = "Gotowe — czat działa lokalnie i offline. Brak limitu wiadomości w aplikacji."
                downloadButton.text = "Model gotowy ✓"
            } catch (e: Exception) {
                status.text = "Błąd uruchomienia modelu: ${e.message}"
                downloadButton.isEnabled = true
            }
        }
    }

    private fun sendMessage() {
        val question = input.text.toString().trim()
        if (question.isEmpty()) return
        val active = engine
        if (active == null) {
            status.text = "Najpierw pobierz i uruchom model."
            return
        }
        input.setText("")
        transcript.append("\n\nTy: $question\nAI: ")
        sendButton.isEnabled = false
        status.text = "AI przygotowuje odpowiedź…"
        scope.launch {
            try {
                val prompt = "<start_of_turn>user\n$question<end_of_turn>\n<start_of_turn>model\n"
                val answer = withContext(Dispatchers.IO) { active.generateResponse(prompt) }
                transcript.append(answer.orEmpty().trim())
                status.text = "Odpowiedź wygenerowana na telefonie."
            } catch (e: Exception) {
                transcript.append("\n[Błąd: ${e.message}]")
                status.text = "Generowanie nie powiodło się."
            } finally {
                sendButton.isEnabled = true
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        engine?.close()
        engine = null
        super.onDestroy()
    }
}
