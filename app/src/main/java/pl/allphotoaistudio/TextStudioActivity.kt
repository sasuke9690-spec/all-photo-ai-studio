package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.*

/**
 * Offline-first writing workspace. Drafts are stored only in this app's private preferences.
 * AI generation is delegated to the separately installed local LLM screen; no paid API is required.
 */
class TextStudioActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("text_studio_v1", MODE_PRIVATE) }
    private lateinit var titleField: EditText
    private lateinit var promptField: EditText
    private lateinit var textField: EditText
    private lateinit var status: TextView
    private lateinit var styleSpinner: Spinner

    private val styles = arrayOf(
        "Opowiadanie", "Romans", "Zmysłowy opis", "Erotyczna fikcja 18+",
        "Dialog / roleplay dorosłych", "Flirt", "Opis postaci", "Dowolny tekst"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 18)
            setBackgroundColor(Color.rgb(16, 20, 29))
        }
        root.addView(TextView(this).apply {
            text = "ALL — STUDIO TEKSTOWE"
            textSize = 22f
            setTextColor(Color.WHITE)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Twórz, poprawiaj i zapisuj teksty lokalnie. Możesz przygotować także fikcję erotyczną 18+ dotyczącą wyłącznie dorosłych, świadomych i wyrażających zgodę postaci."
            textSize = 13f
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 8, 0, 12)
        }, wrap())

        titleField = field("Tytuł / nazwa", "")
        root.addView(titleField, wrap())
        styleSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@TextStudioActivity, android.R.layout.simple_spinner_dropdown_item, styles)
        }
        root.addView(TextView(this).apply { text = "Rodzaj tekstu"; setTextColor(Color.WHITE) }, wrap())
        root.addView(styleSpinner, wrap())

        promptField = field("Polecenie dla lokalnego AI — opisz, co napisać lub poprawić", "")
        promptField.minLines = 3
        root.addView(promptField, wrap())
        textField = field("Treść tekstu", "")
        textField.minLines = 9
        textField.gravity = android.view.Gravity.TOP
        root.addView(textField, LinearLayout.LayoutParams(-1, dp(240)))

        addButton(root, "Utwórz / popraw z lokalnym chatbotem AI") { sendToLocalAi() }
        addButton(root, "Zapisz tekst na urządzeniu") { saveDraft() }
        addButton(root, "Otwórz zapisane teksty") { showDrafts() }
        addButton(root, "Kopiuj tekst") { copyText() }
        addButton(root, "Udostępnij tekst") { shareText() }
        status = TextView(this).apply {
            text = "Teksty pozostają w pamięci aplikacji, dopóki samodzielnie ich nie udostępnisz."
            setTextColor(0xFFB7C4D8.toInt())
            setPadding(0, 12, 0, 0)
        }
        root.addView(status, wrap())
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun field(hintText: String, value: String) = EditText(this).apply {
        hint = hintText
        setText(value)
        setTextColor(Color.WHITE)
        setHintTextColor(0xFF9AA7BA.toInt())
        textSize = 14f
        setPadding(12, 10, 12, 10)
        setBackgroundColor(0xFF222B3A.toInt())
    }

    private fun addButton(root: LinearLayout, label: String, action: () -> Unit) {
        root.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }, wrap())
    }

    private fun sendToLocalAi() {
        val instruction = promptField.text.toString().trim()
        val current = textField.text.toString().trim()
        if (instruction.isBlank() && current.isBlank()) {
            status.text = "Wpisz polecenie albo tekst do poprawienia."
            return
        }
        val safeStyle = styles[styleSpinner.selectedItemPosition]
        val fullPrompt = buildString {
            append("Pracuj jako polskojęzyczny redaktor i autor. Rodzaj tekstu: ")
            append(safeStyle).append(". ")
            append("Twórz wyłącznie treści dotyczące fikcyjnych, pełnoletnich osób; wszystkie postacie muszą być świadome i wyrażać zgodę. ")
            if (instruction.isNotBlank()) append("Polecenie: ").append(instruction).append(" ")
            if (current.isNotBlank()) append("Tekst źródłowy do poprawy lub rozwinięcia: ").append(current)
            else append("Napisz nowy tekst zgodnie z poleceniem.")
            append(" Odpowiedz samym gotowym tekstem po polsku.")
        }
        startActivity(Intent(this, LocalChatActivity::class.java).putExtra("initial_prompt", fullPrompt))
        status.text = "Polecenie przekazano do lokalnego chatbota. Wygenerowany tekst skopiuj z rozmowy i wklej tutaj, aby go zapisać."
    }

    private fun saveDraft() {
        val body = textField.text.toString().trim()
        if (body.isBlank()) return statusMessage("Nie ma tekstu do zapisania.")
        val title = titleField.text.toString().trim().ifBlank { "Tekst ${System.currentTimeMillis()}" }
        val drafts = readDrafts()
        drafts.put(org.json.JSONObject()
            .put("title", title)
            .put("style", styles[styleSpinner.selectedItemPosition])
            .put("body", body)
            .put("savedAt", System.currentTimeMillis()))
        prefs.edit().putString("drafts", drafts.toString()).apply()
        statusMessage("Zapisano tekst: $title")
    }

    private fun readDrafts(): org.json.JSONArray = try {
        org.json.JSONArray(prefs.getString("drafts", "[]"))
    } catch (_: Exception) { org.json.JSONArray() }

    private fun showDrafts() {
        val drafts = readDrafts()
        if (drafts.length() == 0) return statusMessage("Nie masz jeszcze zapisanych tekstów.")
        val labels = Array(drafts.length()) { i ->
            val item = drafts.optJSONObject(i)
            item?.optString("title", "Bez tytułu") ?: "Bez tytułu"
        }
        AlertDialog.Builder(this).setTitle("Zapisane teksty")
            .setItems(labels) { _, index ->
                val item = drafts.optJSONObject(index) ?: return@setItems
                titleField.setText(item.optString("title"))
                textField.setText(item.optString("body"))
                val styleIndex = styles.indexOf(item.optString("style")).coerceAtLeast(0)
                styleSpinner.setSelection(styleIndex)
                statusMessage("Wczytano: ${labels[index]}")
            }
            .setNegativeButton("Zamknij", null).show()
    }

    private fun copyText() {
        val body = textField.text.toString()
        if (body.isBlank()) return statusMessage("Brak tekstu do skopiowania.")
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(titleField.text.toString(), body))
        statusMessage("Skopiowano tekst do schowka.")
    }

    private fun shareText() {
        val body = textField.text.toString()
        if (body.isBlank()) return statusMessage("Brak tekstu do udostępnienia.")
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, titleField.text.toString())
            putExtra(Intent.EXTRA_TEXT, body)
        }, "Udostępnij tekst"))
    }

    private fun statusMessage(message: String) {
        status.text = message
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
