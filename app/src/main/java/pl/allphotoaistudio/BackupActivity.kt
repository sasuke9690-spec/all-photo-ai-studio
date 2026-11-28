package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Portable recovery archive for user data. The archive is exported outside the app sandbox,
 * so it can survive app removal. Restoring is deliberately restricted to app data folders.
 */
class BackupActivity : Activity() {
    private val createRequest = 8201
    private val restoreRequest = 8202
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 22, 22, 22)
            setBackgroundColor(0xFF10141D.toInt())
        }
        root.addView(TextView(this).apply {
            text = "KOPIA ZAPASOWA I ODZYSKIWANIE"
            textSize = 21f
            setTextColor(-1)
            setPadding(0, 0, 0, 12)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Eksport obejmuje lokalne modele, bibliotekę AI i ustawienia aplikacji. Zapisz archiwum w Pobranych, na karcie SD lub w chmurze. Po odinstalowaniu aplikacji dane prywatne są usuwane — do ich odzyskania potrzebujesz takiego zewnętrznego archiwum."
            textSize = 14f
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 0, 0, 16)
        }, wrap())
        addButton(root, "Utwórz kopię zapasową") { createBackup() }
        addButton(root, "Przywróć z kopii zapasowej") { confirmRestore() }
        status = TextView(this).apply {
            text = "Zalecenie: wykonuj kopię przed aktualizacją aplikacji i po dodaniu dużych modeli."
            textSize = 13f
            setTextColor(0xFFB7C4D8.toInt())
            setPadding(0, 18, 0, 0)
        }
        root.addView(status, wrap())
        setContentView(root)
    }

    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun addButton(root: LinearLayout, label: String, action: () -> Unit) {
        root.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }, wrap())
    }

    private fun createBackup() {
        val name = "ALL-PHOTO-AI-BACKUP-${System.currentTimeMillis()}.zip"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, name)
        }
        startActivityForResult(intent, createRequest)
    }

    private fun confirmRestore() {
        AlertDialog.Builder(this)
            .setTitle("Przywrócić kopię?")
            .setMessage("Przywracanie zastąpi bieżące pliki danych i ustawienia. Przed zmianą aplikacja utworzy dodatkowy punkt awaryjny w swoim katalogu. Wybierz archiwum ZIP utworzone przez ALL PHOTO AI STUDIO.")
            .setPositiveButton("Wybierz kopię") { _, _ ->
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/zip"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivityForResult(intent, restoreRequest)
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    @Deprecated("Kept for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            createRequest -> exportBackup(uri)
            restoreRequest -> restoreBackup(uri)
        }
    }

    private fun exportBackup(uri: Uri) {
        status.text = "Tworzenie kopii zapasowej…"
        try {
            contentResolver.openOutputStream(uri)?.use { raw ->
                ZipOutputStream(raw.buffered()).use { zip ->
                    val manifest = JSONObject()
                        .put("format", "all-photo-ai-backup")
                        .put("version", 1)
                        .put("createdAt", System.currentTimeMillis())
                        .put("package", packageName)
                    zip.putNextEntry(ZipEntry("backup-info.json"))
                    zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    addDirectory(zip, filesDir, "files", setOf("cache", "code_cache", "recovery"))
                    val prefsDir = File(applicationInfo.dataDir, "shared_prefs")
                    if (prefsDir.isDirectory) addDirectory(zip, prefsDir, "shared_prefs", emptySet())
                    val databasesDir = File(applicationInfo.dataDir, "databases")
                    if (databasesDir.isDirectory) addDirectory(zip, databasesDir, "databases", emptySet())
                }
            } ?: error("Nie można zapisać wybranego pliku")
            status.text = "Kopia zapasowa została zapisana. Przechowuj ją poza aplikacją."
            toast("Kopia zapasowa gotowa")
        } catch (e: Exception) {
            status.text = "Błąd tworzenia kopii: ${e.message}"
            toast("Nie udało się utworzyć kopii")
        }
    }

    private fun addDirectory(zip: ZipOutputStream, root: File, prefix: String, excluded: Set<String>) {
        if (!root.exists()) return
        val base = root.canonicalFile
        root.walkTopDown().forEach { file ->
            if (file == root) return@forEach
            val relative = file.relativeTo(root).invariantSeparatorsPath
            if (relative.split('/').any { it in excluded }) return@forEach
            if (file.isFile && (file.name.endsWith(".part") || file.name.endsWith(".tmp"))) return@forEach
            val canonical = file.canonicalFile
            require(canonical.path.startsWith(base.path + File.separator)) { "Nieprawidłowa ścieżka pliku" }
            val entryName = "$prefix/$relative" + if (file.isDirectory) "/" else ""
            zip.putNextEntry(ZipEntry(entryName))
            if (file.isFile) file.inputStream().buffered().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }

    private fun restoreBackup(uri: Uri) {
        status.text = "Sprawdzanie i przywracanie kopii…"
        try {
            val staging = File(cacheDir, "restore-staging").apply { deleteRecursively(); mkdirs() }
            var validManifest = false
            var totalBytes = 0L
            contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw.buffered()).use { zip ->
                    var count = 0
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        count++
                        require(count <= 20000) { "Archiwum zawiera zbyt wiele plików" }
                        require(!entry.name.startsWith("/") && !entry.name.contains("\\") &&
                            entry.name.split('/').filter { it.isNotEmpty() }.none { it == ".." || it == "." }) { "Niebezpieczna ścieżka w archiwum" }
                        if (entry.name == "backup-info.json") {
                            val bytes = zip.readBytes()
                            val meta = JSONObject(String(bytes, Charsets.UTF_8))
                            require(meta.optString("format") == "all-photo-ai-backup" && meta.optInt("version") == 1) {
                                "To nie jest obsługiwana kopia ALL PHOTO AI STUDIO"
                            }
                            validManifest = true
                        } else if (entry.name.startsWith("files/") || entry.name.startsWith("shared_prefs/") || entry.name.startsWith("databases/")) {
                            val out = File(staging, entry.name).canonicalFile
                            require(out.path.startsWith(staging.canonicalPath + File.separator)) { "Niebezpieczna ścieżka" }
                            if (entry.isDirectory) out.mkdirs() else {
                                out.parentFile?.mkdirs()
                                out.outputStream().buffered().use { output ->
                                    val buffer = ByteArray(64 * 1024)
                                    while (true) {
                                        val n = zip.read(buffer)
                                        if (n < 0) break
                                        totalBytes += n
                                        require(totalBytes <= 8L * 1024L * 1024L * 1024L) { "Kopia przekracza limit bezpieczeństwa 8 GB" }
                                        output.write(buffer, 0, n)
                                    }
                                }
                            }
                        }
                        zip.closeEntry()
                    }
                }
            } ?: error("Nie można odczytać wybranego pliku")
            require(validManifest) { "Brak nagłówka kopii zapasowej" }

            // Keep a local emergency snapshot before replacing current data.
            val recovery = File(filesDir, "recovery").apply { mkdirs() }
            val safetyCopy = File(recovery, "before-restore-${System.currentTimeMillis()}.zip")
            ZipOutputStream(safetyCopy.outputStream().buffered()).use { zip ->
                addDirectory(zip, filesDir, "files", setOf("cache", "code_cache", "recovery"))
                val prefsDir = File(applicationInfo.dataDir, "shared_prefs")
                if (prefsDir.isDirectory) addDirectory(zip, prefsDir, "shared_prefs", emptySet())
                val databasesDir = File(applicationInfo.dataDir, "databases")
                if (databasesDir.isDirectory) addDirectory(zip, databasesDir, "databases", emptySet())
            }

            // Replace old app files instead of merging stale files into the restored state.
            filesDir.listFiles()?.filter { it.name != "recovery" }?.forEach { it.deleteRecursively() }
            val restoredFiles = File(staging, "files")
            if (restoredFiles.isDirectory) copyTree(restoredFiles, filesDir)
            val prefsTarget = File(applicationInfo.dataDir, "shared_prefs")
            val restoredPrefs = File(staging, "shared_prefs")
            if (restoredPrefs.isDirectory) {
                prefsTarget.deleteRecursively()
                copyTree(restoredPrefs, prefsTarget)
            }
            val restoredDatabases = File(staging, "databases")
            if (restoredDatabases.isDirectory) {
                val databasesTarget = File(applicationInfo.dataDir, "databases")
                databasesTarget.deleteRecursively()
                copyTree(restoredDatabases, databasesTarget)
            }
            staging.deleteRecursively()
            status.text = "Przywracanie zakończone. Zamknij i uruchom ponownie aplikację."
            AlertDialog.Builder(this)
                .setTitle("Przywracanie zakończone")
                .setMessage("Dane zostały przywrócone. Uruchom ponownie aplikację, aby wczytać ustawienia i bibliotekę modeli.")
                .setPositiveButton("Zamknij aplikację") { _, _ -> finishAffinity() }
                .setNegativeButton("Później", null)
                .show()
        } catch (e: Exception) {
            status.text = "Nie udało się przywrócić kopii: ${e.message}"
            toast("Przywracanie nie powiodło się")
        }
    }

    private fun copyTree(source: File, destination: File) {
        if (source.isDirectory) {
            destination.mkdirs()
            source.listFiles()?.forEach { child -> copyTree(child, File(destination, child.name)) }
        } else {
            destination.parentFile?.mkdirs()
            source.inputStream().buffered().use { input ->
                destination.outputStream().buffered().use { output -> input.copyTo(output) }
            }
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
