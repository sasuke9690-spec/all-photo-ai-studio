package pl.allai.studio

import androidx.activity.ComponentActivity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.CheckBox
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private var original: Bitmap? = null
    private var brightness = 100
    private var contrast = 100
    private var saturation = 100
    private var monochrome = false
    private var rotation = 0
    private var flipHorizontal = false
    private var busy = false
    private var clothingOverlay: Bitmap? = null
    private var previewBitmap: Bitmap? = null
    private var overlayScale = 60
    private var overlayX = 0
    private var overlayY = 0
    private lateinit var endpointInput: EditText
    private lateinit var promptInput: EditText
    private lateinit var workflowInput: EditText
    private lateinit var consentCheck: CheckBox

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) loadImage(uri)
    }

    private val overlayPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) loadClothingOverlay(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    override fun onDestroy() {
        original?.recycle()
        original = null
        clothingOverlay?.recycle()
        clothingOverlay = null
        previewBitmap?.recycle()
        previewBitmap = null
        super.onDestroy()
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(24))
            setBackgroundColor(Color.rgb(15, 19, 28))
        }
        val scroll = ScrollView(this).apply { addView(page) }
        page.addView(TextView(this).apply {
            text = "ALL AI – STUDIO"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(4))
        }, matchWrap())
        page.addView(actionButton("Uruchom lokalnego asystenta AI") {
            startActivity(Intent(this, LocalAiChatActivity::class.java))
        })
        page.addView(TextView(this).apply {
            text = "Edytor zdjęć • narzędzia lokalne AI"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            setPadding(0, 0, 0, dp(16))
        }, matchWrap())

        preview = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(31, 38, 51))
            setImageResource(android.R.drawable.ic_menu_gallery)
            contentDescription = "Podgląd edytowanego zdjęcia"
        }
        page.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(280)))
        page.addView(actionButton("Wybierz zdjęcie") { imagePicker.launch("image/*") })
        page.addView(sectionTitle("KOREKCJA OBRAZU"))
        addSlider(page, "Jasność", 0, 200, 100) { brightness = it; updatePreview() }
        addSlider(page, "Kontrast", 0, 200, 100) { contrast = it; updatePreview() }
        addSlider(page, "Nasycenie", 0, 200, 100) { saturation = it; updatePreview() }

        val presets = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        presets.addView(actionButton("Oryginał") { resetAdjustments() }, weighted())
        presets.addView(actionButton("Czarno-białe") { monochrome = !monochrome; updatePreview() }, weighted())
        page.addView(presets, matchWrap())

        page.addView(sectionTitle("NARZĘDZIA AI"))
        page.addView(actionButton("Usuń tło AI") { removeBackgroundAi() })
        page.addView(sectionTitle("GENERATYWNA EDYCJA AI – SERWER COMFYUI"))
        page.addView(TextView(this).apply { text = "Połącz własny serwer ComfyUI z modelem generatywnym. Zdjęcie zostanie wysłane na wskazany serwer. Workflow może realizować zmianę ubrań, stylizacji, tła, retusz i inne edycje."; setTextColor(Color.LTGRAY); textSize = 12f })
        endpointInput = EditText(this).apply { hint = "Adres serwera HTTPS, np. https://twoj-serwer"; setSingleLine(true); setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
        page.addView(endpointInput, matchWrap())
        promptInput = EditText(this).apply { hint = "Opisz zmianę, np. zamień ubranie na czerwoną sukienkę"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); minLines = 2; gravity = Gravity.TOP }
        page.addView(promptInput, matchWrap())
        workflowInput = EditText(this).apply { hint = "Wklej workflow API JSON z ComfyUI. Placeholdery: \${IMAGE_FILENAME} i \${PROMPT}."; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); minLines = 5; gravity = Gravity.TOP; setTextIsSelectable(true) }
        page.addView(workflowInput, matchWrap())
        consentCheck = CheckBox(this).apply { text = "Potwierdzam, że przedstawiona osoba jest pełnoletnia i wyraziła zgodę na edycję."; setTextColor(Color.WHITE) }
        page.addView(consentCheck, matchWrap())
        page.addView(actionButton("Wykonaj generatywną edycję AI") { runGenerativeEdit() })
        page.addView(actionButton("Dodaj ubranie / warstwę PNG") { overlayPicker.launch("image/png") })
        addSlider(page, "Szerokość warstwy ubrania", 10, 150, 60) { overlayScale = it; updatePreview() }
        addSlider(page, "Pozycja ubrania poziomo", -100, 100, 0) { overlayX = it; updatePreview() }
        addSlider(page, "Pozycja ubrania pionowo", -100, 100, 0) { overlayY = it; updatePreview() }
        page.addView(actionButton("Usuń dodaną warstwę ubrania") {
            clothingOverlay?.recycle(); clothingOverlay = null; updatePreview()
            status.text = "Warstwa ubrania usunięta."
        })
        page.addView(TextView(this).apply {
            text = "Segmentacja osoby działa lokalnie na urządzeniu. Najlepsze wyniki uzyskasz na zdjęciach z wyraźnie widoczną osobą."
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(dp(4), 0, dp(4), dp(4))
        }, matchWrap())

        page.addView(sectionTitle("OBRÓT I ODBICIE"))
        val transforms = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        transforms.addView(actionButton("Obróć 90°") { rotation = (rotation + 90) % 360; updatePreview() }, weighted())
        transforms.addView(actionButton("Odbij") { flipHorizontal = !flipHorizontal; updatePreview() }, weighted())
        page.addView(transforms, matchWrap())
        page.addView(actionButton("Zapisz edytowane zdjęcie") { saveImage() })
        status = TextView(this).apply {
            text = "Wybierz zdjęcie, aby rozpocząć edycję."
            textSize = 13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(8))
        }
        page.addView(status, matchWrap())
        setContentView(scroll)
    }

    private fun sectionTitle(value: String) = TextView(this).apply {
        text = value
        textSize = 15f
        setTextColor(Color.rgb(126, 190, 255))
        setPadding(0, dp(18), 0, dp(6))
    }

    private fun actionButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { if (!busy) action() }
        }

    private fun addSlider(parent: LinearLayout, label: String, min: Int, max: Int, initial: Int, onValue: (Int) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val caption = TextView(this).apply {
            text = "$label: $initial%"
            textSize = 14f
            setTextColor(Color.WHITE)
        }
        val slider = SeekBar(this).apply {
            this.max = max - min
            progress = initial - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = progress + min
                    caption.text = "$label: $value%"
                    onValue(value)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        row.addView(caption)
        row.addView(slider)
        parent.addView(row, matchWrap())
    }

    private fun loadImage(uri: Uri) {
        try {
            val bitmap = if (Build.VERSION.SDK_INT >= 28) {
                val source = android.graphics.ImageDecoder.createSource(contentResolver, uri)
                android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val width = info.size.width
                    val height = info.size.height
                    val scale = minOf(1.0, 2048.0 / max(width, height))
                    decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                val sample = max(1, max(bounds.outWidth, bounds.outHeight) / 2048)
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            }
            if (bitmap == null) {
                toast("Nie udało się odczytać zdjęcia.")
                return
            }
            original?.recycle()
            clothingOverlay?.recycle(); clothingOverlay = null
            original = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            bitmap.recycle()
            resetAdjustments()
            status.text = "Zdjęcie wczytane. Podgląd roboczy do 2048 px."
        } catch (e: Exception) {
            toast("Błąd wczytywania zdjęcia: ${e.localizedMessage ?: "nieznany błąd"}")
        }
    }

    private fun loadClothingOverlay(uri: Uri) {
        try {
            val bitmap = if (Build.VERSION.SDK_INT >= 28) {
                val source = android.graphics.ImageDecoder.createSource(contentResolver, uri)
                android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val scale = minOf(1.0, 1600.0 / max(info.size.width, info.size.height))
                    decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                val sample = max(1, max(bounds.outWidth, bounds.outHeight) / 1600)
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            } ?: throw IllegalStateException("Nie można odczytać warstwy PNG.")
            clothingOverlay?.recycle()
            clothingOverlay = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            bitmap.recycle()
            overlayScale = 60; overlayX = 0; overlayY = 0
            updatePreview()
            status.text = "Dodano przezroczystą warstwę. Ustaw jej rozmiar i pozycję suwakami."
        } catch (e: Exception) {
            toast("Nie udało się dodać warstwy: ${e.localizedMessage ?: "błąd pliku"}")
        }
    }

    private fun runGenerativeEdit() {
        val source = original ?: run { toast("Najpierw wybierz zdjęcie."); return }
        val endpoint = endpointInput.text.toString().trim().trimEnd('/')
        val prompt = promptInput.text.toString().trim()
        val workflowText = workflowInput.text.toString().trim()
        if (!endpoint.startsWith("https://")) { toast("Wpisz adres HTTPS serwera ComfyUI."); return }
        if (prompt.isBlank() || workflowText.isBlank()) { toast("Wpisz opis edycji i workflow API JSON."); return }
        if (!consentCheck.isChecked) { toast("Potwierdź pełnoletność i zgodę osoby na edycję."); return }
        if (busy) return
        val workflow = try { JSONObject(workflowText) } catch (_: Exception) { toast("Workflow nie jest poprawnym JSON."); return }
        busy = true
        status.text = "Wysyłanie zdjęcia do serwera AI…"
        Thread {
            try {
                val inputFile = File(cacheDir, "all_ai_input_${System.currentTimeMillis()}.png")
                FileOutputStream(inputFile).use { out ->
                    val bmp = source.copy(Bitmap.Config.ARGB_8888, false)
                    try { if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IllegalStateException("Nie udało się przygotować zdjęcia.") } finally { bmp.recycle() }
                }
                val uploadedName = uploadComfyImage(endpoint, inputFile)
                inputFile.delete()
                val replaced = replaceWorkflowTokens(workflow, uploadedName, prompt)
                val submit = JSONObject().put("prompt", replaced)
                val response = httpRequest("$endpoint/prompt", "POST", submit.toString().toByteArray(Charsets.UTF_8), "application/json")
                val promptId = JSONObject(response).optString("prompt_id")
                if (promptId.isBlank()) throw IllegalStateException("Serwer nie zwrócił prompt_id.")
                runOnUiThread { status.text = "Model AI pracuje…" }
                var output: JSONObject? = null
                for (attempt in 0 until 180) {
                    Thread.sleep(2000)
                    val historyText = httpRequest("$endpoint/history/$promptId", "GET")
                    val history = JSONObject(historyText).optJSONObject(promptId)
                    val outputs = history?.optJSONObject("outputs")
                    if (outputs != null) {
                        val keys = outputs.keys()
                        while (keys.hasNext() && output == null) {
                            val node = outputs.optJSONObject(keys.next()) ?: continue
                            val images = node.optJSONArray("images") ?: continue
                            if (images.length() > 0) output = images.optJSONObject(0)
                        }
                    }
                    if (output != null) break
                }
                val imageInfo = output ?: throw IllegalStateException("Brak wyniku. Sprawdź workflow i logi ComfyUI.")
                val query = "filename=${enc(imageInfo.getString("filename"))}&subfolder=${enc(imageInfo.optString("subfolder"))}&type=${enc(imageInfo.optString("type", "output"))}"
                val bytes = httpRequestBytes("$endpoint/view?$query", "GET")
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IllegalStateException("Serwer zwrócił nieprawidłowy obraz.")
                val scale = minOf(1.0, 2048.0 / max(decoded.width, decoded.height))
                val result = if (scale < 1.0) Bitmap.createScaledBitmap(decoded, (decoded.width * scale).roundToInt(), (decoded.height * scale).roundToInt(), true) else decoded
                runOnUiThread {
                    if (original !== source) { result.recycle(); status.text = "Zdjęcie źródłowe zmieniło się podczas edycji."; busy = false; return@runOnUiThread }
                    original?.recycle(); original = result
                    clothingOverlay?.recycle(); clothingOverlay = null
                    resetAdjustments()
                    status.text = "Generatywna edycja AI zakończona. Zapisz wynik w galerii."
                    toast("Gotowe. Sprawdź wynik i zapisz zdjęcie.")
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Edycja AI nie powiodła się."; toast("Błąd serwera AI: ${e.localizedMessage ?: "nieznany błąd"}") }
            } finally {
                busy = false
            }
        }.start()
    }

    private fun uploadComfyImage(endpoint: String, file: File): String {
        val boundary = "----ALLAI${System.currentTimeMillis()}"
        val connection = (URL("$endpoint/upload/image").openConnection() as HttpURLConnection).apply { requestMethod = "POST"; doOutput = true; connectTimeout = 20000; readTimeout = 60000; setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary") }
        connection.outputStream.use { out ->
            out.write("--$boundary\r\nContent-Disposition: form-data; name=\"image\"; filename=\"source.png\"\r\nContent-Type: image/png\r\n\r\n".toByteArray())
            FileInputStream(file).use { it.copyTo(out) }
            out.write("\r\n--$boundary--\r\n".toByteArray())
        }
        val response = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        return JSONObject(response).getString("name")
    }

    private fun replaceWorkflowTokens(value: Any, imageName: String, prompt: String): Any = when (value) {
        is JSONObject -> JSONObject().also { out -> val keys = value.keys(); while (keys.hasNext()) { val key = keys.next(); out.put(key, replaceWorkflowTokens(value.get(key), imageName, prompt)) } }
        is org.json.JSONArray -> org.json.JSONArray().also { out -> for (i in 0 until value.length()) out.put(replaceWorkflowTokens(value.get(i), imageName, prompt)) }
        is String -> value.replace("\${IMAGE_FILENAME}", imageName).replace("\${PROMPT}", prompt)
        else -> value
    }

    private fun httpRequest(url: String, method: String, body: ByteArray? = null, contentType: String? = null): String = String(httpRequestBytes(url, method, body, contentType), Charsets.UTF_8)

    private fun httpRequestBytes(url: String, method: String, body: ByteArray? = null, contentType: String? = null): ByteArray {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply { requestMethod = method; connectTimeout = 20000; readTimeout = 60000; if (body != null) { doOutput = true; setRequestProperty("Content-Type", contentType ?: "application/json") } }
        if (body != null) connection.outputStream.use { it.write(body) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        connection.disconnect()
        if (code !in 200..299) throw IllegalStateException("HTTP $code: ${String(bytes, Charsets.UTF_8).take(300)}")
        return bytes
    }

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

    private fun removeBackgroundAi() {
        val source = original
        if (source == null) {
            toast("Najpierw wybierz zdjęcie.")
            return
        }
        val labels = arrayOf("Białe tło", "Czarne tło", "Niebieskie tło")
        val colors = intArrayOf(Color.WHITE, Color.BLACK, Color.rgb(35, 90, 160))
        AlertDialog.Builder(this)
            .setTitle("Usuń tło – AI")
            .setItems(labels) { _, which -> runSegmentation(source, colors[which]) }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun runSegmentation(source: Bitmap, backgroundColor: Int) {
        if (busy) return
        busy = true
        status.text = "AI analizuje zdjęcie…"
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .build()
        val segmenter = Segmentation.getClient(options)
        try {
            segmenter.process(InputImage.fromBitmap(source, 0))
                .addOnSuccessListener { mask ->
                    try {
                        if (original !== source || source.isRecycled) return@addOnSuccessListener
                        val width = source.width
                        val height = source.height
                        val pixels = IntArray(width * height)
                        source.getPixels(pixels, 0, width, 0, 0, width, height)
                        val buffer = mask.buffer
                        buffer.rewind()
                        val maskWidth = mask.width
                        val maskHeight = mask.height
                        val bgR = Color.red(backgroundColor)
                        val bgG = Color.green(backgroundColor)
                        val bgB = Color.blue(backgroundColor)
                        for (y in 0 until height) {
                            val my = (y.toLong() * maskHeight / height).toInt().coerceIn(0, maskHeight - 1)
                            for (x in 0 until width) {
                                val mx = (x.toLong() * maskWidth / width).toInt().coerceIn(0, maskWidth - 1)
                                val index = y * width + x
                                val maskIndex = my * maskWidth + mx
                                val confidence = buffer.getFloat(maskIndex * 4).coerceIn(0f, 1f)
                                val foreground = pixels[index]
                                val alpha = confidence
                                val red = (Color.red(foreground) * alpha + bgR * (1f - alpha)).roundToInt()
                                val green = (Color.green(foreground) * alpha + bgG * (1f - alpha)).roundToInt()
                                val blue = (Color.blue(foreground) * alpha + bgB * (1f - alpha)).roundToInt()
                                pixels[index] = Color.rgb(red, green, blue)
                            }
                        }
                        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        result.setPixels(pixels, 0, width, 0, 0, width, height)
                        if (original === source) {
                            original = result
                            source.recycle()
                            brightness = 100
                            contrast = 100
                            saturation = 100
                            monochrome = false
                            rotation = 0
                            flipHorizontal = false
                            updatePreview()
                            status.text = "Tło usunięte przez lokalny model AI."
                            toast("Gotowe. Wybierz Zapisz, aby zachować zdjęcie.")
                        } else {
                            result.recycle()
                        }
                    } catch (e: Exception) {
                        status.text = "Nie udało się przetworzyć maski AI."
                        toast("Błąd przetwarzania AI: ${e.localizedMessage ?: "nieznany błąd"}")
                    }
                }
                .addOnFailureListener { error ->
                    status.text = "Analiza AI nie powiodła się."
                    toast("Błąd AI: ${error.localizedMessage ?: "nieznany błąd"}")
                }
                .addOnCompleteListener {
                    busy = false
                    segmenter.close()
                }
        } catch (e: Exception) {
            busy = false
            segmenter.close()
            status.text = "Nie udało się uruchomić narzędzia AI."
            toast("Błąd uruchomienia AI: ${e.localizedMessage ?: "nieznany błąd"}")
        }
    }

    private fun resetAdjustments() {
        brightness = 100
        contrast = 100
        saturation = 100
        monochrome = false
        rotation = 0
        flipHorizontal = false
        updatePreview()
        status.text = if (original == null) "Najpierw wybierz zdjęcie." else "Korekty i transformacje przywrócone."
    }

    private fun colorFilter(): ColorMatrixColorFilter {
        val matrix = ColorMatrix().apply { setSaturation(if (monochrome) 0f else saturation / 100f) }
        val scale = contrast / 100f
        val offset = (brightness - 100) * 1.15f
        val tone = ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, offset,
            0f, scale, 0f, 0f, offset,
            0f, 0f, scale, 0f, offset,
            0f, 0f, 0f, 1f, 0f
        ))
        matrix.postConcat(tone)
        return ColorMatrixColorFilter(matrix)
    }

    private fun updatePreview() {
        preview.colorFilter = null
        preview.rotation = 0f
        preview.scaleX = 1f
        val rendered = try { renderEdited() } catch (_: Exception) { null }
        if (rendered != null) {
            previewBitmap?.recycle()
            previewBitmap = rendered
            preview.setImageBitmap(rendered)
        } else {
            preview.setImageResource(android.R.drawable.ic_menu_gallery)
        }
    }

    private fun renderEdited(): Bitmap? {
        val source = original ?: return null
        val swap = rotation % 180 != 0
        val width = if (swap) source.height else source.width
        val height = if (swap) source.width else source.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = colorFilter() }
        val matrix = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            if (flipHorizontal) postScale(-1f, 1f)
            postRotate(rotation.toFloat())
            postTranslate(width / 2f, height / 2f)
        }
        canvas.drawBitmap(source, matrix, paint)
        clothingOverlay?.let { garment ->
            val targetWidth = width * (overlayScale / 100f)
            val scale = targetWidth / garment.width.toFloat()
            val overlayMatrix = Matrix().apply {
                postTranslate(-garment.width / 2f, -garment.height / 2f)
                postScale(scale, scale)
                postTranslate(width / 2f + width * overlayX / 200f, height / 2f + height * overlayY / 200f)
            }
            canvas.drawBitmap(garment, overlayMatrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        return output
    }

    private fun saveImage() {
        val bitmap = try { renderEdited() } catch (e: Exception) {
            toast("Za mało pamięci, aby przygotować zdjęcie.")
            null
        } ?: run {
            toast("Najpierw wybierz zdjęcie.")
            return
        }
        var stream: java.io.OutputStream? = null
        var savedUri: Uri? = null
        try {
            val name = "ALL_AI_${System.currentTimeMillis()}.jpg"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ALL AI")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Nie można utworzyć pliku w galerii.")
            savedUri = uri
            stream = contentResolver.openOutputStream(uri) ?: throw IllegalStateException("Brak dostępu do zapisu.")
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)) throw IllegalStateException("Zapis JPEG nie powiódł się.")
            stream.close()
            stream = null
            if (Build.VERSION.SDK_INT >= 29) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                contentResolver.update(uri, done, null, null)
            }
            status.text = "Zapisano w Galerii → Pictures/ALL AI."
            toast("Zdjęcie zapisane w galerii.")
        } catch (e: Exception) {
            savedUri?.let { try { contentResolver.delete(it, null, null) } catch (_: Exception) {} }
            toast("Błąd zapisu: ${e.localizedMessage ?: "nieznany błąd"}")
        } finally {
            try { stream?.close() } catch (_: Exception) {}
            bitmap.recycle()
        }
    }

    private fun weighted() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
