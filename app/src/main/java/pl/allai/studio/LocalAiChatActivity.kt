package pl.allai.studio

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class LocalAiChatActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var input: EditText
    private lateinit var startButton: Button
    private lateinit var sendButton: Button
    private val worker = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 18)
            setBackgroundColor(Color.rgb(15, 19, 28))
        }
        root.addView(TextView(this).apply {
            text = "LOKALNY ASYSTENT AI"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, 8, 0, 14)
        }, match())
        status = TextView(this).apply {
            text = "Model Qwen3 1.7B • działa lokalnie na telefonie"
            textSize = 13f
            setTextColor(Color.LTGRAY)
        }
        root.addView(status, match())
        startButton = Button(this).apply {
            text = if (LocalAiRuntime.isReady(this@LocalAiChatActivity)) "Uruchom lokalny serwer AI" else "Pobierz model i uruchom AI (ok. 1 GB)"
            isAllCaps = false
            setOnClickListener { startLocalAi() }
        }
        root.addView(startButton, match())
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(25, 31, 43))
            transcript = TextView(this@LocalAiChatActivity).apply {
                text = "Czat będzie gotowy po uruchomieniu modelu. Pierwsze pobranie wymaga internetu; później rozmowa działa offline."
                textSize = 15f
                setTextColor(Color.WHITE)
                setPadding(12, 12, 12, 12)
                setTextIsSelectable(true)
            }
            addView(transcript)
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        input = EditText(this).apply {
            hint = "Napisz wiadomość…"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            minLines = 2
            maxLines = 5
        }
        root.addView(input, match())
        sendButton = Button(this).apply {
            text = "Wyślij"
            isAllCaps = false
            isEnabled = LocalAiRuntime.isRunning()
            setOnClickListener { sendMessage() }
        }
        root.addView(sendButton, match())
        setContentView(root)
        if (LocalAiRuntime.isRunning()) {
            status.text = "Serwer działa: http://127.0.0.1:8765"
            sendButton.isEnabled = true
        }
    }

    private fun startLocalAi() {
        startButton.isEnabled = false
        status.text = "Przygotowywanie lokalnego modelu…"
        LocalAiRuntime.start(this, { message ->
            runOnUiThread { status.text = message }
        }, { ok, message ->
            runOnUiThread {
                status.text = message
                startButton.isEnabled = true
                sendButton.isEnabled = ok
                if (ok) startButton.text = "Serwer AI uruchomiony"
            }
        })
    }

    private fun sendMessage() {
        val prompt = input.text.toString().trim()
        if (prompt.isBlank()) return
        if (!LocalAiRuntime.isRunning()) {
            status.text = "Najpierw uruchom lokalny model."
            return
        }
        input.text.clear()
        sendButton.isEnabled = false
        transcript.append("\n\nTy: $prompt\nAI: ")
        status.text = "Model generuje odpowiedź…"
        worker.execute {
            try {
                val payload = JSONObject()
                    .put("model", "Qwen3-1.7B-local")
                    .put("messages", org.json.JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                    .put("stream", false)
                val connection = (URL("http://127.0.0.1:8765/v1/chat/completions").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 180000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val raw = stream.bufferedReader().use { it.readText() }
                connection.disconnect()
                if (code !in 200..299) throw IllegalStateException(raw)
                val content = JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
                runOnUiThread {
                    transcript.append(content)
                    status.text = "Odpowiedź wygenerowana lokalnie."
                    sendButton.isEnabled = true
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    transcript.append("Błąd: ${t.message ?: "nieznany błąd"}")
                    status.text = "Nie udało się uzyskać odpowiedzi."
                    sendButton.isEnabled = true
                }
            }
        }
    }

    private fun match() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
