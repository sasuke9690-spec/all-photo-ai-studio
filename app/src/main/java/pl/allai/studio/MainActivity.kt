package pl.allai.studio

import androidx.activity.ComponentActivity
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import java.io.OutputStream
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private var original: Bitmap? = null
    private var brightness = 100
    private var contrast = 100
    private var saturation = 100
    private var monochrome = false

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) loadImage(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(24))
            setBackgroundColor(Color.rgb(15, 19, 28))
        }
        val scroll = ScrollView(this).apply { addView(page) }
        val heading = TextView(this).apply {
            text = "ALL AI – STUDIO"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(4))
        }
        page.addView(heading, matchWrap())
        page.addView(TextView(this).apply {
            text = "Lokalny edytor zdjęć • wersja 1.0"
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

        val presets = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        presets.addView(actionButton("Oryginał") { resetAdjustments() }, weighted())
        presets.addView(actionButton("Czarno-białe") {
            monochrome = !monochrome
            updatePreview()
        }, weighted())
        page.addView(presets, matchWrap())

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
            setOnClickListener { action() }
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
                android.graphics.ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.isMutableRequired = false
                }
            } else {
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }
            if (bitmap == null) {
                toast("Nie udało się odczytać zdjęcia.")
                return
            }
            original = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            resetAdjustments()
            status.text = "Zdjęcie wczytane: ${bitmap.width} × ${bitmap.height}px"
        } catch (e: Exception) {
            toast("Błąd wczytywania zdjęcia: ${e.localizedMessage ?: "nieznany błąd"}")
        }
    }

    private fun resetAdjustments() {
        brightness = 100
        contrast = 100
        saturation = 100
        monochrome = false
        updatePreview()
        status.text = if (original == null) "Najpierw wybierz zdjęcie." else "Ustawienia przywrócone."
    }

    private fun colorFilter(): ColorMatrixColorFilter {
        val saturationMatrix = ColorMatrix().apply { setSaturation(if (monochrome) 0f else saturation / 100f) }
        val scale = contrast / 100f
        val offset = (brightness - 100) * 1.15f
        val contrastMatrix = ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, offset,
            0f, scale, 0f, 0f, offset,
            0f, 0f, scale, 0f, offset,
            0f, 0f, 0f, 1f, 0f
        ))
        saturationMatrix.postConcat(contrastMatrix)
        return ColorMatrixColorFilter(saturationMatrix)
    }

    private fun updatePreview() {
        preview.colorFilter = colorFilter()
        if (original != null) preview.setImageBitmap(original)
    }

    private fun renderEdited(): Bitmap? {
        val source = original ?: return null
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(output)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { colorFilter = colorFilter() }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }

    private fun saveImage() {
        val bitmap = try { renderEdited() } catch (e: Exception) {
            toast("Nie udało się przygotować zdjęcia.")
            null
        } ?: run {
            toast("Najpierw wybierz zdjęcie.")
            return
        }
        var stream: OutputStream? = null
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
