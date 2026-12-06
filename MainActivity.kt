package ir.anbaryar.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import org.apache.poi.ss.usermodel.DataFormatter
import org.apache.poi.ss.usermodel.WorkbookFactory
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var db: ProductDb
    private lateinit var preview: PreviewView
    private lateinit var result: TextView
    private lateinit var status: TextView
    private var selected: Product? = null
    private var stage = 1
    private val executor = Executors.newSingleThreadExecutor()
    private var lastCode = ""
    private var lastAt = 0L

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else status.text = "برای اسکن زنده باید مجوز دوربین را فعال کنید."
    }
    private val excelPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val rows = mutableListOf<Product>()
            contentResolver.openInputStream(uri).use { input ->
                val wb = WorkbookFactory.create(input)
                val formatter = DataFormatter()
                // Workbook sheet `info`: locate header names, do not rely on fixed column positions.
                val sheet = wb.getSheet("info") ?: wb.getSheet("Info") ?: error("شیت info در فایل پیدا نشد")
                val header = sheet.getRow(sheet.firstRowNum) ?: error("ردیف عنوان ستون‌ها خالی است")
                fun h(cell: org.apache.poi.ss.usermodel.Cell?): String = formatter.formatCellValue(cell).trim().lowercase().replace(" ","").replace("/","")
                val headers = (0..header.lastCellNum).associateBy { h(header.getCell(it)) }
                fun col(vararg names: String): Int = names.firstNotNullOfOrNull { headers[it] } ?: -1
                val codeCol = col("material", "materialcode", "کدکالا")
                val nameCol = col("materialdescription", "description", "شرحکالا", "نامکالا")
                val barcodeCol = col("eanupc", "ean", "upc", "barcode")
                val binCol = col("storagebin", "bin", "محلانبارش")
                if (codeCol < 0 || nameCol < 0 || barcodeCol < 0) error("ستون‌های Material، شرح کالا و EAN/UPC در شیت info شناسایی نشدند")
                for (r in (sheet.firstRowNum + 1)..sheet.lastRowNum) {
                    val row = sheet.getRow(r) ?: continue
                    val material = formatter.formatCellValue(row.getCell(codeCol)).trim()
                    val name = formatter.formatCellValue(row.getCell(nameCol)).trim()
                    val barcode = formatter.formatCellValue(row.getCell(barcodeCol)).trim().replace(" ", "")
                    if (material.isNotBlank() && name.isNotBlank() && barcode.matches(Regex("[0-9]{8,18}"))) {
                        rows += Product(material, name, barcode, "", if(binCol >= 0) formatter.formatCellValue(row.getCell(binCol)).trim() else "")
                    }
                }
                wb.close()
            }
            db.replaceProducts(rows.distinctBy { Triple(it.material,it.barcode,it.warehouse) })
            status.text = "اطلاعات کالا بارگذاری شد: ${rows.size} ردیف بارکد. اکنون اسکن آفلاین آماده است."
        } catch (e: Exception) { status.text = "خطا در ورود اکسل: ${e.message}" }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = ProductDb(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24,24,24,24); layoutParams = ViewGroup.LayoutParams(-1,-1) }
        val title = TextView(this).apply { text = "انبار یار | شمارش آفلاین"; textSize = 23f; gravity = Gravity.CENTER; setPadding(0,8,0,16) }
        val import = Button(this).apply { text = "بارگذاری فایل Excel"; setOnClickListener { excelPicker.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel")) } }
        status = TextView(this).apply { text = "ابتدا فایل اکسل دارای شیت info را وارد کنید."; textSize = 14f; setPadding(0,12,0,12) }
        preview = PreviewView(this).apply { layoutParams = LinearLayout.LayoutParams(-1,0,1f) }
        result = TextView(this).apply { text = "بارکدی اسکن نشده است"; textSize = 18f; setPadding(0,16,0,16) }
        val stages = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("شمارش اول", "شمارش دوم", "شمارش نهایی")); onItemSelectedListener = object: android.widget.AdapterView.OnItemSelectedListener { override fun onNothingSelected(p0: android.widget.AdapterView<*>?) {}; override fun onItemSelected(p0: android.widget.AdapterView<*>?,v: android.view.View?,pos:Int,id:Long){stage=pos+1} } }
        val count = EditText(this).apply { hint = "تعداد شمارش (اعشاری مجاز)"; inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL }
        val save = Button(this).apply { text = "ثبت / ویرایش شمارش"; setOnClickListener { val p=selected; val q=count.text.toString().replace(',', '.').toDoubleOrNull(); if(p==null||q==null) status.text="ابتدا کالا را اسکن و تعداد معتبر وارد کنید." else { db.saveCount(p,stage,q); status.text="شمارش مرحله $stage ذخیره شد." } } }
        root.addView(title); root.addView(import); root.addView(status); root.addView(preview); root.addView(result); root.addView(stages); root.addView(count); root.addView(save)
        setContentView(root)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val previewUseCase = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
            val options = BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E).build()
            val scanner = BarcodeScanning.getClient(options)
            val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(executor) { proxy ->
                val media = proxy.image
                if (media == null) { proxy.close(); return@setAnalyzer }
                val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                scanner.process(image).addOnSuccessListener { codes ->
                    val value = codes.firstOrNull()?.rawValue ?: return@addOnSuccessListener
                    val now = System.currentTimeMillis()
                    if (value == lastCode && now-lastAt < 1800) return@addOnSuccessListener
                    lastCode=value; lastAt=now
                    runOnUiThread { onBarcode(value) }
                }.addOnCompleteListener { proxy.close() }
            }
            try { provider.unbindAll(); provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, previewUseCase, analysis) }
            catch (e: Exception) { status.text = "راه‌اندازی دوربین ناموفق بود: ${e.message}" }
        }, ContextCompat.getMainExecutor(this))
    }
    private fun onBarcode(code: String) {
        val matches = db.findBarcode(code)
        when (matches.size) {
            0 -> { selected=null; result.text="بارکد: $code\nدر شیت info پیدا نشد." }
            1 -> { selected=matches[0]; val p=matches[0]; result.text="بارکد: $code\nکد کالا: ${p.material}\nشرح: ${p.description}" }
            else -> { selected=null; val labels=matches.map { "${it.material} | ${it.description}" }; android.app.AlertDialog.Builder(this).setTitle("این بارکد برای چند کالا ثبت شده است").setItems(labels.toTypedArray()) { _,which -> selected=matches[which]; result.text="${matches[which].material}\n${matches[which].description}" }.setNegativeButton("انصراف",null).show() }
        }
    }
    override fun onDestroy() { super.onDestroy(); executor.shutdown() }
}
