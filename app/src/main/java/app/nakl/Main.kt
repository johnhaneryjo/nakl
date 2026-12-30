package app.nakl
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.*
import android.webkit.MimeTypeMap
import android.widget.*
import androidx.core.content.FileProvider
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.File
import java.net.URL
import java.util.concurrent.Executors

class Main : Activity() {
  private val root = "/storage/emulated/0"
  private var dir = root
  private var clip: String? = null
  private var move = false
  private var remote: IShell? = null
  private var names = listOf<String>()
  private lateinit var list: ListView
  private lateinit var path: TextView
  private val io = Executors.newSingleThreadExecutor()
  private val conn = object : ServiceConnection {
    override fun onServiceConnected(n: ComponentName, b: IBinder) { remote = IShell.Stub.asInterface(b); toast("Shizuku متوصل"); load() }
    override fun onServiceDisconnected(n: ComponentName) { remote = null }
  }

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val bar = LinearLayout(this)
    fun button(t: String, f: () -> Unit) = bar.addView(Button(this).apply { text = t; setOnClickListener { f() } })
    button("Shizuku", ::connect); button("لصق", ::paste); button("صور ← PDF", ::imagesPdf)
    button("نص ← PDF", ::textPdf); button("تحديث", ::update)
    path = TextView(this).apply { setPadding(24, 8, 24, 8) }
    list = ListView(this)
    setContentView(LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      addView(HorizontalScrollView(context).apply { addView(bar) }); addView(path); addView(list)
    })
    list.setOnItemClickListener { _, _, i, _ ->
      val n = names[i]
      if (n.endsWith("/")) { dir = "$dir/${n.dropLast(1)}"; load() } else send("$dir/$n", Intent.ACTION_VIEW)
    }
    list.setOnItemLongClickListener { _, _, i, _ -> menu("$dir/${names[i].removeSuffix("/")}"); true }
    if (!Environment.isExternalStorageManager())
      startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
  }

  override fun onResume() { super.onResume(); load() }
  @Deprecated("back") override fun onBackPressed() {
    if (dir == root) finish() else { dir = File(dir).parent!!; load() }
  }

  private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
  private fun sh(vararg c: String) = remote?.run(arrayOf(*c)) ?: shell(c)
  private fun bg(work: () -> String, done: (String) -> Unit) = io.execute {
    val r = try { work() } catch (e: Throwable) { "ERR:${e.message}" }
    runOnUiThread { if (r.startsWith("ERR:")) toast(r) else done(r) }
  }

  private fun load() {
    val d = dir
    path.text = d
    names = emptyList(); list.adapter = null
    bg({ sh("ls", "-1Ap", d) }) { out ->
      if (d != dir) return@bg
      names = out.lines().filter { it.isNotEmpty() }.sortedWith(compareBy({ !it.endsWith("/") }, { it.lowercase() }))
      list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, names)
    }
  }

  private fun connect() {
    if (!Shizuku.pingBinder()) { toast("شغّل تطبيق Shizuku الأول"); return }
    if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
      Shizuku.requestPermission(1); toast("وافق وبعدين دوس تاني"); return
    }
    Shizuku.bindUserService(Shizuku.UserServiceArgs(ComponentName(packageName, ShellService::class.java.name))
      .processNameSuffix("shell").version(BuildConfig.VERSION_CODE), conn)
  }

  private fun menu(f: String) {
    AlertDialog.Builder(this).setTitle(File(f).name).setItems(arrayOf("نسخ", "قص", "مشاركة", "مسح")) { _, i ->
      when (i) {
        0, 1 -> { clip = f; move = i == 1 }
        2 -> send(f, Intent.ACTION_SEND)
        else -> AlertDialog.Builder(this).setMessage("تمسح ${File(f).name} نهائي؟")
          .setPositiveButton("امسح") { _, _ -> bg({ sh("rm", "-rf", f) }) { load() } }
          .setNegativeButton("إلغاء", null).show()
      }
    }.show()
  }

  private fun paste() {
    val src = clip ?: return run { toast("انسخ حاجة الأول") }
    val to = "$dir/${File(src).name}"
    if ("$dir/".startsWith("$src/")) { toast("مينفعش تلصق الفولدر جوه نفسه"); return }
    val moving = move
    toast("جاري النقل...")
    bg({
      if (!sh("ls", "-d", to).startsWith("ERR:")) "ERR:فيه ملف بنفس الاسم"
      else if (moving) sh("mv", src, to) else sh("cp", "-r", src, to)
    }) { if (moving) clip = null; toast("تم"); load() }
  }

  private fun send(f: String, action: String) {
    try {
      val uri = FileProvider.getUriForFile(this, "$packageName.files", File(f))
      val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(File(f).extension.lowercase()) ?: "*/*"
      val i = Intent(action).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      if (action == Intent.ACTION_SEND) i.setType(type).putExtra(Intent.EXTRA_STREAM, uri) else i.setDataAndType(uri, type)
      startActivity(Intent.createChooser(i, File(f).name))
    } catch (e: Exception) { toast("مش قادر أفتح الملف، انسخه بره الأول") }
  }

  private fun save(doc: PdfDocument): String {
    val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).apply { mkdirs() }
    val f = File(folder, "nakl_${System.currentTimeMillis()}.pdf")
    f.outputStream().use { doc.writeTo(it) }
    doc.close()
    return f.path
  }

  private fun imagesPdf() {
    val d = dir
    bg({
      val files = File(d).listFiles { f -> f.extension.lowercase() in listOf("jpg", "jpeg", "png", "webp") }?.sortedBy { it.name }
      if (files.isNullOrEmpty()) return@bg "ERR:افتح فولدر فيه صور"
      val doc = PdfDocument()
      files.forEachIndexed { i, f ->
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { dec, info, _ ->
          dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
          dec.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 1600))
        }
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
        val s = minOf(595f / bmp.width, 842f / bmp.height)
        val w = bmp.width * s
        val h = bmp.height * s
        page.canvas.drawBitmap(bmp, null, RectF((595 - w) / 2, (842 - h) / 2, (595 + w) / 2, (842 + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        doc.finishPage(page); bmp.recycle()
      }
      save(doc)
    }) { toast("اتحفظ: $it") }
  }

  private fun textPdf() {
    val input = EditText(this).apply { minLines = 6 }
    AlertDialog.Builder(this).setTitle("اكتب النص").setView(input).setPositiveButton("حفظ PDF") { _, _ ->
      val t = input.text.toString()
      bg({
        val l = StaticLayout.Builder.obtain(t, 0, t.length, TextPaint().apply { textSize = 14f; isAntiAlias = true }, 515).build()
        val doc = PdfDocument()
        var line = 0
        var n = 1
        while (line < l.lineCount) {
          val top = l.getLineTop(line)
          var end = line
          while (end < l.lineCount && l.getLineBottom(end) - top <= 762) end++
          val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n++).create())
          page.canvas.translate(40f, 40f - top)
          page.canvas.clipRect(0, top, 515, l.getLineBottom(end - 1))
          l.draw(page.canvas)
          doc.finishPage(page); line = end
        }
        save(doc)
      }) { toast("اتحفظ: $it") }
    }.show()
  }

  private fun update() = bg({ URL("https://api.github.com/repos/${BuildConfig.REPO}/releases/latest").readText() }) {
    val j = JSONObject(it)
    if (j.getString("tag_name").removePrefix("v").toInt() > BuildConfig.VERSION_CODE)
      startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(j.getJSONArray("assets").getJSONObject(0).getString("browser_download_url"))))
    else toast("انت على آخر نسخة")
  }
}
