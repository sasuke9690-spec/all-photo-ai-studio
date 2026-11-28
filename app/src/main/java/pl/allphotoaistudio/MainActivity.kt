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
        root.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = 10 })
        status = TextView(this).apply {
            text = "Wybierz zdjęcie, aby rozpocząć."
            setTextColor(Color.LTGRAY); gravity = Gravity.CENTER
        }
        root.addView(status, wrap())
        addButton(root, "Wybierz zdjęcie") { pickImage() }
        addButton(root, "Jasność, kontrast i nasycenie") { adjustments() }
        addButton(root, "Filtry: oryginał, czarno-biały, sepia, negatyw") { filters() }
        addButton(root, "Obróć zdjęcie o 90°") { rotateImage() }
        addButton(root, "Cofnij wszystkie zmiany") { resetImage() }
        addButton(root, "Zapisz w Galerii") { saveImage() }
        addButton(root, "Udostępnij zdjęcie") { shareImage() }
        addButton(root, "Funkcje AI") { aiInfo() }
        root.addView(TextView(this).apply {
            text = "Edycja podstawowa działa offline. Oryginał pozostaje bez zmian. Funkcje generatywnej AI wymagają bezpiecznego połączenia z usługą AI."
            textSize = 12f; setTextColor(0xFFADB8CA.toInt()); setPadding(2, 12, 2, 4)
        }, wrap())
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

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
            val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                ?: throw IllegalStateException("Nie można odczytać zdjęcia")
            original = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            resetSettings()
            render()
            status.text = "Wczytano zdjęcie: ${bitmap.width} × ${bitmap.height}"
        } catch (e: Exception) { toast("Błąd otwierania: ${e.message}") }
    }

    private fun resetSettings() {
        brightness = 0f; contrast = 1f; saturation = 1f; rotation = 0f; filter = 0
    }

    private fun render() {
        val source = original ?: return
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
        val filtered = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        Canvas(filtered).drawBitmap(source, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        })
        val result = if (rotation != 0f) {
            Bitmap.createBitmap(filtered, 0, 0, filtered.width, filtered.height,
                Matrix().apply { postRotate(rotation) }, true).also { filtered.recycle() }
        } else filtered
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
        addSlider("Jasność", -100, 100, brightness.toInt()) { brightness = it.toFloat() }
        addSlider("Kontrast", 50, 200, (contrast * 100).toInt()) { contrast = it / 100f }
        addSlider("Nasycenie", 0, 200, (saturation * 100).toInt()) { saturation = it / 100f }
        AlertDialog.Builder(this).setTitle("Dostosuj zdjęcie").setView(box)
            .setPositiveButton("Gotowe", null)
            .setNegativeButton("Resetuj") { _, _ -> resetImage() }.show()
    }

    private fun filters() {
        if (original == null) return toast("Najpierw wybierz zdjęcie")
        val choices = arrayOf("Oryginał", "Czarno-biały", "Sepia", "Negatyw")
        AlertDialog.Builder(this).setTitle("Filtry").setItems(choices) { _, which ->
            filter = which; render(); status.text = "Filtr: ${choices[which]}"
        }.show()
    }

    private fun rotateImage() {
        if (original == null) return toast("Najpierw wybierz zdjęcie")
        rotation = (rotation + 90f) % 360f; render()
    }

    private fun resetImage() {
        if (original == null) return toast("Najpierw wybierz zdjęcie")
        resetSettings(); render(); status.text = "Przywrócono oryginalny wygląd."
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

    private fun aiInfo() {
        AlertDialog.Builder(this).setTitle("Moduł AI")
            .setMessage("Generowanie obrazu, inteligentny retusz, usuwanie obiektów i zmiana tła wymagają połączenia z dostawcą modeli AI przez bezpieczny serwer. Klucza API nie wolno umieszczać w aplikacji ani publicznym repozytorium. Obecna wersja zawiera działające narzędzia edycji offline; moduł generatywny wymaga konfiguracji usługi.")
            .setPositiveButton("OK", null).show()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
