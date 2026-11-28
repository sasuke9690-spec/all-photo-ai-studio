package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import java.io.OutputStream

class MainActivity : Activity() {
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private var original: Bitmap? = null
    private var edited: Bitmap? = null
    private var brightness = 0f
    private var contrast = 1f
    private var saturation = 1f
    private var rotation = 0f
    private var filter = 0
    private var flipHorizontal = false
    private var flipVertical = false
    private var cropScale = 1f
    private var overlayText = ""
    private data class EditState(val brightness: Float, val contrast: Float, val saturation: Float, val rotation: Float, val filter: Int, val flipH: Boolean, val flipV: Boolean, val crop: Float, val text: String)
    private val undoStack = ArrayDeque<EditState>()
    private val redoStack = ArrayDeque<EditState>()
    private val pickCode = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 22, 18, 18)
            setBackgroundColor(Color.rgb(16, 20, 29))
        }
        root.addView(TextView(this).apply {
            text = "ALL PHOTO AI STUDIO"
            textSize = 25f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); setPadding(0, 6, 0, 4)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Edytor zdjęć • filtry • retusz • eksport"
            textSize = 14f; gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY); setPadding(0, 0, 0, 12)
        }, wrap())
        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(34, 41, 54))
            contentDescription = "Podgląd zdjęcia"
        }
        root.addView(preview, LinearLayout.LayoutParams(-1, dp(300)).apply { bottomMargin = dp(10) })
        status = TextView(this).apply {
            text = "Wybierz zdjęcie, aby rozpocząć."
            setTextColor(Color.LTGRAY); gravity = Gravity.CENTER
        }
        root.addView(status, wrap())
        addButton(root, "Wybierz zdjęcie") { pickImage() }
        addButton(root, "Studio wideo / animacje 2D — MP4 ze zdjęć") { startActivity(Intent(this, MediaStudioActivity::class.java)) }
        addButton(root, "Animowane GIF — utwórz z wielu zdjęć") { startActivity(Intent(this, GifStudioActivity::class.java)) }
        addButton(root, "Studio 3D — obiekty i obracanie OpenGL") { startActivity(Intent(this, Scene3DActivity::class.java)) }
        addButton(root, "Jasność, kontrast i nasycenie") { adjustments() }
        addButton(root, "Filtry: oryginał, czarno-biały, sepia, negatyw") { filters() }
        addButton(root, "Obróć zdjęcie o 90°") { remember(); rotateImage() }
        addButton(root, "Odbij poziomo") { remember(); flipHorizontal = !flipHorizontal; render() }
        addButton(root, "Odbij pionowo") { remember(); flipVertical = !flipVertical; render() }
        addButton(root, "Kadruj zdjęcie") { cropDialog() }
        addButton(root, "Dodaj tekst na zdjęciu") { textDialog() }
        addButton(root, "Cofnij ostatnią zmianę") { undo() }
        addButton(root, "Ponów zmianę") { redo() }
        addButton(root, "Cofnij wszystkie zmiany") { resetImage() }
        addButton(root, "Zapisz w Galerii") { saveImage() }
        addButton(root, "Udostępnij zdjęcie") { shareImage() }
        addButton(root, "Lokalny chatbot AI — offline po pobraniu modelu") { startActivity(Intent(this, LocalChatActivity::class.java)) }
        addButton(root, "Chatboty online — OpenRouter i własne modele API") { startActivity(Intent(this, RemoteChatActivity::class.java)) }
        addButton(root, "Biblioteka modeli i programów AI") { startActivity(Intent(this, AiLibraryActivity::class.java)) }
        addButton(root, "Kopia zapasowa i odzyskiwanie") { startActivity(Intent(this, BackupActivity::class.java)) }
        addButton(root, "Inteligentne aktualizacje, diagnostyka i naprawa") { startActivity(Intent(this, SmartMaintenanceActivity::class.java)) }
        addButton(root, "Centrum chatbotów AI") { chatbotHub() }
        addButton(root, "Darmowe generatory zdjęć AI") { imageAiHub() }
        addButton(root, "Lokalne AI: wycinanie osoby, ubrań i tła") { startActivity(Intent(this, LocalImageToolsActivity::class.java)) }
        addButton(root, "LOKALNY GENERATOR OBRAZÓW AI — MediaPipe") { startActivity(Intent(this, LocalImageGenerationActivity::class.java)) }
        addButton(root, "REALISTYCZNA EDYCJA ZDJĘĆ AI — ubrania, sylwetka, tło") { startActivity(Intent(this, AiRetouchActivity::class.java)) }
        addButton(root, "ALL — studio tekstowe, fikcja 18+ i lokalny autor AI") { startActivity(Intent(this, TextStudioActivity::class.java)) }
        addButton(root, "Funkcje AI") { aiInfo() }
        root.addView(TextView(this).apply {
            text = "Edycja podstawowa działa offline. Oryginał pozostaje bez zmian. Funkcje generatywnej AI wymagają bezpiecznego połączenia z usługą AI."
            textSize = 12f; setTextColor(0xFFADB8CA.toInt()); setPadding(2, 12, 2, 4)
        }, wrap())
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun addButton(root: LinearLayout, label: String, action: () -> Unit) {
        root.addView(Button(this).apply {
            text = label; isAllCaps = false
            setOnClickListener { action() }
        }, wrap())
    }

    private fun pickImage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, pickCode)
    }

    @Deprecated("Kept for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != pickCode || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            val bitmap = decodeScaledBitmap(uri)
            original?.takeIf { !it.isRecycled }?.recycle()
            edited?.takeIf { it !== original && !it.isRecycled }?.recycle()
            original = bitmap
            edited = null
            resetSettings()
            render()
            status.text = "Wczytano zdjęcie: ${bitmap.width} × ${bitmap.height}"
        } catch (e: Exception) { toast("Błąd otwierania: ${e.message}") }
    }

    /**
     * Decode a bounded editing working copy. Full-resolution sources remain untouched in
     * the user's gallery; a 3072 px working edge keeps editor RAM predictable on mobile.
     */
    private fun decodeScaledBitmap(uri: android.net.Uri): Bitmap {
        val maxEdge = 3072
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            val source = ImageDecoder.createSource(contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val scale = minOf(1f, maxEdge.toFloat() / maxOf(info.size.width, info.size.height))
                decoder.setTargetSize(
                    (info.size.width * scale).toInt().coerceAtLeast(1),
                    (info.size.height * scale).toInt().coerceAtLeast(1)
                )
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IllegalStateException("Nie można odczytać zdjęcia")
        var sample = 1
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > maxEdge) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IllegalStateException("Nie można zdekodować zdjęcia")
    }

    private fun resetSettings() {
        brightness = 0f; contrast = 1f; saturation = 1f; rotation = 0f; filter = 0
        flipHorizontal = false; flipVertical = false; cropScale = 1f; overlayText = ""
        undoStack.clear(); redoStack.clear()
    }

    private fun state() = EditState(brightness, contrast, saturation, rotation, filter, flipHorizontal, flipVertical, cropScale, overlayText)
    private fun remember() { undoStack.addLast(state()); if (undoStack.size > 30) undoStack.removeFirst(); redoStack.clear() }
    private fun applyState(s: EditState) {
        brightness=s.brightness; contrast=s.contrast; saturation=s.saturation; rotation=s.rotation; filter=s.filter
        flipHorizontal=s.flipH; flipVertical=s.flipV; cropScale=s.crop; overlayText=s.text; render()
    }
    private fun undo() { if (undoStack.isEmpty()) return toast("Brak zmian do cofnięcia"); redoStack.addLast(state()); applyState(undoStack.removeLast()) }
    private fun redo() { if (redoStack.isEmpty()) return toast("Brak zmian do ponowienia"); undoStack.addLast(state()); applyState(redoStack.removeLast()) }

    private fun render() {
        val source = original ?: return
        val cropW = (source.width * cropScale).toInt().coerceAtLeast(1)
        val cropH = (source.height * cropScale).toInt().coerceAtLeast(1)
        val left = (source.width - cropW) / 2
        val top = (source.height - cropH) / 2
        val cropped = Bitmap.createBitmap(source, left, top, cropW, cropH)
        val matrix = ColorMatrix()
        matrix.setSaturation(if (filter == 1) 0f else saturation)
        val adjust = ColorMatrix(floatArrayOf(
            contrast,0f,0f,0f,brightness, 0f,contrast,0f,0f,brightness,
            0f,0f,contrast,0f,brightness, 0f,0f,0f,1f,0f
        ))
        matrix.postConcat(adjust)
        if (filter == 2) matrix.postConcat(ColorMatrix(floatArrayOf(
            .393f,.769f,.189f,0f,0f, .349f,.686f,.168f,0f,0f,
            .272f,.534f,.131f,0f,0f, 0f,0f,0f,1f,0f
        )))
        if (filter == 3) matrix.postConcat(ColorMatrix(floatArrayOf(
            -1f,0f,0f,0f,255f, 0f,-1f,0f,0f,255f,
            0f,0f,-1f,0f,255f, 0f,0f,0f,1f,0f
        )))
        val filtered = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
        Canvas(filtered).drawBitmap(cropped, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        })
        if (cropped !== source && !cropped.isRecycled) cropped.recycle()
        val transform = Matrix().apply {
            postScale(if (flipHorizontal) -1f else 1f, if (flipVertical) -1f else 1f)
            postRotate(rotation)
        }
        val transformed = if (rotation != 0f || flipHorizontal || flipVertical) {
            Bitmap.createBitmap(filtered, 0, 0, filtered.width, filtered.height, transform, true).also { filtered.recycle() }
        } else filtered
        val result = if (overlayText.isNotBlank()) transformed.copy(Bitmap.Config.ARGB_8888, true) else transformed
        if (overlayText.isNotBlank()) {
            Canvas(result).drawText(overlayText, result.width * 0.06f, result.height * 0.90f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = (result.width * 0.055f).coerceIn(18f, 100f); typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); setShadowLayer(4f, 2f, 2f, Color.BLACK) })
            if (result !== transformed) transformed.recycle()
        }
        edited?.takeIf { it !== source && !it.isRecycled }?.recycle()
        edited = result
        preview.setImageBitmap(result)
    }

    private fun adjustments() {
        if (original == null) return toast("Najpierw wybierz zdjęcie")
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 0) }
        fun addSlider(label: String, min: Int, max: Int, initial: Int, change: (Int) -> Unit) {
            box.addView(TextView(this).apply { text = label; setTextColor(Color.BLACK) })
            box.addView(SeekBar(this).apply {
                this.max = max - min; progress = initial - min
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) { change(p + min); render() }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            })
        }
        val before = state()
        addSlider("Jasność", -100, 100, brightness.toInt()) { brightness = it.toFloat() }
        addSlider("Kontrast", 50, 200, (contrast * 100).toInt()) { contrast = it / 100f }
        addSlider("Nasycenie", 0, 200, (saturation * 100).toInt()) { saturation = it / 100f }
        AlertDialog.Builder(this).setTitle("Dostosuj zdjęcie").setView(box)
            .setPositiveButton("Zastosuj") { _, _ -> undoStack.addLast(before); if (undoStack.size > 30) undoStack.removeFirst(); redoStack.clear() }
            .setNegativeButton("Anuluj") { _, _ -> applyState(before) }.show()
    }

    private fun filters() {
        if (original == null) return toast("Najpierw wybierz zdjęcie")
        val choices = arrayOf("Oryginał", "Czarno-biały", "Sepia", "Negatyw")
        AlertDialog.Builder(this).setTitle("Filtry").setItems(choices) { _, which ->
            remember(); filter = which; render(); status.text = "Filtr: ${choices[which]}"
        }.show()
    }

    private fun rotateImage() {
        if (original == null) return toast("Najpierw wybierz zdjęcie")
        rotation = (rotation + 90f) % 360f; render()
    }

    private fun cropDialog() {
        if (original == null) return toast("Najpierw wybierz zdjęcie")
        val bar = SeekBar(this).apply { max = 50; progress = ((1f - cropScale) * 100f).toInt().coerceIn(0, 50) }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 16, 24, 0); addView(TextView(this@MainActivity).apply { text = "Przytnij symetrycznie: od 0% do 50% z każdej krawędzi"; setTextColor(Color.BLACK) }); addView(bar) }
        AlertDialog.Builder(this).setTitle("Kadrowanie") .setView(box).setPositiveButton("Zastosuj") { _, _ -> remember(); cropScale = 1f - bar.progress / 100f; render() }.setNegativeButton("Anuluj", null).show()
    }

    private fun textDialog() {
        if (original == null) return toast("Najpierw wybierz zdjęcie")
        val field = EditText(this).apply { setText(overlayText); hint = "Wpisz tekst do umieszczenia na zdjęciu" }
        AlertDialog.Builder(this).setTitle("Tekst na zdjęciu").setView(field).setPositiveButton("Zastosuj") { _, _ -> remember(); overlayText = field.text.toString(); render() }.setNeutralButton("Usuń tekst") { _, _ -> remember(); overlayText = ""; render() }.setNegativeButton("Anuluj", null).show()
    }

    private fun resetImage() {
        if (original == null) return toast("Najpierw wybierz zdjęcie")
        remember(); brightness = 0f; contrast = 1f; saturation = 1f; rotation = 0f; filter = 0
        flipHorizontal = false; flipVertical = false; cropScale = 1f; overlayText = ""
        render(); status.text = "Przywrócono oryginalny wygląd."
    }

    private fun exportUri(bitmap: Bitmap): android.net.Uri {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "ALL_PHOTO_AI_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ALL Photo AI Studio")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Nie można utworzyć pliku")
        val out: OutputStream = contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("Nie można zapisać pliku")
        out.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        return uri
    }

    private fun saveImage() {
        val bitmap = edited ?: return toast("Najpierw wybierz zdjęcie")
        try { exportUri(bitmap); status.text = "Zapisano w Galerii"; toast("Zdjęcie zapisane") }
        catch (e: Exception) { toast("Błąd zapisu: ${e.message}") }
    }

    private fun shareImage() {
        val bitmap = edited ?: return toast("Najpierw wybierz zdjęcie")
        try {
            val uri = exportUri(bitmap)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"; putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Udostępnij zdjęcie"))
        } catch (e: Exception) { toast("Błąd udostępniania: ${e.message}") }
    }


    private fun openAiService(label: String, url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (_: Exception) {
            toast("Nie można otworzyć: $label")
        }
    }

    private fun showAiDirectory(title: String, names: Array<String>, urls: Array<String>) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(names) { _, which -> openAiService(names[which], urls[which]) }
            .setNegativeButton("Zamknij", null)
            .show()
    }

    private fun chatbotHub() {
        val names = arrayOf(
            "ChatGPT",
            "Google Gemini",
            "DeepSeek",
            "Microsoft Copilot",
            "HuggingChat",
            "Perplexity",
            "Mistral Le Chat"
        )
        val urls = arrayOf(
            "https://chatgpt.com/",
            "https://gemini.google.com/",
            "https://chat.deepseek.com/",
            "https://copilot.microsoft.com/",
            "https://huggingface.co/chat/",
            "https://www.perplexity.ai/",
            "https://chat.mistral.ai/"
        )
        showAiDirectory("Chatboty AI — wybierz usługę", names, urls)
    }

    private fun imageAiHub() {
        val names = arrayOf(
            "Microsoft Bing Image Creator",
            "Google Gemini — obrazy",
            "Raphael AI",
            "Ideogram",
            "Leonardo AI",
            "ZSky AI"
        )
        val urls = arrayOf(
            "https://www.bing.com/images/create",
            "https://gemini.google.com/",
            "https://raphael.app/",
            "https://ideogram.ai/",
            "https://leonardo.ai/",
            "https://zsky.ai/"
        )
        AlertDialog.Builder(this)
            .setTitle("Generatory obrazów AI")
            .setMessage("Otwierane usługi mają własne zasady, konta i ewentualne limity darmowego użycia. Aplikacja nie pobiera opłat i nie nakłada własnego limitu edycji zdjęć.")
            .setPositiveButton("Pokaż generatory") { _, _ ->
                showAiDirectory("Generatory obrazów AI", names, urls)
            }
            .setNegativeButton("Zamknij", null)
            .show()
    }

    private fun aiInfo() {
        AlertDialog.Builder(this).setTitle("Moduł AI")
            .setMessage("Moduł lokalny zawiera segmentację osoby, ubrań, włosów, skóry i tła oraz generator tekst-na-obraz Stable Diffusion 1.5 przez MediaPipe Image Generator. W ekranie „LOKALNY GENERATOR OBRAZÓW AI” można pobrać model SD 1.5 z Hugging Face (ok. 2,07 GB; przed rozpakowaniem kontrola SHA-256) lub zaimportować własny katalog MediaPipe. Generowanie odbywa się na telefonie po pobraniu modelu. To nie jest jeszcze pełna edycja istniejącego zdjęcia: realistyczna zmiana ubrań i sylwetki, inpainting oraz img2img wymagają dodatkowych pipeline’ów i nie są dostępne lokalnie. Retusz generatywny istniejącego zdjęcia nadal korzysta z skonfigurowanego endpointu API, który może mieć własne opłaty i limity. SDXL, Flux i GGUF nie są obsługiwane przez ten ekran. ONNX/TFLite wymagają adapterów konkretnych zadań.")
            .setPositiveButton("OK", null).show()
    }

    override fun onDestroy() {
        preview.setImageDrawable(null)
        edited?.takeIf { it !== original && !it.isRecycled }?.recycle()
        edited = null
        original?.takeIf { !it.isRecycled }?.recycle()
        original = null
        super.onDestroy()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
