package pl.allphotoaistudio

import android.app.Activity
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
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Offline chat powered by a public Apache-2.0 Qwen2.5 1.5B MediaPipe model.
 * The model is downloaded once; after that inference and chat history stay on-device.
 */
class LocalChatActivity : Activity() {
    private val modelUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
    private val modelFile by lazy { File(File(filesDir, "models"), "qwen2.5-1.5b-instruct-q8.task") }
    private val minimumModelBytes = 1_500_000_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val http = OkHttpClient.Builder()
        .connectTimeout(45, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .callTimeout(30, TimeUnit.MINUTES)
        .build()

    private var engine: LlmInference? = null
    private var loading = false
    private var generating = false
    private val history = mutableListOf<Pair<String, String>>()
    private lateinit var transcript: TextView
    private lateinit var transcriptScroll: ScrollView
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
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, 4, 0, 12)
        }, wrap())

        status = TextView(this).apply {
            setTextColor(Color.LTGRAY)
            text = "Darmowy model Qwen2.5 1.5B (około 1,6 GB). Pobierz go raz; później chatbot działa bez internetu."
        }
        root.addView(status, wrap())

        downloadButton = Button(this).apply {
            text = "Pobierz model Qwen AI (około 1,6 GB)"
            isAllCaps = false
            setOnClickListener { downloadModel() }
        }
        root.addView(downloadButton, wrap())

        transcript = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            text = "Po pobraniu modelu możesz rozmawiać offline. Chatbot odpowiada po polsku i pamięta ostatnie wiadomości w tej rozmowie."
            setPadding(8, 12, 8, 12)
        }
        transcriptScroll = ScrollView(this).apply { addView(transcript) }
        root.addView(transcriptScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        input = EditText(this).apply {
            hint = "Napisz wiadomość…"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            minLines = 1
            maxLines = 4
        }
        root.addView(input, wrap())

        sendButton = Button(this).apply {
            text = "Wyślij"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { sendMessage() }
        }
        root.addView(sendButton, wrap())

        val clear = Button(this).apply {
            text = "Wyczyść rozmowę"
            isAllCaps = false
            setOnClickListener {
                history.clear()
                transcript.text = "Historia rozmowy wyczyszczona. Model pozostaje w pamięci."
            }
        }
        root.addView(clear, wrap())
        setContentView(root)
        intent.getStringExtra("initial_prompt")?.takeIf { it.isNotBlank() }?.let {
            input.setText(it)
            status.text = "Polecenie ze Studio Tekstowego gotowe. Uruchom model i naciśnij Wyślij."
        }

        if (modelFile.isFile && modelFile.length() >= minimumModelBytes) {
            loadModel()
        } else {
            status.text = "Model nie jest jeszcze zainstalowany. Pobierz go przyciskiem powyżej (około 1,6 GB)."
        }
    }

    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun downloadModel() {
        if (loading || generating) return
        if (modelFile.isFile && modelFile.length() >= minimumModelBytes) return loadModel()

        val free = StatFs(filesDir.absolutePath).availableBytes
        val required = 2_500L * 1024L * 1024L
        if (free < required) {
            status.text = "Za mało wolnego miejsca. Potrzeba około 2,5 GB wolnego miejsca na pobranie i uruchomienie modelu."
            return
        }

        loading = true
        downloadButton.isEnabled = false
        status.text = "Pobieranie modelu Qwen2.5… można wznowić po przerwaniu."
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val parent = modelFile.parentFile ?: error("Brak katalogu na model")
                    if (!parent.exists() && !parent.mkdirs()) error("Nie można utworzyć katalogu modelu")
                    val part = File(parent, modelFile.name + ".part")
                    val existing = if (part.isFile) part.length() else 0L
                    val request = Request.Builder().url(modelUrl).apply {
                        if (existing > 0L) header("Range", "bytes=$existing-")
                    }.build()

                    http.newCall(request).execute().use { response ->
                        val append = response.code == 206
                        if (!response.isSuccessful) error("Serwer modelu zwrócił HTTP ${response.code}")
                        if (existing > 0L && response.code == 200) part.delete()
                        val offset = if (append) existing else 0L
                        val body = response.body ?: error("Serwer nie zwrócił pliku modelu")
                        val total = body.contentLength().let { if (it > 0L) it + offset else -1L }
                        var lastPercent = -1
                        body.byteStream().use { source ->
                            FileOutputStream(part, append).buffered().use { target ->
                                val buffer = ByteArray(128 * 1024)
                                var downloaded = offset
                                while (true) {
                                    ensureActive()
                                    val count = source.read(buffer)
                                    if (count < 0) break
                                    target.write(buffer, 0, count)
                                    downloaded += count
                                    if (total > 0L) {
                                        val percent = (downloaded * 100L / total).toInt().coerceIn(0, 100)
                                        if (percent != lastPercent) {
                                            lastPercent = percent
                                            withContext(Dispatchers.Main) {
                                                status.text = "Pobieranie modelu Qwen2.5: $percent%"
                                            }
                                        }
                                    } else if (downloaded / (32L * 1024L * 1024L) != (downloaded - count) / (32L * 1024L * 1024L)) {
                                        withContext(Dispatchers.Main) {
                                            status.text = "Pobrano ${downloaded / (1024L * 1024L)} MB modelu…"
                                        }
                                    }
                                }
                                target.flush()
                            }
                        }
                    }

                    if (!part.isFile || part.length() < minimumModelBytes) {
                        error("Pobrany model jest niekompletny. Zachowałem pobraną część — spróbuj ponownie.")
                    }
                    if (modelFile.exists()) modelFile.delete()
                    if (!part.renameTo(modelFile)) {
                        part.copyTo(modelFile, overwrite = true)
                        part.delete()
                    }
                }
                status.text = "Model pobrany. Uruchamiam lokalny silnik AI…"
                loading = false
                loadModel()
            } catch (e: CancellationException) {
                status.text = "Pobieranie przerwane. Możesz wznowić je przyciskiem."
                downloadButton.isEnabled = true
            } catch (e: Exception) {
                status.text = "Błąd pobierania: ${e.message ?: "nieznany błąd"}. Jeśli plik częściowy pozostał, następna próba wznowi pobieranie."
                downloadButton.isEnabled = true
            } finally {
                if (downloadButton.isEnabled || engine != null) loading = false
            }
        }
    }

    private fun loadModel() {
        if (loading || engine != null) return
        if (!modelFile.isFile || modelFile.length() < minimumModelBytes) {
            status.text = "Brak kompletnego modelu. Pobierz go ponownie."
            downloadButton.isEnabled = true
            return
        }
        loading = true
        downloadButton.isEnabled = false
        status.text = "Wczytywanie Qwen2.5 do pamięci telefonu…"
        scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val options = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(modelFile.absolutePath)
                        .setMaxTokens(512)
                        .build()
                    LlmInference.createFromOptions(this@LocalChatActivity, options)
                }
                engine?.close()
                engine = loaded
                downloadButton.text = "Model gotowy ✓"
                downloadButton.isEnabled = false
                sendButton.isEnabled = true
                status.text = "Gotowe — lokalny chatbot działa offline. Wiadomości nie są wysyłane do internetu."
                appendTranscript("\n\n[Chatbot AI jest gotowy. Napisz wiadomość.]")
            } catch (e: Exception) {
                status.text = "Nie udało się uruchomić modelu: ${e.message ?: "błąd silnika"}. Sprawdź wolną pamięć telefonu."
                downloadButton.text = "Spróbuj ponownie uruchomić model"
                downloadButton.isEnabled = true
            } finally {
                loading = false
            }
        }
    }

    private fun buildPrompt(question: String): String {
        val prompt = StringBuilder()
        prompt.append("<|im_start|>system\n")
        prompt.append("Jesteś pomocnym, rzeczowym asystentem. Odpowiadaj po polsku, chyba że użytkownik poprosi o inny język. Jeśli czegoś nie wiesz, powiedz to wprost.\n")
        prompt.append("<|im_end|>\n")
        history.takeLast(4).forEach { (user, assistant) ->
            prompt.append("<|im_start|>user\n").append(user).append("<|im_end|>\n")
            prompt.append("<|im_start|>assistant\n").append(assistant).append("<|im_end|>\n")
        }
        prompt.append("<|im_start|>user\n").append(question).append("<|im_end|>\n")
        prompt.append("<|im_start|>assistant\n")
        return prompt.toString()
    }

    private fun sendMessage() {
        val question = input.text.toString().trim()
        if (question.isEmpty() || generating) return
        val active = engine
        if (active == null) {
            status.text = "Najpierw pobierz i uruchom model."
            return
        }

        input.setText("")
        appendTranscript("\n\nTy: $question\n\nAI: ")
        sendButton.isEnabled = false
        generating = true
        status.text = "Lokalny model przygotowuje odpowiedź…"
        scope.launch {
            try {
                val prompt = buildPrompt(question)
                val answer = withContext(Dispatchers.Default) { active.generateResponse(prompt).trim() }
                if (answer.isBlank()) error("Model zwrócił pustą odpowiedź")
                history.add(question to answer)
                while (history.size > 4) history.removeAt(0)
                appendTranscript(answer)
                status.text = "Odpowiedź wygenerowana lokalnie — offline."
            } catch (e: Exception) {
                appendTranscript("\n[Błąd generowania: ${e.message ?: "spróbuj ponownie"}]")
                status.text = "Generowanie nie powiodło się. Model pozostaje załadowany."
            } finally {
                generating = false
                sendButton.isEnabled = engine != null
            }
        }
    }

    private fun appendTranscript(text: String) {
        transcript.append(text)
        transcriptScroll.post { transcriptScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    override fun onDestroy() {
        scope.cancel()
        engine?.close()
        engine = null
        super.onDestroy()
    }
}
