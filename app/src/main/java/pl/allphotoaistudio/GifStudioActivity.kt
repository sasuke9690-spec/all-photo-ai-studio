package pl.allphotoaistudio

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedOutputStream
import java.io.OutputStream

/** Streaming GIF89a encoder: one downscaled frame is held in memory at a time. */
class GifStudioActivity : Activity() {
    private val requestCode = 9201
    private val frames = mutableListOf<Uri>()
    private lateinit var count: TextView
    private lateinit var status: TextView
    private var delayCs = 10

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
            setBackgroundColor(0xFF10141D.toInt())
        }
        root.addView(TextView(this).apply {
            text = "ANIMOWANE GIF STUDIO"
            textSize = 23f
            setTextColor(Color.WHITE)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Wybierz zdjęcia w kolejności animacji. Aplikacja zapisuje animowany GIF bezpośrednio na telefonie. Każda klatka jest zmniejszana do maksymalnie 480 px, aby ograniczyć pamięć."
            textSize = 14f
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 10, 0, 16)
        }, wrap())
        addButton(root, "＋ Wybierz klatki (wiele zdjęć)") { chooseFrames() }
        count = TextView(this).apply {
            text = "Nie wybrano klatek."
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 12, 0, 12)
        }
        root.addView(count, wrap())
        addButton(root, "Ustaw czas każdej klatki") { chooseDelay() }
        addButton(root, "Utwórz i zapisz animowany GIF") { exportGif() }
        addButton(root, "Wyczyść listę") { frames.clear(); updateCount() }
        status = TextView(this).apply {
            text = "GIF zostanie zapisany w folderze Pictures/ALL Photo AI Studio."
            setTextColor(0xFFB7C4D8.toInt())
            setPadding(0, 16, 0, 0)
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

    private fun chooseFrames() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, requestCode)
    }

    @Deprecated("Kept for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != this.requestCode || resultCode != RESULT_OK || data == null) return
        val flags = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                val uri = clip.getItemAt(i).uri
                if (uri !in frames) frames.add(uri)
                try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) {}
            }
        } ?: data.data?.let { uri ->
            if (uri !in frames) frames.add(uri)
            try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) {}
        }
        updateCount()
    }

    private fun updateCount() {
        count.text = "Klatki: ${frames.size} • czas klatki: ${delayCs * 10} ms • pętla nieskończona"
    }

    private fun chooseDelay() {
        val values = arrayOf("50 ms", "100 ms", "150 ms", "200 ms", "300 ms", "500 ms", "750 ms", "1000 ms")
        val delays = intArrayOf(5, 10, 15, 20, 30, 50, 75, 100)
        AlertDialog.Builder(this).setTitle("Czas wyświetlania klatki")
            .setSingleChoiceItems(values, delays.indexOf(delayCs).coerceAtLeast(0)) { dialog, which ->
                delayCs = delays[which]
                updateCount()
                dialog.dismiss()
            }.setNegativeButton("Anuluj", null).show()
    }

    private fun decodeFrame(uri: Uri, width: Int, height: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: error("Nie można odczytać zdjęcia")
        var sample = 1
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 480) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Nie można zdekodować zdjęcia")
        val scale = minOf(width.toFloat() / decoded.width, height.toFloat() / decoded.height)
        val scaled = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== decoded) decoded.recycle()
        val frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(frame).apply {
            drawColor(Color.BLACK)
            drawBitmap(scaled, (width - scaled.width) / 2f, (height - scaled.height) / 2f, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        scaled.recycle()
        return frame
    }

    private fun exportGif() {
        if (frames.isEmpty()) return toast("Najpierw wybierz zdjęcia")
        status.text = "Przygotowywanie GIF…"
        Thread {
            var outputUri: Uri? = null
            try {
                val firstBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(frames.first())?.use { BitmapFactory.decodeStream(it, null, firstBounds) }
                    ?: error("Nie można odczytać pierwszej klatki")
                val ratio = minOf(1f, 480f / maxOf(firstBounds.outWidth, firstBounds.outHeight))
                val width = (firstBounds.outWidth * ratio).toInt().coerceAtLeast(1)
                val height = (firstBounds.outHeight * ratio).toInt().coerceAtLeast(1)

                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "ALL-PHOTO-AI-${System.currentTimeMillis()}.gif")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/gif")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ALL Photo AI Studio")
                }
                outputUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Nie można utworzyć pliku GIF")
                contentResolver.openOutputStream(outputUri!!)?.buffered()?.use { raw ->
                    val encoder = Gif89Encoder(BufferedOutputStream(raw), width, height, delayCs)
                    frames.forEachIndexed { index, uri ->
                        runOnUiThread { status.text = "Kodowanie GIF: ${index + 1}/${frames.size}" }
                        val bitmap = decodeFrame(uri, width, height)
                        try {
                            val pixels = IntArray(width * height)
                            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                            encoder.addFrame(pixels)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                    encoder.finish()
                } ?: error("Nie można zapisać pliku GIF")
                runOnUiThread {
                    status.text = "Gotowe. Animowany GIF zapisano w Galerii."
                    toast("GIF został utworzony")
                }
            } catch (e: Exception) {
                outputUri?.let { contentResolver.delete(it, null, null) }
                runOnUiThread { status.text = "Błąd tworzenia GIF: ${e.message}"; toast("Nie udało się utworzyć GIF") }
            }
        }.start()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}

/** Small GIF89a writer with a fixed 3-3-2 RGB palette and 12-bit LZW dictionary. */
private class Gif89Encoder(
    private val out: OutputStream,
    private val width: Int,
    private val height: Int,
    private val delayCs: Int
) {
    private var finished = false
    private val palette = ByteArray(768)

    init {
        var p = 0
        for (i in 0 until 256) {
            val r = (i shr 5) and 7
            val g = (i shr 2) and 7
            val b = i and 3
            palette[p++] = (r * 255 / 7).toByte()
            palette[p++] = (g * 255 / 7).toByte()
            palette[p++] = (b * 255 / 3).toByte()
        }
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        word(width); word(height)
        out.write(0xF7); out.write(0); out.write(0)
        out.write(palette)
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(3, 1, 0, 0, 0))
    }

    fun addFrame(pixels: IntArray) {
        check(!finished)
        require(pixels.size == width * height)
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 4))
        word(delayCs.coerceIn(1, 65535))
        out.write(0); out.write(0)
        out.write(0x2C); word(0); word(0); word(width); word(height); out.write(0)
        out.write(8)
        val indices = ByteArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            indices[i] = ((((c ushr 16) and 255) shr 5 shl 5) or
                ((((c ushr 8) and 255) shr 5) shl 2) or
                ((c and 255) shr 6)).toByte()
        }
        val compressed = lzw(indices)
        var offset = 0
        while (offset < compressed.size) {
            val n = minOf(255, compressed.size - offset)
            out.write(n)
            out.write(compressed, offset, n)
            offset += n
        }
        out.write(0)
    }

    fun finish() {
        if (finished) return
        out.write(0x3B)
        out.flush()
        finished = true
    }

    private fun lzw(input: ByteArray): ByteArray {
        val clear = 256
        val end = 257
        val dictionary = HashMap<Int, Int>(4096)
        var codeSize = 9
        var nextCode = 258
        val bytes = java.io.ByteArrayOutputStream()
        var bitBuffer = 0
        var bitCount = 0
        fun emit(code: Int) {
            bitBuffer = bitBuffer or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                bytes.write(bitBuffer and 255)
                bitBuffer = bitBuffer ushr 8
                bitCount -= 8
            }
        }
        emit(clear)
        if (input.isNotEmpty()) {
            var prefix = input[0].toInt() and 255
            for (i in 1 until input.size) {
                val value = input[i].toInt() and 255
                val key = (prefix shl 8) or value
                val found = dictionary[key]
                if (found != null) {
                    prefix = found
                } else {
                    emit(prefix)
                    if (nextCode < 4096) {
                        dictionary[key] = nextCode++
                        if (nextCode == (1 shl codeSize) && codeSize < 12) codeSize++
                    } else {
                        emit(clear)
                        dictionary.clear()
                        codeSize = 9
                        nextCode = 258
                    }
                    prefix = value
                }
            }
            emit(prefix)
        }
        emit(end)
        if (bitCount > 0) bytes.write(bitBuffer and 255)
        return bytes.toByteArray()
    }

    private fun word(value: Int) {
        out.write(value and 255)
        out.write((value shr 8) and 255)
    }
}
