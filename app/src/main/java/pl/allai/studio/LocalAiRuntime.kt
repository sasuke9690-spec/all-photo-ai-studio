package pl.allai.studio

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object LocalAiRuntime {
    private const val MODEL_URL = "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/main/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm"
    private const val MODEL_NAME = "qwen3-1.7b-int4.litertlm"
    private const val PORT = 8765
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var engine: Engine? = null
    @Volatile private var conversation: Conversation? = null
    @Volatile private var server: LocalAiHttpServer? = null
    @Volatile private var starting = false

    fun modelFile(context: Context) = File(context.filesDir, MODEL_NAME)
    fun isReady(context: Context) = modelFile(context).let { it.exists() && it.length() > 500_000_000L }
    fun isRunning() = server?.isAlive == true

    fun start(context: Context, progress: (String) -> Unit, done: (Boolean, String) -> Unit) {
        synchronized(this) {
            if (isRunning()) { done(true, "Lokalny serwer AI działa na 127.0.0.1:$PORT"); return }
            if (starting) { done(false, "Uruchamianie już trwa."); return }
            starting = true
        }
        executor.execute {
            try {
                val model = modelFile(context)
                if (!isReady(context)) downloadModel(model, progress)
                progress("Ładowanie modelu na urządzeniu…")
                var loaded: Engine? = null
                try {
                    loaded = Engine(EngineConfig(modelPath = model.absolutePath, backend = Backend.GPU(), cacheDir = context.cacheDir.absolutePath))
                    loaded.initialize()
                } catch (_: Throwable) {
                    try { loaded?.close() } catch (_: Throwable) {}
                    progress("GPU niedostępne dla tego modelu. Próba uruchomienia na CPU…")
                    loaded = Engine(EngineConfig(modelPath = model.absolutePath, backend = Backend.CPU(), cacheDir = context.cacheDir.absolutePath))
                    loaded.initialize()
                }
                val chat = loaded.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of("Jesteś lokalnym asystentem AI. Odpowiadaj po polsku, konkretnie i rzetelnie. Jeśli czegoś nie wiesz, powiedz to wprost. Nie udawaj dostępu do internetu ani funkcji, których nie masz."),
                        thinkingConfig = ThinkingConfig(enableThinking = true, thinkingTokenBudget = 512),
                        maxOutputToken = 1024
                    )
                )
                val api = LocalAiHttpServer { prompt -> synchronized(this) { chat.sendMessage(prompt).text } }
                api.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                engine = loaded
                conversation = chat
                server = api
                progress("Gotowe. Lokalny model działa na tym telefonie.")
                done(true, "Serwer lokalny działa: http://127.0.0.1:$PORT")
            } catch (t: Throwable) {
                done(false, "Nie udało się uruchomić modelu: ${t.message ?: t.javaClass.simpleName}")
            } finally {
                synchronized(this) { starting = false }
            }
        }
    }

    fun stop() {
        try { server?.stop() } catch (_: Throwable) {}
        server = null
        try { conversation?.close() } catch (_: Throwable) {}
        conversation = null
        try { engine?.close() } catch (_: Throwable) {}
        engine = null
    }

    private fun downloadModel(destination: File, progress: (String) -> Unit) {
        val partial = File(destination.parentFile, destination.name + ".part")
        partial.delete()
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30000
            readTimeout = 120000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ALL-AI-Studio-Android")
        }
        try {
            connection.connect()
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("Pobieranie modelu: HTTP $code")
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                partial.outputStream().buffered().use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    var copied = 0L
                    var read: Int
                    var lastPercent = -1
                    while (input.read(buffer).also { read = it } >= 0) {
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        copied += read
                        if (total > 0) {
                            val percent = (copied * 100 / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                progress("Pobieranie modelu AI: $percent% (${copied / 1_048_576} MB)")
                            }
                        } else if (copied % (32L * 1024 * 1024) < buffer.size) {
                            progress("Pobrano ${copied / 1_048_576} MB modelu AI…")
                        }
                    }
                }
            }
            if (partial.length() < 500_000_000L) throw IllegalStateException("Pobrany plik modelu jest niekompletny.")
            if (destination.exists()) destination.delete()
            if (!partial.renameTo(destination)) throw IllegalStateException("Nie można zapisać pobranego modelu.")
        } catch (t: Throwable) {
            partial.delete()
            throw t
        } finally {
            connection.disconnect()
        }
    }
}

private class LocalAiHttpServer(private val answer: (String) -> String) : NanoHTTPD("127.0.0.1", 8765) {
    override fun serve(session: IHTTPSession): Response {
        if (session.uri == "/health" && session.method == Method.GET) {
            return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", JSONObject().put("status", "ok").put("model", "Qwen3-1.7B").toString())
        }
        if (session.uri != "/v1/chat/completions" || session.method != Method.POST) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, "application/json; charset=utf-8", JSONObject().put("error", "not_found").toString())
        }
        return try {
            val files = HashMap<String, String>()
            session.parseBody(files)
            val body = JSONObject(files["postData"] ?: "{}")
            val messages = body.optJSONArray("messages")
            var prompt = ""
            if (messages != null) {
                for (i in 0 until messages.length()) {
                    val item = messages.optJSONObject(i) ?: continue
                    if (item.optString("role") == "user") prompt = item.optString("content")
                }
            }
            if (prompt.isBlank()) throw IllegalArgumentException("Brak wiadomości użytkownika.")
            val response = answer(prompt)
            val result = JSONObject()
                .put("id", "all-ai-local")
                .put("object", "chat.completion")
                .put("model", "Qwen3-1.7B-local")
                .put("choices", org.json.JSONArray().put(JSONObject()
                    .put("index", 0)
                    .put("message", JSONObject().put("role", "assistant").put("content", response))
                    .put("finish_reason", "stop")))
            newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", result.toString())
        } catch (t: Throwable) {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "application/json; charset=utf-8", JSONObject().put("error", t.message ?: "Błąd lokalnego modelu").toString())
        }
    }
}
