package pl.allphotoaistudio

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var preview: ImageView
    private var selectedUri: Uri? = null
    private val pickImage = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 28)
            setBackgroundColor(0xFF10131A.toInt())
        }

        val title = TextView(this).apply {
            text = "ALL PHOTO AI STUDIO"
            textSize = 25f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        }
        page.addView(title, matchWrap())

        val subtitle = TextView(this).apply {
            text = "Mobilne studio edycji zdjęć"
            textSize = 15f
            setTextColor(0xFFB8C2D6.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 22)
        }
        page.addView(subtitle, matchWrap())

        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(0xFF202633.toInt())
            contentDescription = "Podgląd wybranego zdjęcia"
        }
        page.addView(preview, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        page.addView(makeButton("Wybierz zdjęcie") { openPicker() }, matchWrap())
        page.addView(makeButton("Zapisz kopię zdjęcia") { saveCopy() }, matchWrap())

        val info = TextView(this).apply {
            text = "Wersja startowa: wybór zdjęcia i zapis kopii. Moduły AI, maski, warstwy, generowanie i eksport animacji wymagają dalszej implementacji oraz podłączenia modeli AI."
            textSize = 13f
            setTextColor(0xFFB8C2D6.toInt())
            setPadding(0, 18, 0, 0)
        }
        page.addView(info, matchWrap())

        val scroll = ScrollView(this).apply { addView(page) }
        setContentView(scroll)
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun makeButton(label: String, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }

    private fun openPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        startActivityForResult(intent, pickImage)
    }

    @Deprecated("Deprecated by Android; retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickImage && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            selectedUri = uri
            try {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            try {
                val source = ImageDecoder.createSource(contentResolver, uri)
                preview.setImageBitmap(ImageDecoder.decodeBitmap(source))
            } catch (e: Exception) {
                Toast.makeText(this, "Nie udało się otworzyć zdjęcia", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun saveCopy() {
        val uri = selectedUri
        if (uri == null) {
            Toast.makeText(this, "Najpierw wybierz zdjęcie", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val input = contentResolver.openInputStream(uri) ?: throw Exception()
            val name = "ALL_PHOTO_AI_STUDIO_${System.currentTimeMillis()}.jpg"
            val values = android.content.ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ALL Photo AI Studio")
            }
            val outputUri = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ) ?: throw Exception()
            val output = contentResolver.openOutputStream(outputUri) ?: throw Exception()
            input.use { src -> output.use { dst -> src.copyTo(dst) } }
            Toast.makeText(this, "Zapisano kopię w Galerii", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Błąd zapisu zdjęcia", Toast.LENGTH_SHORT).show()
        }
    }
}
