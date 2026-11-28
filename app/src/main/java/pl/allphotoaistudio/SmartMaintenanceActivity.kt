package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.StatFs
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Maintenance center. Checks official releases, verifies APK SHA-256 before installation,
 * and performs only reversible/safe local repairs. Android always asks the user to approve
 * installation; this activity never silently replaces application code.
 */
class SmartMaintenanceActivity : Activity() {
    private val repo = "sasuke9690-spec/all-photo-ai-studio"
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS).callTimeout(3, TimeUnit.MINUTES).build()
    }
    private lateinit var status: TextView
    private var pendingApk: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
            setBackgroundColor(0xFF10141D.toInt())
        }
        root.addView(TextView(this).apply {
            text = "INTELIGENTNE AKTUALIZACJE I NAPRAWA"
            textSize = 20f
            setTextColor(-1)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Sprawdzanie oficjalnych wydań GitHub, weryfikacja SHA-256, instalacja za zgodą Androida, diagnostyka i bezpieczna naprawa plików tymczasowych."
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 12, 0, 12)
        }, wrap())
        addButton(root, "Sprawdź i pobierz aktualizację APK") { checkUpdates() }
        addButton(root, "Pełna diagnostyka aplikacji") { showDiagnostics() }
        addButton(root, "Automatyczna naprawa bezpiecznych błędów") { repairSafeIssues() }
        addButton(root, "Bezpiecznie wyczyść pamięć podręczną") { confirmCacheCleanup() }
        addButton(root, "Otwórz kopie APK i wydania") { open("https://github.com/$repo/releases") }
        status = TextView(this).apply {
            text = "Gotowe. Przed aktualizacją zalecana jest kopia ZIP danych i modeli."
            setTextColor(0xFFB7C4D8.toInt())
            setPadding(0, 16, 0, 0)
        }
        root.addView(status, wrap())
        setContentView(android.widget.ScrollView(this).apply { isFillViewport = true; addView(root) })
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
        status.text = "Sprawdzanie oficjalnego wydania…"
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
                val latestVersion = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)").find(tag)
                    ?: error("Najnowsze wydanie nie ma numeru wersji. Nie instaluję nieznanego ani starszego APK.")
                val currentVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "0.0.0"
                val currentParts = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)").find(currentVersion)
                    ?: error("Nie można odczytać bieżącej wersji aplikacji")
                val latestParts = (1..3).map { latestVersion.groupValues[it].toInt() }
                val installedParts = (1..3).map { currentParts.groupValues[it].toInt() }
                val newer = latestParts.zip(installedParts).firstOrNull { it.first != it.second }?.let { it.first > it.second } ?: false
                if (!newer) error("Aplikacja ma już wersję $currentVersion lub nowszą. Brak aktualizacji do zainstalowania.")
                val assets = release.optJSONArray("assets") ?: error("Wydanie nie zawiera plików")
                var apkUrl: String? = null
                var checksumUrl: String? = null
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    when (asset.optString("name")) {
                        "ALL-PHOTO-AI-STUDIO.apk" -> apkUrl = asset.optString("browser_download_url")
                        "ALL-PHOTO-AI-STUDIO-SHA256.txt" -> checksumUrl = asset.optString("browser_download_url")
                    }
                }
                val validApkUrl = apkUrl ?: error("W wydaniu nie ma instalatora APK")
                val validChecksumUrl = checksumUrl ?: error("W wydaniu nie ma pliku SHA-256")
                runOnUiThread {
                    AlertDialog.Builder(this)
                        .setTitle("Dostępna wersja: $tag")
                        .setMessage("Pobrać instalator z oficjalnego GitHub Release? Plik zostanie sprawdzony sumą SHA-256 przed otwarciem instalatora Androida.")
                        .setPositiveButton("Pobierz i sprawdź") { _, _ -> downloadAndVerify(validApkUrl, validChecksumUrl, tag) }
                        .setNegativeButton("Anuluj", null).show()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Nie udało się sprawdzić aktualizacji: ${e.message}" }
            }
        }.start()
    }

    private fun downloadAndVerify(apkUrl: String, checksumUrl: String, tag: String) {
        status.text = "Pobieranie i weryfikacja instalatora $tag…"
        Thread {
            try {
                val folder = File(cacheDir, "updates").apply { mkdirs() }
                val apk = File(folder, "ALL-PHOTO-AI-STUDIO.apk")
                val checksumFile = File(folder, "checksum.txt")
                download(apkUrl, apk)
                download(checksumUrl, checksumFile)
                val expected = Regex("(?i)\\b([a-f0-9]{64})\\b")
                    .find(checksumFile.readText())?.groupValues?.get(1)
                    ?: error("Nieprawidłowy plik sumy kontrolnej")
                val actual = sha256(apk)
                if (!actual.equals(expected, ignoreCase = true)) {
                    apk.delete()
                    error("Niezgodna suma SHA-256. Instalator został odrzucony.")
                }
                runOnUiThread {
                    status.text = "Weryfikacja SHA-256 poprawna. Przygotowuję instalator Androida…"
                    pendingApk = apk
                    launchInstallerWhenAllowed()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Aktualizacja przerwana: ${e.message}" }
            }
        }.start()
    }

    private fun download(url: String, destination: File) {
        require(url.startsWith("https://github.com/") || url.startsWith("https://release-assets.githubusercontent.com/")) {
            "Nieoczekiwany adres pobierania"
        }
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) error("Pobieranie HTTP ${response.code}")
            val body = response.body ?: error("Brak danych")
            require(body.contentLength() <= 300L * 1024L * 1024L || body.contentLength() == -1L) { "APK jest zbyt duży" }
            body.byteStream().use { input -> destination.outputStream().buffered().use { input.copyTo(it) } }
        }
        require(destination.length() > 1_000_000L) { "Pobrany APK jest niekompletny" }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun launchInstallerWhenAllowed() {
        val apk = pendingApk ?: return
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(this)
                .setTitle("Zezwól na instalację aktualizacji")
                .setMessage("Android wymaga jednorazowego zezwolenia na instalowanie APK z tej aplikacji. Włącz uprawnienie, wróć tutaj i ponów instalację.")
                .setPositiveButton("Otwórz ustawienia") { _, _ ->
                    startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Anuluj", null).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
            status.text = "APK zweryfikowany. Dokończ instalację w oknie Androida."
        } catch (e: Exception) {
            status.text = "Nie można uruchomić instalatora: ${e.message}"
        }
    }

    private fun showDiagnostics() {
        val stat = StatFs(filesDir.absolutePath)
        val free = stat.availableBytes / (1024L * 1024L)
        val total = stat.totalBytes / (1024L * 1024L)
        val modelDir = File(filesDir, "models")
        val modelFiles = modelDir.walkTopDown().filter { it.isFile }.toList()
        val modelBytes = modelFiles.sumOf { it.length() }
        val cacheBytes = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "nieznana"
        val report = """
            Wersja aplikacji: $version
            Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
            Wolne miejsce w danych aplikacji: $free MB
            Całkowity sandbox: $total MB
            Pliki modeli: ${modelFiles.size}
            Modele: ${modelBytes / (1024L * 1024L)} MB
            Cache: ${cacheBytes / (1024L * 1024L)} MB
            Pliki niepełne (.part): ${modelFiles.count { it.name.endsWith(".part") }}

            Diagnostyka nie zastępuje testów na fizycznym telefonie.
        """.trimIndent()
        status.text = "Diagnostyka zakończona. Wolne miejsce: $free MB."
        AlertDialog.Builder(this).setTitle("Raport diagnostyczny").setMessage(report)
            .setPositiveButton("OK", null).show()
    }

    private fun repairSafeIssues() {
        val removed = mutableListOf<String>()
        val modelDir = File(filesDir, "models")
        if (modelDir.exists()) {
            modelDir.walkTopDown().filter { it.isFile && (it.name.endsWith(".part") || it.name.endsWith(".tmp")) }
                .forEach { file -> if (file.length() == 0L || System.currentTimeMillis() - file.lastModified() > 24L * 60L * 60L * 1000L) {
                    if (file.delete()) removed.add(file.name)
                } }
        }
        listOf(File(filesDir, "models"), File(filesDir, "projects"), File(cacheDir, "updates"))
            .forEach { if (!it.exists() && !it.mkdirs()) error("Nie można przygotować katalogu ${it.name}") }
        status.text = if (removed.isEmpty()) {
            "Naprawa zakończona. Nie znaleziono bezpiecznych do usunięcia plików tymczasowych. Dane użytkownika zachowano."
        } else {
            "Naprawa zakończona. Usunięto niekompletne pliki tymczasowe: ${removed.joinToString()}. Modele i projekty zachowano."
        }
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
