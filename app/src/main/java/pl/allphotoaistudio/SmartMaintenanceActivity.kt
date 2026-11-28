package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.StatFs
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Safe maintenance center: checks official GitHub Releases, reports local health,
 * and offers reversible cache cleanup. Android still owns APK installation approval.
 */
class SmartMaintenanceActivity : Activity() {
    private val repo = "sasuke9690-spec/all-photo-ai-studio"
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS).build()
    }
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
            setBackgroundColor(0xFF10141D.toInt())
        }
        root.addView(TextView(this).apply {
            text = "INTELIGENTNE AKTUALIZACJE I DIAGNOSTYKA"
            textSize = 20f
            setTextColor(-1)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Centrum sprawdza oficjalne wydania, stan pamięci i lokalne dane. Nie instaluje po cichu obcego kodu i nie modyfikuje plików aplikacji bez zgody."
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 12, 0, 12)
        }, wrap())
        addButton(root, "Sprawdź aktualizacje online") { checkUpdates() }
        addButton(root, "Pełna diagnostyka aplikacji") { showDiagnostics() }
        addButton(root, "Bezpiecznie wyczyść pamięć podręczną") { confirmCacheCleanup() }
        addButton(root, "Otwórz kopie APK i wydania") {
            open("https://github.com/$repo/releases")
        }
        status = TextView(this).apply {
            text = "Gotowe. Zalecane: sprawdź aktualizacje, a przed instalacją wykonaj kopię ZIP danych."
            setTextColor(0xFFB7C4D8.toInt())
            setPadding(0, 16, 0, 0)
        }
        root.addView(status, wrap())
        setContentView(android.widget.ScrollView(this).apply { addView(root) })
    }

    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun addButton(root: LinearLayout, label: String, action: () -> Unit) {
        root.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }, wrap())
    }

    private fun checkUpdates() {
        status.text = "Łączenie z GitHub Releases…"
        Thread {
            try {
                val request = Request.Builder()
                    .url("https://api.github.com/repos/$repo/releases/latest")
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .build()
                val release = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("GitHub HTTP ${response.code}")
                    JSONObject(response.body?.string() ?: error("Pusta odpowiedź"))
                }
                val tag = release.optString("tag_name", "brak tagu")
                val page = release.optString("html_url", "https://github.com/$repo/releases")
                val notes = release.optString("body", "").take(700)
                runOnUiThread {
                    status.text = "Najnowsze wydanie: $tag\n\n${notes.ifBlank { "Brak opisu wydania." }}"
                    AlertDialog.Builder(this)
                        .setTitle("Sprawdzenie aktualizacji")
                        .setMessage("Najnowszy tag: $tag\n\nOtworzyć oficjalne wydanie, aby pobrać APK i sprawdzić jego sumę SHA-256?")
                        .setPositiveButton("Otwórz wydanie") { _, _ -> open(page) }
                        .setNegativeButton("Zamknij", null).show()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Nie udało się sprawdzić aktualizacji: ${e.message}\nSprawdź internet i spróbuj ponownie." }
            }
        }.start()
    }

    private fun showDiagnostics() {
        val stat = StatFs(filesDir.absolutePath)
        val free = stat.availableBytes / (1024L * 1024L)
        val total = stat.totalBytes / (1024L * 1024L)
        val modelDir = File(filesDir, "models")
        val modelCount = modelDir.walkTopDown().count { it.isFile }
        val modelBytes = modelDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val cacheBytes = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "nieznana"
        val report = """
            Wersja aplikacji: $version
            Android: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})
            Wolne miejsce w sandboxie: $free MB
            Rozmiar sandboxu: $total MB
            Pliki modeli: $modelCount
            Modele: ${modelBytes / (1024L * 1024L)} MB
            Cache: ${cacheBytes / (1024L * 1024L)} MB

            Diagnostyka nie zastępuje testów renderowania, kodeków ani modeli AI na urządzeniu.
        """.trimIndent()
        status.text = "Diagnostyka wykonana. Wolne miejsce: $free MB; pliki modeli: $modelCount."
        AlertDialog.Builder(this).setTitle("Raport diagnostyczny").setMessage(report)
            .setPositiveButton("OK", null).show()
    }

    private fun confirmCacheCleanup() {
        AlertDialog.Builder(this).setTitle("Wyczyścić cache?")
            .setMessage("Usunięte zostaną wyłącznie pliki tymczasowe z cacheDir. Zdjęcia, projekty, modele i kopie zapasowe nie będą ruszane.")
            .setPositiveButton("Wyczyść") { _, _ ->
                val ok = cacheDir.deleteRecursively() && cacheDir.mkdirs()
                status.text = if (ok) "Pamięć podręczna została wyczyszczona. Dane użytkownika zachowano."
                    else "Nie udało się w pełni wyczyścić cache."
            }
            .setNegativeButton("Anuluj", null).show()
    }

    private fun open(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) { status.text = "Nie można otworzyć adresu." }
    }
}
