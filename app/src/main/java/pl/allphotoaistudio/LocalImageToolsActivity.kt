package pl.allphotoaistudio

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.*
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Local MediaPipe semantic segmentation. Classes: background, hair, body-skin, face-skin, clothes, accessories. */
class LocalImageToolsActivity : Activity() {
    private val pickCode = 9410
    private val modelUrl = "https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/latest/selfie_multiclass_256x256.tflite"
    private val modelHash = "c6748b1253a99067ef71f7e26ca71096cd449baefa8f101900ea23016507e0e0"
    private val modeNames = arrayOf("Wytnij osobę — przezroczyste PNG", "Wyodrębnij ubrania", "Wyodrębnij włosy", "Wyodrębnij skórę ciała", "Zmień tło na jednolity kolor")
    private val colors = intArrayOf(Color.WHITE, Color.BLACK, Color.rgb(35,91,160), Color.rgb(35,145,105), Color.rgb(218,112,147), Color.rgb(235,190,125))
    private var source: Bitmap? = null
    private var output: Bitmap? = null
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private lateinit var modes: Spinner
    private lateinit var bg: Spinner
    private lateinit var run: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16,16,16,16); setBackgroundColor(0xFF10141D.toInt()) }
        root.addView(TextView(this).apply { text="LOKALNE AI — MASKI I WYODRĘBNIANIE"; textSize=20f; setTextColor(Color.WHITE) }, wrap())
        root.addView(TextView(this).apply { text="Zdjęcie jest analizowane na telefonie i nie jest wysyłane do serwera. Przy pierwszym uruchomieniu pobierany jest model 16,4 MB; później działa offline."; setTextColor(0xFFCDD4E0.toInt()); setPadding(0,8,0,10) }, wrap())
        preview = ImageView(this).apply { scaleType=ImageView.ScaleType.FIT_CENTER; setBackgroundColor(0xFF293344.toInt()); contentDescription="Podgląd zdjęcia" }
        root.addView(preview, LinearLayout.LayoutParams(-1, dp(320)))
        status = TextView(this).apply { text="Wybierz zdjęcie."; setTextColor(Color.LTGRAY); setPadding(0,8,0,8) }
        root.addView(status, wrap())
        root.addView(Button(this).apply { text="Wybierz zdjęcie"; isAllCaps=false; setOnClickListener { choose() } }, wrap())
        modes = Spinner(this).apply { adapter=ArrayAdapter(this@LocalImageToolsActivity, android.R.layout.simple_spinner_dropdown_item, modeNames) }
        root.addView(TextView(this).apply { text="Co wyodrębnić?"; setTextColor(Color.WHITE) }, wrap()); root.addView(modes, wrap())
        bg = Spinner(this).apply { adapter=ArrayAdapter(this@LocalImageToolsActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("Białe","Czarne","Niebieskie","Zielone","Różowe","Piaskowe")) }
        root.addView(TextView(this).apply { text="Kolor nowego tła"; setTextColor(Color.WHITE) }, wrap()); root.addView(bg, wrap())
        run = Button(this).apply { text="Wykonaj lokalną segmentację"; isAllCaps=false; setOnClickListener { process() } }
        root.addView(run, wrap())
        root.addView(Button(this).apply { text="Zapisz wynik w Galerii"; isAllCaps=false; setOnClickListener { save() } }, wrap())
        root.addView(TextView(this).apply { text="Uwaga: ten moduł rozpoznaje i wycina istniejące elementy. Nie generuje jeszcze nowych ubrań, nie zmienia kształtu sylwetki i nie tworzy realistycznych scen w tle — do tego potrzebny jest osobny silnik generatywny."; setTextColor(0xFFFFCC80.toInt()); setPadding(0,12,0,0) }, wrap())
        setContentView(ScrollView(this).apply { isFillViewport=true; addView(root) })
    }

    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun wrap()=LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun choose() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="image/*"; addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) }, pickCode)
    }

    @Deprecated("Compatibility")
    override fun onActivityResult(requestCode:Int, resultCode:Int, data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode!=pickCode || resultCode!=RESULT_OK) return
        val uri=data?.data ?: return
        try {
            try { contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_:Exception) {}
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) } ?: error("Nie można odczytać zdjęcia")
            var sample=1
            while(maxOf(bounds.outWidth/sample,bounds.outHeight/sample)>1800) sample*=2
            val bitmap=contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=sample; inPreferredConfig=Bitmap.Config.ARGB_8888 }) } ?: error("Nie można zdekodować zdjęcia")
            source?.takeIf{!it.isRecycled}?.recycle(); output?.takeIf{!it.isRecycled}?.recycle()
            source=bitmap; output=null; preview.setImageBitmap(bitmap); status.text="Wczytano ${bitmap.width} × ${bitmap.height}."
        } catch(e:Exception) { toast("Błąd zdjęcia: ${e.message}") }
    }

    private fun process() {
        val bitmap=source ?: return toast("Najpierw wybierz zdjęcie")
        run.isEnabled=false; status.text="Sprawdzam model i analizuję zdjęcie lokalnie…"
        Thread {
            try {
                val model=ensureModel()
                val options=ImageSegmenter.ImageSegmenterOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath(model.absolutePath).build())
                    .setRunningMode(RunningMode.IMAGE).setOutputCategoryMask(true).setOutputConfidenceMasks(false).build()
                val segmenter=ImageSegmenter.createFromOptions(this,options)
                val result=try {
                    val segmented=segmenter.segment(BitmapImageBuilder(bitmap).build())
                    val maskImage=segmented.categoryMask().orElse(null) ?: error("Model nie zwrócił maski")
                    val mask=ByteBufferExtractor.extract(maskImage)
                    val mw=maskImage.width; val mh=maskImage.height
                    val selected=modes.selectedItemPosition; val bgColor=colors[bg.selectedItemPosition]
                    val pixels=IntArray(bitmap.width*bitmap.height)
                    for(y in 0 until bitmap.height) {
                        val my=(y.toLong()*mh/bitmap.height).toInt().coerceIn(0,mh-1)
                        for(x in 0 until bitmap.width) {
                            val mx=(x.toLong()*mw/bitmap.width).toInt().coerceIn(0,mw-1)
                            val category=mask.get(my*mw+mx).toInt() and 0xFF
                            val original=bitmap.getPixel(x,y)
                            pixels[y*bitmap.width+x]=when(selected) {
                                0 -> if(category==0) Color.TRANSPARENT else original
                                1 -> if(category==4) original else Color.TRANSPARENT
                                2 -> if(category==1) original else Color.TRANSPARENT
                                3 -> if(category==2) original else Color.TRANSPARENT
                                4 -> if(category==0) bgColor else original
                                else -> original
                            }
                        }
                    }
                    Bitmap.createBitmap(pixels,bitmap.width,bitmap.height,Bitmap.Config.ARGB_8888)
                } finally { segmenter.close() }
                runOnUiThread { output?.takeIf{!it.isRecycled}?.recycle(); output=result; preview.setImageBitmap(result); status.text="Gotowe. Wynik obliczono na urządzeniu."; run.isEnabled=true }
            } catch(e:Exception) { runOnUiThread { status.text="Błąd segmentacji: ${e.message}"; run.isEnabled=true } }
        }.start()
    }

    private fun ensureModel():File {
        val dir=File(filesDir,"models").apply{mkdirs()}
        val target=File(dir,"selfie_multiclass_256x256.tflite")
        if(target.exists() && sha(target)==modelHash) return target
        target.delete()
        val conn=(URL(modelUrl).openConnection() as HttpURLConnection).apply { connectTimeout=20000; readTimeout=120000; instanceFollowRedirects=true }
        try {
            conn.connect()
            if(conn.responseCode !in 200..299) error("Pobieranie modelu: HTTP ${conn.responseCode}")
            val temp=File(dir,"segmenter.download")
            conn.inputStream.use { input -> FileOutputStream(temp).use { input.copyTo(it) } }
            if(sha(temp)!=modelHash) { temp.delete(); error("Suma kontrolna modelu nie pasuje — plik odrzucono.") }
            if(!temp.renameTo(target)) { temp.copyTo(target,true); temp.delete() }
        } finally { conn.disconnect() }
        return target
    }

    private fun sha(file:File):String {
        val digest=MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val buffer=ByteArray(65536); while(true) { val n=input.read(buffer); if(n<0) break; digest.update(buffer,0,n) } }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun save() {
        val bitmap=output ?: return toast("Najpierw wykonaj segmentację")
        try {
            val values=ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME,"ALL-LOCAL-AI-${System.currentTimeMillis()}.png"); put(MediaStore.Images.Media.MIME_TYPE,"image/png"); put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/ALL Photo AI Studio") }
            val uri=contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values) ?: error("Nie można utworzyć pliku")
            contentResolver.openOutputStream(uri)?.use { if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) error("Błąd kodowania PNG") } ?: error("Nie można zapisać pliku")
            status.text="Zapisano PNG w Galerii."; toast("Zapisano wynik")
        } catch(e:Exception) { toast("Błąd zapisu: ${e.message}") }
    }

    override fun onDestroy() {
        preview.setImageDrawable(null)
        source?.takeIf{!it.isRecycled}?.recycle(); output?.takeIf{!it.isRecycled}?.recycle()
        source=null; output=null; super.onDestroy()
    }
    private fun toast(message:String)=Toast.makeText(this,message,Toast.LENGTH_LONG).show()
}
