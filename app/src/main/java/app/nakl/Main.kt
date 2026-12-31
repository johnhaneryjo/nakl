package app.nakl

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.IBinder
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import org.json.JSONArray
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.File
import java.net.URL
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Main : AppCompatActivity() {

  private enum class Mode { HOME, LIST }
  private enum class ListKind { BROWSER, RECENT, CATEGORY, SEARCH }

  private val root = "/storage/emulated/0"

  private companion object {
    const val REQ_SHIZUKU = 42
  }

  private var mode = Mode.HOME
  private var kind = ListKind.BROWSER
  private var loc = ""
  private val clipList = ArrayList<String>()
  private var move = false
  private var remote: IShell? = null
  private var action: ActionMode? = null
  private var scanning = false
  private var appCount = 0
  private var scan: ScanResult? = null
  private var archive: ArchiveSource? = null
  private var archiveFile: String? = null
  private var current: List<Entry> = emptyList()

  private lateinit var prefs: SharedPreferences
  private lateinit var homeRefresh: SwipeRefreshLayout
  private lateinit var catGrid: LinearLayout
  private lateinit var sections: LinearLayout
  private lateinit var storageRight: TextView
  private lateinit var storageSub: TextView
  private lateinit var barSegments: LinearLayout
  private lateinit var legend: LinearLayout
  private lateinit var scanOverlay: View
  private lateinit var scanCount: TextView
  private lateinit var itemCount: TextView
  private lateinit var sortLabel: TextView
  private lateinit var shizukuBanner: View
  private lateinit var titleView: TextView
  private lateinit var backIcon: View
  private var sortMode = 0
  private lateinit var listContainer: View
  private lateinit var crumbScroll: HorizontalScrollView
  private lateinit var crumbsBar: LinearLayout
  private lateinit var listRefresh: SwipeRefreshLayout
  private lateinit var list: RecyclerView
  private lateinit var emptyView: View
  private lateinit var emptyText: TextView
  private lateinit var loadingView: View
  private lateinit var bottomNav: BottomNavigationView
  private lateinit var fab: FloatingActionButton
  private lateinit var fileAdapter: FileAdapter

  private val io = Executors.newSingleThreadExecutor()
  private val scanExec = Executors.newSingleThreadExecutor()
  private var accent = 0
  private var wifi: WifiServer? = null

  private val conn = object : ServiceConnection {
    override fun onServiceConnected(n: ComponentName, b: IBinder) {
      remote = IShell.Stub.asInterface(b)
      snack(getString(R.string.shizuku_connected))
      refreshCurrent()
    }

    override fun onServiceDisconnected(n: ComponentName) {
      remote = null
    }
  }

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    setContentView(R.layout.activity_main)
    window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
    prefs = getSharedPreferences("nakl", MODE_PRIVATE)
    loc = prefs.getString("lastLoc", root) ?: root
    if (!File(loc.substringBefore("!/")).exists()) loc = root

    homeRefresh = findViewById(R.id.homeRefresh)
    catGrid = findViewById(R.id.catGrid)
    sections = findViewById(R.id.sections)
    storageRight = findViewById(R.id.storageRight)
    storageSub = findViewById(R.id.storageSub)
    barSegments = findViewById(R.id.barSegments)
    legend = findViewById(R.id.legend)
    scanOverlay = findViewById(R.id.scanOverlay)
    scanCount = findViewById(R.id.scanCount)
    itemCount = findViewById(R.id.itemCount)
    sortLabel = findViewById(R.id.sortLabel)
    titleView = findViewById(R.id.title)
    backIcon = findViewById(R.id.backIcon)
    backIcon.setOnClickListener { if (up()) { buildCrumbs(); loadBrowser() } else showHome() }
    shizukuBanner = findViewById(R.id.shizukuBanner)
    shizukuBanner.setOnClickListener { connect() }
    sortLabel.setOnClickListener { sortMenu(it) }
    findViewById<View>(R.id.scanSkip).setOnClickListener {
      scanOverlay.visibility = View.GONE
      fab.visibility = if (mode == Mode.HOME) View.GONE else View.VISIBLE
    }
    listContainer = findViewById(R.id.listContainer)
    crumbScroll = findViewById(R.id.crumbScroll)
    crumbsBar = findViewById(R.id.breadcrumbs)
    listRefresh = findViewById(R.id.listRefresh)
    emptyView = findViewById(R.id.empty)
    emptyText = findViewById(R.id.emptyText)
    loadingView = findViewById(R.id.loading)
    bottomNav = findViewById(R.id.bottomNav)
    fab = findViewById(R.id.fab)

    fileAdapter = FileAdapter({ open(it) }, { pick(it) }, { n -> onSelectionChanged(n) })
    list = findViewById<RecyclerView>(R.id.list).apply {
      layoutManager = androidx.recyclerview.widget.GridLayoutManager(this@Main, 3)
      adapter = fileAdapter
      itemAnimator = androidx.recyclerview.widget.DefaultItemAnimator()
    }

    findViewById<ImageButton>(R.id.searchIcon).setOnClickListener { search() }
    findViewById<ImageButton>(R.id.shareIcon).setOnClickListener { shareSelection() }
    findViewById<View>(R.id.storageCard).setOnClickListener { showBrowser(root) }
    findViewById<ImageButton>(R.id.overflowIcon).setOnClickListener { overflow(it) }
    findViewById<ImageButton>(R.id.addIcon).setOnClickListener { fabMenu() }
    findViewById<ImageButton>(R.id.browserSearch).setOnClickListener { search() }
    findViewById<ImageButton>(R.id.browserOverflow).setOnClickListener { overflow(it) }
    fab.setOnClickListener { fabMenu() }

    homeRefresh.setOnRefreshListener { startScan(true) }
    listRefresh.setOnRefreshListener { refreshCurrent() }

    bottomNav.setOnItemSelectedListener { item ->
      when (item.itemId) {
        R.id.tab_recent -> showRecent()
        R.id.tab_files -> showHome()
      }
      true
    }

    if (!Environment.isExternalStorageManager()) {
      try {
        startActivity(
          Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:$packageName")
          )
        )
      } catch (t: Throwable) {
        try {
          startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        } catch (ignored: Throwable) {
        }
      }
    }
    bottomNav.menu.findItem(R.id.tab_files)?.isChecked = true
    accent = prefs.getInt("accent", 0)
    applyAccent()
    try {
      Shizuku.addRequestPermissionResultListener(permissionListener)
      Shizuku.addBinderReceivedListenerSticky(binderListener)
    } catch (t: Throwable) {
    }
    ShizukuBoot.fetchBinder(this)
    autoShizuku()
    updateShizukuBanner()
    autoAskShizuku()
    showHome()
  }

  override fun onResume() {
    super.onResume()
    updateShizukuBanner()
    if (mode == Mode.HOME) {
      buildStorageBar()
      updateCounts()
    } else {
      refreshCurrent()
    }
  }

  override fun onDestroy() {
    try {
      Shizuku.removeRequestPermissionResultListener(permissionListener)
      Shizuku.removeBinderReceivedListener(binderListener)
    } catch (t: Throwable) {
    }
    closeArchive()
    wifi?.stop()
    super.onDestroy()
  }

  private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
    if (grantResult == PackageManager.PERMISSION_GRANTED) {
      bind()
      updateShizukuBanner()
    } else {
      snack(getString(R.string.shizuku_allow))
    }
  }

  private val binderListener = Shizuku.OnBinderReceivedListener {
    try {
      if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) bind()
      else autoRequestShizuku()
    } catch (t: Throwable) {
    }
  }

  private val ui = android.os.Handler(android.os.Looper.getMainLooper())
  private var shizukuAskedThisRun = false

  override fun onBackPressed() {
    val a = action
    if (a != null) {
      a.finish()
      return
    }
    if (mode == Mode.HOME) {
      super.onBackPressed()
      return
    }
    when (kind) {
      ListKind.BROWSER -> if (up()) loadBrowser() else showHome()
      else -> showHome()
    }
  }

  // ---------------- screens ----------------

  private fun render() {
    val home = mode == Mode.HOME
    findViewById<View>(R.id.header).visibility = if (home) View.VISIBLE else View.GONE
    titleView.visibility = if (home) View.VISIBLE else View.GONE
    backIcon.visibility = if (home) View.GONE else View.VISIBLE
    homeRefresh.visibility = if (home) View.VISIBLE else View.GONE
    listContainer.visibility = if (home) View.GONE else View.VISIBLE
    fab.visibility = if (home) View.GONE else View.VISIBLE
    if (home) {
      buildStorageBar()
      buildCategoryGrid()
      buildSections()
    }
  }

  private fun selectTab(id: Int) {
    try {
      bottomNav.menu.findItem(id)?.isChecked = true
    } catch (t: Throwable) {
    }
  }

  private fun showHome() {
    selectTab(R.id.tab_files)
    mode = Mode.HOME
    kind = ListKind.BROWSER
    render()
    if (scan == null) loadCachedScan()
    if (scan == null && !scanning) startScan(false)
    updateCounts()
  }

  private fun showBrowser(path: String) {
    loc = path
    kind = ListKind.BROWSER
    mode = Mode.LIST
    prefs.edit().putString("lastLoc", path.substringBefore("!/")).apply()
    render()
    buildCrumbs()
    loadBrowser()
  }

  private fun showRecent() {
    selectTab(R.id.tab_recent)
    kind = ListKind.RECENT
    mode = Mode.LIST
    render()
    crumbLabel(getString(R.string.tab_recent))
    loadRecent()
  }

  private fun showCategory(cat: Cat) {
    kind = ListKind.CATEGORY
    mode = Mode.LIST
    render()
    crumbLabel(getString(cat.labelRes))
    loadCategory(cat)
  }

  private fun showSearch(q: String) {
    kind = ListKind.SEARCH
    mode = Mode.LIST
    render()
    crumbLabel(getString(R.string.search_results) + ": " + q)
    loadSearch(q)
  }

  private fun refreshCurrent() {
    when (kind) {
      ListKind.BROWSER -> if (mode == Mode.LIST) loadBrowser()
      ListKind.RECENT -> if (mode == Mode.LIST) loadRecent()
      ListKind.CATEGORY -> if (mode == Mode.LIST) loadCategory(catShown)
      ListKind.SEARCH -> if (mode == Mode.LIST) loadSearch(queryShown)
    }
  }

  private var catShown: Cat = Cat.PHOTOS
  private var queryShown: String = ""

  // ---------------- breadcrumbs ----------------

  private fun crumbLabel(label: String) {
    crumbsBar.removeAllViews()
    crumbsBar.addView(TextView(this).apply {
      text = label
      textSize = 13f
      setTextColor(getColor(R.color.nakl_blue_light))
      setPadding(10, 12, 10, 12)
    })
  }

  private fun buildCrumbs() {
    val items = ArrayList<Pair<String, String>>()
    val l = loc
    val idx = l.indexOf("!/")
    if (idx >= 0) {
      val ap = l.substring(0, idx)
      items.add(File(ap).name to "$ap!/")
      var acc = ""
      for (seg in l.substring(idx + 2).split('/')) {
        if (seg.isEmpty()) continue
        acc = if (acc.isEmpty()) seg else "$acc/$seg"
        items.add(seg to "$ap!/$acc")
      }
    } else {
      val rel = l.removePrefix(root).trim('/')
      items.add(getString(R.string.all_files) to root)
      var acc = root
      for (seg in rel.split('/')) {
        if (seg.isEmpty()) continue
        acc = "$acc/$seg"
        items.add(seg to acc)
      }
    }
    crumbsBar.removeAllViews()
    items.forEachIndexed { i, pair ->
      if (i > 0) crumbsBar.addView(TextView(this).apply {
        text = "\u203A"
        textSize = 15f
        setTextColor(getColor(R.color.crumb_sep))
        setPadding(3, 0, 3, 0)
      })
      val last = i == items.size - 1
      crumbsBar.addView(TextView(this).apply {
        text = pair.first
        textSize = 14f
        setTextColor(getColor(if (last) R.color.text_primary else R.color.crumb_text))
        setTypeface(typeface, if (last) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        setPadding(6, 12, 6, 12)
        if (!last) setOnClickListener { showBrowser(pair.second) }
      })
    }
    crumbScroll.post { crumbScroll.fullScroll(View.FOCUS_LEFT) }
  }

  // ---------------- loading ----------------

  private fun submit(items: List<Entry>, emptyRes: Int) {
    val up = items.firstOrNull { it.isUp }
    val rest = items.filter { !it.isUp }
    val sorted = when (sortMode) {
      1 -> rest.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
      2 -> rest.sortedWith(compareBy({ !it.isDir }, { -it.size }))
      else -> rest.sortedWith(compareBy({ !it.isDir }, { -it.modified }))
    }
    val all = if (up != null) listOf(up) + sorted else sorted
    current = all
    fileAdapter.submit(all)
    itemCount.text = getString(R.string.items_count_dir, rest.size)
    emptyText.setText(emptyRes)
    emptyView.visibility = if (rest.isEmpty()) View.VISIBLE else View.GONE
  }

  private fun sortMenu(anchor: View) {
    val popup = PopupMenu(this, anchor)
    popup.menu.add(0, 0, 0, getString(R.string.sort_date))
    popup.menu.add(0, 1, 1, getString(R.string.sort_name))
    popup.menu.add(0, 2, 2, getString(R.string.sort_size))
    popup.setOnMenuItemClickListener { item ->
      sortMode = item.itemId
      sortLabel.text = when (sortMode) {
        1 -> getString(R.string.sort_name)
        2 -> getString(R.string.sort_size)
        else -> getString(R.string.sort_date)
      }
      submit(current, R.string.empty_folder)
      true
    }
    popup.show()
  }

  private fun loadBrowser() {
    val d = loc
    loadingView.visibility = View.VISIBLE
    emptyView.visibility = View.GONE
    io.execute {
      var result: List<Entry>? = null
      var err: String? = null
      try {
        result = listLocation(d)
      } catch (t: Throwable) {
        err = t.message ?: t.toString()
      }
      val done = result
      runOnUiThread {
        if (mode != Mode.LIST || kind != ListKind.BROWSER || loc != d) return@runOnUiThread
        loadingView.visibility = View.GONE
        listRefresh.isRefreshing = false
        if (done != null) {
          submit(done, R.string.empty_folder)
        } else {
          val denied = (err ?: "").contains("Permission denied", ignoreCase = true) ||
            (err ?: "").contains("EACCES", ignoreCase = true)
          submit(emptyList(), if (denied) R.string.no_access else R.string.empty_folder)
          if (denied && remote == null) {
            val bar = Snackbar.make(findViewById(R.id.root), getString(R.string.shizuku_needed), Snackbar.LENGTH_INDEFINITE)
            bar.setBackgroundTint(getColor(R.color.card_bg))
            bar.setTextColor(getColor(R.color.text_primary))
            bar.setActionTextColor(getColor(R.color.nakl_blue_light))
            bar.setAction(getString(R.string.shizuku_request)) { connect() }
            bar.show()
          } else {
            snack(getString(R.string.err_read, err ?: ""))
          }
        }
      }
    }
  }

  private fun listLocation(l: String): List<Entry> {
    val idx = l.indexOf("!/")
    return if (idx < 0) listFs(l) else listArchive(l.substring(0, idx), l.substring(idx + 2))
  }

  /** Android/data and Android/obb are closed to apps on Android 11+; only the shell can read them. */
  private fun restrictedPath(path: String): Boolean {
    val p = path.replace("//", "/")
    return p.contains("/Android/data") || p.contains("/Android/obb")
  }

  private fun listFs(path: String): List<Entry> {
    val showHidden = prefs.getBoolean("hidden", false)
    val dirFile = File(path)
    val kids = if (restrictedPath(path)) null else dirFile.listFiles()
    val out = ArrayList<Entry>()
    if (kids != null) {
      for (f in kids) {
        if (!showHidden && f.name.startsWith(".")) continue
        val isDir = try {
          f.isDirectory
        } catch (t: Throwable) {
          false
        }
        out.add(
          Entry(
            f.name, isDir,
            if (isDir) 0L else f.length(),
            f.lastModified(), f.absolutePath,
            if (isDir) (try {
              f.list()?.size ?: -1
            } catch (t: Throwable) {
              -1
            }) else -1
          )
        )
      }
    } else {
      // No plain listing: go through the Shizuku shell. Without it, say so plainly
      // instead of showing an empty folder.
      if (remote == null) throw java.io.IOException("Permission denied: $path")
      val res = sh("ls", "-1Ap", path)
      if (res.startsWith("ERR:")) throw java.io.IOException(res.removePrefix("ERR:").trim())
      for (line in res.lines()) {
        if (line.isBlank()) continue
        if (!showHidden && line.startsWith(".")) continue
        val isDir = line.endsWith("/")
        val name = line.removeSuffix("/")
        out.add(Entry(name, isDir, 0L, 0L, "$path/$name"))
      }
    }
    out.sortWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
    if (path != root && !path.contains("!/")) {
      val parent = archiveParent(path) ?: File(path).parent
      if (parent != null) {
        out.add(0, Entry("..", true, 0L, 0L, parent, isUp = true))
      }
    } else if (path != root) {
      out.add(0, Entry("..", true, 0L, 0L, archiveParent(path) ?: root, isUp = true))
    }
    return out
  }

  private fun listArchive(ap: String, inner: String): List<Entry> {
    val src = ensureArchive(ap)
    val prefix = if (inner.isEmpty()) "" else inner.trim('/') + "/"
    val map = LinkedHashMap<String, Entry>()
    for (e in src.entries()) {
      if (!e.path.startsWith(prefix)) continue
      val rest = e.path.substring(prefix.length)
      if (rest.isEmpty()) continue
      val slash = rest.indexOf('/')
      if (slash < 0) {
        if (e.isDir) {
          if (!map.containsKey(e.path)) {
            map[e.path] = Entry(rest, true, 0L, e.modified, "$ap!/${e.path}", children = 0)
          }
        } else {
          map[e.path] = Entry(rest, false, e.size, e.modified, "$ap!/${e.path}")
        }
      } else {
        val name = rest.substring(0, slash)
        val dp = prefix + name
        val cur = map[dp]
        map[dp] = if (cur == null) {
          Entry(name, true, 0L, 0L, "$ap!/$dp", children = 1)
        } else {
          cur.copy(children = if (cur.children < 0) 1 else cur.children + 1)
        }
      }
    }
    val out = ArrayList(map.values)
    out.sortWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
    out.add(0, Entry("..", true, 0L, 0L, archiveParent("$ap!/$inner") ?: "$ap!/", isUp = true))
    return out
  }

  private fun archiveParent(l: String): String? {
    val idx = l.indexOf("!/")
    if (idx < 0) return File(l).parent
    val ap = l.substring(0, idx)
    val inner = l.substring(idx + 2).trim('/')
    if (inner.isEmpty()) return ap
    val cut = inner.lastIndexOf('/')
    return if (cut < 0) "$ap!/" else "$ap!/${inner.substring(0, cut)}"
  }

  private fun up(): Boolean {
    val l = loc
    val idx = l.indexOf("!/")
    if (idx >= 0) {
      val parent = archiveParent(l) ?: return false
      if (parent == l) return false
      loc = parent
      return true
    }
    if (l == root) return false
    val p = File(l).parent ?: return false
    if (!p.startsWith(root) && p != root) return false
    loc = p
    return true
  }

  private fun loadRecent() {
    loadingView.visibility = View.VISIBLE
    emptyView.visibility = View.GONE
    io.execute {
      val items = queryRecent()
      runOnUiThread {
        if (mode != Mode.LIST || kind != ListKind.RECENT) return@runOnUiThread
        loadingView.visibility = View.GONE
        listRefresh.isRefreshing = false
        submit(items, R.string.recent_empty)
      }
    }
  }

  private fun queryRecent(): List<Entry> {
    val out = ArrayList<Entry>()
    try {
      val uri = MediaStore.Files.getContentUri("external")
      val proj = arrayOf(
        MediaStore.MediaColumns.DATA,
        MediaStore.MediaColumns.DATE_MODIFIED
      )
      contentResolver.query(
        uri, proj, null, null,
        MediaStore.MediaColumns.DATE_MODIFIED + " DESC"
      )?.use { c ->
        val iData = c.getColumnIndex(MediaStore.MediaColumns.DATA)
        while (c.moveToNext() && out.size < 200) {
          val path = try {
            c.getString(iData)
          } catch (t: Throwable) {
            null
          } ?: continue
          val f = File(path)
          if (!f.isFile) continue
          out.add(Entry(f.name, false, f.length(), f.lastModified(), f.absolutePath))
        }
      }
    } catch (t: Throwable) {
    }
    if (out.isEmpty()) {
      val dirs = listOf("DCIM", "Download", "Documents", "Pictures", "Movies", "Music", "WhatsApp")
      val cutoff = System.currentTimeMillis() - 1000L * 60 * 60 * 24 * 60
      for (d in dirs) {
        val f = File(root, d)
        val kids = f.listFiles() ?: continue
        for (k in kids) {
          if (k.isFile && k.lastModified() > cutoff) {
            out.add(Entry(k.name, false, k.length(), k.lastModified(), k.absolutePath))
          }
        }
      }
      out.sortByDescending { it.modified }
    }
    return out.take(200)
  }

  private fun loadCategory(cat: Cat) {
    catShown = cat
    if (cat == Cat.APPS) {
      showInstalledApps()
      showHome()
      return
    }
    val s = scan
    if (s == null) {
      snack(getString(R.string.scan_wait))
      startScan(true)
      return
    }
    loadingView.visibility = View.VISIBLE
    emptyView.visibility = View.GONE
    io.execute {
      val paths = s.paths[cat] ?: emptyList<String>()
      val items = ArrayList<Entry>()
      for (p in paths) {
        val f = File(p)
        if (!f.exists()) continue
        items.add(Entry(f.name, false, f.length(), f.lastModified(), p))
      }
      items.sortByDescending { it.modified }
      runOnUiThread {
        if (mode != Mode.LIST || kind != ListKind.CATEGORY || catShown != cat) return@runOnUiThread
        loadingView.visibility = View.GONE
        listRefresh.isRefreshing = false
        submit(items, R.string.cat_empty)
      }
    }
  }

  private fun loadSearch(q: String) {
    queryShown = q
    loadingView.visibility = View.VISIBLE
    emptyView.visibility = View.GONE
    io.execute {
      val items = try {
        Scanner.search(root, q, 300)
      } catch (t: Throwable) {
        emptyList<Entry>()
      }
      runOnUiThread {
        if (mode != Mode.LIST || kind != ListKind.SEARCH || queryShown != q) return@runOnUiThread
        loadingView.visibility = View.GONE
        listRefresh.isRefreshing = false
        submit(items, R.string.search_empty)
      }
    }
  }

  private fun search() {
    val input = EditText(this).apply {
      hint = getString(R.string.search_hint)
      setSingleLine()
    }
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.search_hint)
      .setView(input)
      .setPositiveButton(R.string.ok) { _, _ ->
        val q = input.text.toString().trim()
        if (q.isNotEmpty()) showSearch(q)
      }
      .setNegativeButton(R.string.cancel, null)
      .show()
  }

  private fun showInstalledApps() {
    io.execute {
      val names = ArrayList<String>()
      try {
        val pm = packageManager
        for (ai in pm.getInstalledApplications(0)) {
          names.add(pm.getApplicationLabel(ai).toString())
        }
      } catch (t: Throwable) {
      }
      names.sort()
      runOnUiThread {
        MaterialAlertDialogBuilder(this)
          .setTitle(getString(R.string.cat_apps) + " (" + names.size + ")")
          .setItems(names.toTypedArray()) { _, _ -> }
          .setPositiveButton(R.string.ok, null)
          .show()
      }
    }
  }

  // ---------------- item actions ----------------

  private fun open(e: Entry) {
    if (e.isUp) {
      if (up()) {
        buildCrumbs()
        loadBrowser()
      } else {
        showHome()
      }
      return
    }
    if (e.isDir) {
      showBrowser(e.path)
      return
    }
    if (e.path.contains("!/")) {
      openArchiveEntry(e)
      return
    }
    if (isArchiveName(e.name)) {
      showBrowser(e.path)
      return
    }
    send(e.path, Intent.ACTION_VIEW)
  }

  private fun openArchiveEntry(e: Entry) {
    val src = archive ?: return
    val ap = archiveFile ?: return
    val inner = e.path.substringAfter("!/")
    snack(getString(R.string.extracting))
    io.execute {
      var err: String? = null
      var out: File? = null
      try {
        val dir = File(cacheDir, "open")
        dir.mkdirs()
        val target = File(dir, File(inner).name)
        src.extract(inner, target)
        out = target
      } catch (t: Throwable) {
        err = t.message ?: t.toString()
      }
      val f = out
      runOnUiThread {
        if (f != null) send(f.absolutePath, Intent.ACTION_VIEW) else snack(getString(R.string.extract_fail, err ?: ""))
      }
    }
  }

  private fun pick(e: Entry) {
    if (e.isUp) return
    fileAdapter.startSelection(e)
    if (action == null) startSelectionMode()
  }

  private fun onSelectionChanged(count: Int) {
    val a = action
    if (count == 0) {
      a?.finish()
      return
    }
    a?.setTitle(getString(R.string.select_count, count))
    a?.invalidate()
  }

  private fun startSelectionMode() {
    action = startSupportActionMode(object : ActionMode.Callback {
      override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
        mode.menuInflater.inflate(R.menu.menu_context, menu)
        val inArchive = loc.contains("!/")
        menu.findItem(R.id.act_extract).isVisible = inArchive
        menu.findItem(R.id.act_copy).isVisible = !inArchive
        menu.findItem(R.id.act_cut).isVisible = !inArchive
        menu.findItem(R.id.act_rename).isVisible = !inArchive
        menu.findItem(R.id.act_compress).isVisible = !inArchive
        menu.findItem(R.id.act_share).isVisible = !inArchive
        mode.setTitle(getString(R.string.select_count, fileAdapter.selectedEntries().size))
        return true
      }

      override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

      override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
        val sel = fileAdapter.selectedEntries()
        if (sel.isEmpty()) {
          mode.finish()
          return true
        }
        when (item.itemId) {
          R.id.act_copy -> {
            setClip(sel, false)
            mode.finish()
          }
          R.id.act_cut -> {
            setClip(sel, true)
            mode.finish()
          }
          R.id.act_share -> {
            mode.finish()
            shareEntries(sel)
          }
          R.id.act_delete -> {
            mode.finish()
            confirmDelete(sel)
          }
          R.id.act_rename -> {
            if (sel.size == 1) {
              mode.finish()
              rename(sel[0])
            }
          }
          R.id.act_compress -> {
            mode.finish()
            compress(sel)
          }
          R.id.act_info -> {
            if (sel.size == 1) {
              mode.finish()
              info(sel[0])
            }
          }
          R.id.act_extract -> {
            if (sel.size == 1) {
              mode.finish()
              chooseExtract(sel[0])
            }
          }
          else -> return false
        }
        return true
      }

      override fun onDestroyActionMode(mode: ActionMode) {
        action = null
        fileAdapter.clearSelection()
      }
    })
  }

  private fun setClip(items: List<Entry>, cut: Boolean) {
    clipList.clear()
    for (e in items) if (!e.path.contains("!/")) clipList.add(e.path)
    move = cut
    if (clipList.isEmpty()) {
      snack(getString(R.string.err_generic))
      return
    }
    snack(getString(if (cut) R.string.cut_done else R.string.copy_done))
  }

  private fun paste() {
    if (clipList.isEmpty()) return
    val dest = if (loc.contains("!/")) archiveFile?.let { File(it).parent } ?: root else loc
    val sources = ArrayList(clipList)
    val moving = move
    snack(getString(R.string.working))
    io.execute {
      var failed = 0
      for (src in sources) {
        val to = "$dest/${File(src).name}"
        if ("$dest/".startsWith("$src/") || File(to).exists()) {
          failed++
          continue
        }
        val r = if (moving) sh("mv", src, to) else sh("cp", "-r", src, to)
        if (r.startsWith("ERR:")) failed++
      }
      runOnUiThread {
        if (moving && failed == 0) clipList.clear()
        if (failed == 0) snack(getString(R.string.done)) else snack(getString(R.string.err_exists))
        refreshCurrent()
      }
    }
  }

  private fun newFolder() {
    val dest = if (loc.contains("!/")) archiveFile?.let { File(it).parent } ?: root else loc
    val input = EditText(this).apply {
      hint = getString(R.string.folder_name)
      setSingleLine()
    }
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.new_folder)
      .setView(input)
      .setPositiveButton(R.string.create) { _, _ ->
        val n = input.text.toString().trim()
        if (n.isEmpty()) return@setPositiveButton
        val f = File(dest, n)
        if (f.exists()) {
          snack(getString(R.string.err_exists))
          return@setPositiveButton
        }
        if (f.mkdirs()) {
          snack(getString(R.string.done))
          refreshCurrent()
        } else {
          snack(getString(R.string.err_generic))
        }
      }
      .setNegativeButton(R.string.cancel, null)
      .show()
  }

  private fun rename(e: Entry) {
    val input = EditText(this).apply {
      setText(e.name)
      setSelection(e.name.length)
      setSingleLine()
    }
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.rename)
      .setView(input)
      .setPositiveButton(R.string.ok) { _, _ ->
        val n = input.text.toString().trim()
        if (n.isEmpty() || n == e.name) return@setPositiveButton
        val to = File(File(e.path).parentFile, n)
        if (to.exists()) {
          snack(getString(R.string.err_exists))
          return@setPositiveButton
        }
        snack(getString(R.string.working))
        io.execute {
          val r = sh("mv", e.path, to.absolutePath)
          runOnUiThread {
            if (r.startsWith("ERR:")) snack(r) else {
              snack(getString(R.string.done))
              refreshCurrent()
            }
          }
        }
      }
      .setNegativeButton(R.string.cancel, null)
      .show()
  }

  private fun confirmDelete(items: List<Entry>) {
    val label = if (items.size == 1) items[0].name else getString(R.string.select_count, items.size)
    MaterialAlertDialogBuilder(this)
      .setMessage(getString(R.string.delete_q, label))
      .setPositiveButton(R.string.delete_yes) { _, _ ->
        snack(getString(R.string.working))
        io.execute {
          var failed = 0
          for (e in items) {
            if (e.path.contains("!/")) {
              failed++
              continue
            }
            val r = sh("rm", "-rf", e.path)
            if (r.startsWith("ERR:")) failed++
          }
          runOnUiThread {
            if (failed == 0) snack(getString(R.string.deleted)) else snack(getString(R.string.err_generic))
            refreshCurrent()
          }
        }
      }
      .setNegativeButton(R.string.cancel, null)
      .show()
  }

  private fun info(e: Entry) {
    snack(getString(R.string.working))
    io.execute {
      val body = StringBuilder()
      body.append(getString(R.string.i_path)).append(": ").append(e.path).append('\n')
      body.append(getString(R.string.i_type)).append(": ").append(typeLabel(e)).append('\n')
      if (e.path.contains("!/")) {
        body.append(getString(R.string.i_size)).append(": ").append(fmtSize(e.size)).append('\n')
        body.append(getString(R.string.i_date)).append(": ").append(fmtDate(e.modified))
      } else {
        val f = File(e.path)
        val size = if (e.isDir) dirSize(f, 0) else f.length()
        body.append(getString(R.string.i_size)).append(": ").append(fmtSize(size)).append('\n')
        body.append(getString(R.string.i_date)).append(": ").append(fmtDate(f.lastModified())).append('\n')
        body.append(getString(R.string.i_perm)).append(": ")
        body.append(if (f.canRead()) "r" else "-")
        body.append(if (f.canWrite()) "w" else "-")
        body.append(if (f.canExecute()) "x" else "-")
      }
      val text = body.toString()
      runOnUiThread {
        MaterialAlertDialogBuilder(this)
          .setTitle(e.name)
          .setMessage(text)
          .setPositiveButton(R.string.ok, null)
          .show()
      }
    }
  }

  private fun dirSize(f: File, depth: Int): Long {
    if (depth > 12) return 0L
    val kids = f.listFiles() ?: return 0L
    var sum = 0L
    for (k in kids) sum += if (k.isDirectory) dirSize(k, depth + 1) else k.length()
    return sum
  }

  private fun compress(items: List<Entry>) {
    val first = items[0]
    val target = File(File(first.path).parentFile, (if (items.size == 1) first.name else "nakl_archive") + ".zip")
    if (target.exists()) {
      snack(getString(R.string.err_exists))
      return
    }
    snack(getString(R.string.zipping))
    io.execute {
      var error: String? = null
      try {
        ZipOutputStream(target.outputStream().buffered()).use { zos ->
          fun add(f: File, name: String) {
            if (f.isDirectory) {
              val kids = f.listFiles()
              if (kids == null || kids.isEmpty()) {
                zos.putNextEntry(ZipEntry("$name/"))
                zos.closeEntry()
              } else {
                for (k in kids) add(k, "$name/${k.name}")
              }
            } else {
              zos.putNextEntry(ZipEntry(name))
              f.inputStream().use { it.copyTo(zos) }
              zos.closeEntry()
            }
          }
          for (e in items) {
            if (e.path.contains("!/")) continue
            val f = File(e.path)
            add(f, f.name)
          }
        }
      } catch (t: Throwable) {
        error = t.message ?: t.toString()
      }
      val err = error
      runOnUiThread {
        if (err == null) {
          snack(getString(R.string.zipped, target.name))
          refreshCurrent()
        } else {
          snack(getString(R.string.zip_fail, err))
        }
      }
    }
  }

  private fun shareEntries(items: List<Entry>) {
    if (items.size == 1) {
      send(items[0].path, Intent.ACTION_SEND)
      return
    }
    try {
      val uris = ArrayList<Uri>()
      for (e in items) {
        if (e.path.contains("!/")) continue
        val f = File(e.path)
        if (!f.canRead()) continue
        uris.add(FileProvider.getUriForFile(this, "$packageName.files", f))
      }
      if (uris.isEmpty()) {
        snack(getString(R.string.err_open))
        return
      }
      val i = Intent(Intent.ACTION_SEND_MULTIPLE)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .setType("*/*")
        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
      startActivity(Intent.createChooser(i, getString(R.string.share)))
    } catch (t: Throwable) {
      snack(getString(R.string.err_open))
    }
  }

  private fun shareSelection() {
    val sel = fileAdapter.selectedEntries()
    if (sel.isEmpty()) {
      snack(getString(R.string.share_none))
      return
    }
    shareEntries(sel)
  }

  private fun send(path: String, actionName: String) {
    try {
      var real = path
      val check = File(path)
      if (!check.canRead() && remote != null) {
        val tmp = File(cacheDir, "open/${check.name}")
        tmp.parentFile?.mkdirs()
        val r = sh("cp", path, tmp.absolutePath)
        if (!r.startsWith("ERR:") && tmp.exists()) real = tmp.absolutePath
      }
      val f = File(real)
      val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
      val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extOf(f.name)) ?: "*/*"
      val i = Intent(actionName).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      if (actionName == Intent.ACTION_SEND) {
        i.setType(type).putExtra(Intent.EXTRA_STREAM, uri)
      } else {
        i.setDataAndType(uri, type)
      }
      startActivity(Intent.createChooser(i, f.name))
    } catch (t: Throwable) {
      snack(getString(R.string.err_open))
    }
  }

  // ---------------- archives ----------------

  private fun ensureArchive(path: String): ArchiveSource {
    val cur = archive
    if (cur != null && archiveFile == path) return cur
    closeArchive()
    val src = openArchive(File(path))
    archive = src
    archiveFile = path
    return src
  }

  private fun closeArchive() {
    try {
      archive?.close()
    } catch (t: Throwable) {
    }
    archive = null
    archiveFile = null
  }

  private fun chooseExtract(e: Entry) {
    val ap = archiveFile ?: return
    val here = File(ap).parentFile ?: File(root)
    val options = arrayOf(
      getString(R.string.extract_here) + " (" + here.name + ")",
      getString(R.string.internal_storage),
      "Download",
      "Documents"
    )
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.extract)
      .setItems(options) { _, which ->
        val dest = when (which) {
          0 -> here
          1 -> File(root)
          2 -> File(root, "Download")
          else -> File(root, "Documents")
        }
        dest.mkdirs()
        extractEntry(e, dest)
      }
      .show()
  }

  private fun extractEntry(e: Entry, destRoot: File) {
    val src = archive ?: return
    val base = e.path.substringAfter("!/").trim('/')
    snack(getString(R.string.extracting))
    io.execute {
      var err: String? = null
      try {
        val all = src.entries()
        val targets = if (e.isDir) all.filter { it.path == base || it.path.startsWith("$base/") }
        else all.filter { it.path == base }
        if (targets.isEmpty()) throw java.io.IOException("empty")
        for (t in targets) {
          val safe = t.path.split('/').filter { it.isNotEmpty() && it != ".." && it != "." }.joinToString("/")
          if (safe.isEmpty()) continue
          val out = File(destRoot, safe)
          src.extract(t.path, out)
        }
      } catch (t: Throwable) {
        err = t.message ?: t.toString()
      }
      val error = err
      runOnUiThread {
        if (error == null) {
          snack(getString(R.string.extracted, destRoot.absolutePath))
          refreshCurrent()
        } else {
          snack(getString(R.string.extract_fail, error))
        }
      }
    }
  }

  private fun extractAll() {
    val ap = archiveFile ?: return
    val here = File(ap).parentFile ?: File(root)
    val base = loc.substringAfter("!/").trim('/')
    val fake = Entry(
      if (base.isEmpty()) File(ap).name else base.substringAfterLast('/'),
      true, 0L, 0L, "$ap!/$base", isUp = false
    )
    if (base.isEmpty()) {
      // whole archive
      snack(getString(R.string.extracting))
      val src = archive ?: return
      io.execute {
        var err: String? = null
        try {
          for (t in src.entries()) {
            val safe = t.path.split('/').filter { it.isNotEmpty() && it != ".." && it != "." }.joinToString("/")
            if (safe.isEmpty()) continue
            src.extract(t.path, File(here, safe))
          }
        } catch (th: Throwable) {
          err = th.message ?: th.toString()
        }
        val e = err
        runOnUiThread {
          if (e == null) snack(getString(R.string.extracted, here.absolutePath))
          else snack(getString(R.string.extract_fail, e))
        }
      }
    } else {
      extractEntry(fake, here)
    }
  }

  // ---------------- sources ----------------

  private fun storageSources(): List<Pair<String, String>> {
    val out = ArrayList<Pair<String, String>>()
    try {
      val sm = getSystemService(StorageManager::class.java)
      for (v in sm.storageVolumes) {
        val dir = v.directory
        if (dir == null) continue
        val label = if (v.isPrimary) getString(R.string.internal_storage)
        else (v.getDescription(this) ?: dir.absolutePath)
        out.add(label to dir.absolutePath)
      }
    } catch (t: Throwable) {
    }
    if (out.isEmpty()) out.add(getString(R.string.internal_storage) to root)
    return out
  }

  private fun sourcesDialog() {
    val src = storageSources()
    val labels = ArrayList<String>()
    val paths = ArrayList<String>()
    for (p in src) {
      labels.add(p.first)
      paths.add(p.second)
    }
    val ap = archiveFile
    if (ap != null) {
      labels.add(getString(R.string.open_archive, File(ap).name))
      paths.add("$ap!/")
    }
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.source)
      .setItems(labels.toTypedArray()) { _, i ->
        val p = paths[i]
        val base = p.substringBefore("!/")
        val f = File(base)
        if (!f.exists() || !f.canRead()) {
          snack(getString(R.string.no_access))
          try {
            startActivity(
              Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName")
              )
            )
          } catch (t: Throwable) {
          }
          return@setItems
        }
        showBrowser(p)
      }
      .show()
  }

  // ---------------- scan + home ----------------

  private fun loadCachedScan() {
    val raw = prefs.getString("scan", null) ?: return
    try {
      val obj = JSONObject(raw)
      val res = ScanResult()
      val counts = obj.optJSONObject("counts")
      val paths = obj.optJSONObject("paths")
      for (c in Cat.values()) {
        if (c == Cat.APPS) continue
        if (counts != null) res.counts[c] = counts.optInt(c.name, 0)
        val arr = paths?.optJSONArray(c.name) ?: continue
        val list = ArrayList<String>()
        for (i in 0 until arr.length()) list.add(arr.getString(i))
        res.paths[c] = list
      }
      appCount = prefs.getInt("apps", 0)
      scan = res
    } catch (t: Throwable) {
    }
  }

  private fun saveScan(res: ScanResult, apps: Int) {
    try {
      val obj = JSONObject()
      val counts = JSONObject()
      val paths = JSONObject()
      for (c in Cat.values()) {
        if (c == Cat.APPS) continue
        counts.put(c.name, res.counts[c] ?: 0)
        val arr = JSONArray()
        for (p in res.paths[c] ?: emptyList<String>()) arr.put(p)
        paths.put(c.name, arr)
      }
      obj.put("counts", counts)
      obj.put("paths", paths)
      prefs.edit().putString("scan", obj.toString()).putInt("apps", apps).apply()
    } catch (t: Throwable) {
    }
  }

  private fun startScan(force: Boolean) {
    if (scanning) {
      homeRefresh.isRefreshing = false
      return
    }
    scanning = true
    if (scan == null) loadCachedScan()
    updateCounts()
    val firstRun = scan == null
    if (firstRun) {
      scanCount.text = "0"
      scanOverlay.visibility = View.VISIBLE
      fab.visibility = View.GONE
    }
    scanExec.execute {
      val roots = ArrayList<String>()
      roots.add(root)
      for (p in storageSources()) if (!roots.contains(p.second)) roots.add(p.second)
      val res = try {
        Scanner.scan(roots, 400) { n ->
          runOnUiThread {
            if (scanOverlay.visibility == View.VISIBLE) scanCount.text = fmtCount(n)
          }
        }
      } catch (t: Throwable) {
        ScanResult()
      }
      val apps = try {
        packageManager.getInstalledApplications(0).size
      } catch (t: Throwable) {
        0
      }
      scan = res
      appCount = apps
      saveScan(res, apps)
      runOnUiThread {
        scanning = false
        homeRefresh.isRefreshing = false
        scanOverlay.visibility = View.GONE
        fab.visibility = if (mode == Mode.HOME) View.GONE else View.VISIBLE
        updateCounts()
        buildStorageBar()
      }
    }
  }

  private fun fmtCount(n: Int): String {
    val s = n.toString()
    if (s.length <= 3) return s
    val sb = StringBuilder()
    var count = 0
    for (i in s.indices.reversed()) {
      sb.append(s[i])
      count++
      if (count % 3 == 0 && i > 0) sb.append(',')
    }
    return sb.reverse().toString()
  }

  private fun updateCounts() {
    for (i in 0 until catGrid.childCount) {
      val row = catGrid.getChildAt(i) as? LinearLayout ?: continue
      for (j in 0 until row.childCount) {
        val cell = row.getChildAt(j)
        val cat = cell.tag as? Cat ?: continue
        cell.findViewById<TextView>(R.id.catCount).text = countLabel(cat)
      }
    }
  }

  private fun countLabel(c: Cat): String {
    if (c == Cat.APPS) return getString(R.string.apps_count, appCount)
    val s = scan ?: return if (scanning) getString(R.string.scanning) else "—"
    return getString(R.string.items_count, s.counts[c] ?: 0)
  }

  private fun buildCategoryGrid() {
    if (catGrid.childCount > 0) return
    val cats = Cat.values()
    var row: LinearLayout? = null
    for ((i, c) in cats.withIndex()) {
      if (i % 3 == 0) {
        row = LinearLayout(this).apply {
          orientation = LinearLayout.HORIZONTAL
          layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
          )
        }
        catGrid.addView(row)
      }
      val cell = categoryCell(c)
      cell.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
      row?.addView(cell)
    }
    val rem = cats.size % 3
    if (rem != 0) {
      for (i in 0 until (3 - rem)) {
        val spacer = View(this)
        spacer.layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        row?.addView(spacer)
      }
    }
  }

  private fun categoryCell(c: Cat): View {
    val v = layoutInflater.inflate(R.layout.category_card, catGrid, false)
    v.tag = c
    val box = v.findViewById<FrameLayout>(R.id.iconBox)
    val icon = v.findViewById<ImageView>(R.id.icon)
    val base = ContextCompat.getColor(this, c.colorRes)
    box.background = GradientDrawable().apply {
      cornerRadius = dp(11f)
      setColor(ColorUtils.setAlphaComponent(base, 46))
    }
    icon.setImageResource(c.iconRes)
    icon.imageTintList = ColorStateList.valueOf(base)
    v.findViewById<TextView>(R.id.catName).text = getString(c.labelRes)
    v.findViewById<TextView>(R.id.catCount).text = countLabel(c)
    v.setOnClickListener { showCategory(c) }
    return v
  }

  private fun buildSections() {
    sections.removeAllViews()
    val sourceRows = ArrayList<Row>()
    for (p in storageSources()) {
      val f = File(p.second)
      val sub = try {
        val st = StatFs(p.second)
        getString(R.string.free_of, fmtSizeShort(st.availableBlocksLong * st.blockSizeLong))
      } catch (t: Throwable) {
        ""
      }
      sourceRows.add(
        Row(p.first, sub, R.drawable.ic_sdcard, R.color.tint_doc, { showBrowser(p.second) }, null)
      )
    }
    sourceRows.add(
      Row(
        getString(R.string.all_folders), root, R.drawable.ic_folder, R.color.tint_folder,
        { showBrowser(root) }, null
      )
    )
    sourceRows.add(
      Row(
        getString(R.string.shizuku_state),
        shizukuStateText(),
        R.drawable.ic_shizuku,
        if (remote != null) R.color.nakl_blue else R.color.tint_zip,
        { connect() },
        { shizukuStatus() }
      )
    )
    addSection(getString(R.string.sources), R.drawable.ic_sdcard, sourceRows)

    val quick = ArrayList<Row>()
    for (p in pins()) {
      val f = File(p)
      if (!f.exists()) continue
      quick.add(
        Row(
          f.name, p, R.drawable.ic_folder, R.color.tint_folder,
          { showBrowser(p) },
          { unpin(p) }
        )
      )
    }
    quick.add(
      Row(
        getString(R.string.add_folder), "", R.drawable.ic_new_folder, R.color.nakl_blue_light,
        { addPinDialog() },
        null
      )
    )
    addSection(getString(R.string.quick_access), R.drawable.ic_recent, quick)
  }

  private class Row(
    val label: String,
    val sub: String,
    val icon: Int,
    val tint: Int,
    val onClick: () -> Unit,
    val onLong: (() -> Unit)?
  )

  private fun addSection(title: String, iconRes: Int, rows: List<Row>) {
    val header = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(8f).toInt(), dp(14f).toInt(), dp(8f).toInt(), dp(8f).toInt())
    }
    val titleView = TextView(this).apply {
      text = title
      textSize = 15f
      setTextColor(getColor(R.color.text_primary))
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }
    val chevron = ImageView(this).apply {
      setImageResource(R.drawable.ic_chevron)
      imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this@Main, R.color.text_secondary))
      layoutParams = LinearLayout.LayoutParams(dp(18f).toInt(), dp(18f).toInt())
    }
    header.addView(ImageView(this).apply {
      setImageResource(iconRes)
      imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this@Main, R.color.text_secondary))
      layoutParams = LinearLayout.LayoutParams(dp(18f).toInt(), dp(18f).toInt()).apply { marginEnd = dp(8f).toInt() }
    })
    header.addView(titleView)
    header.addView(chevron)
    sections.addView(header)

    val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    for (r in rows) body.addView(rowView(r))
    sections.addView(body)

    header.setOnClickListener {
      val show = body.visibility != View.VISIBLE
      body.visibility = if (show) View.VISIBLE else View.GONE
      chevron.rotation = if (show) 0f else -90f
    }
  }

  private fun rowView(r: Row): View {
    val v = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(10f).toInt(), dp(10f).toInt(), dp(10f).toInt(), dp(10f).toInt())
      isClickable = true
      setOnClickListener { r.onClick() }
    }
    if (r.onLong != null) {
      v.setOnLongClickListener {
        r.onLong.invoke()
        true
      }
    }
    val icon = ImageView(this).apply {
      setImageResource(r.icon)
      imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this@Main, r.tint))
      layoutParams = LinearLayout.LayoutParams(dp(22f).toInt(), dp(22f).toInt())
    }
    val texts = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
      setPadding(dp(14f).toInt(), 0, 0, 0)
    }
    texts.addView(TextView(this).apply {
      text = r.label
      textSize = 14f
      setTextColor(getColor(R.color.text_primary))
      maxLines = 1
      ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
    })
    if (r.sub.isNotEmpty()) {
      texts.addView(TextView(this).apply {
        text = r.sub
        textSize = 11.5f
        setTextColor(getColor(R.color.text_secondary))
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
      })
    }
    v.addView(icon)
    v.addView(texts)
    return v
  }

  private fun pins(): List<String> {
    val raw = prefs.getString("pins", null)
    if (raw == null) {
      val defaults = ArrayList<String>()
      for (n in listOf("DCIM", "Download", "Documents", "Pictures")) {
        val f = File(root, n)
        if (f.isDirectory) defaults.add(f.absolutePath)
      }
      prefs.edit().putString("pins", JSONArray(defaults).toString()).apply()
      return defaults
    }
    val out = ArrayList<String>()
    try {
      val arr = JSONArray(raw)
      for (i in 0 until arr.length()) out.add(arr.getString(i))
    } catch (t: Throwable) {
    }
    return out
  }

  private fun addPinDialog() {
    val cur = File(loc.substringBefore("!/"))
    val f = if (cur.isDirectory && cur.canRead()) cur else File(root)
    val dirs = ArrayList<String>()
    for (k in (f.listFiles() ?: emptyArray())) {
      if (k.isDirectory && !k.name.startsWith(".")) dirs.add(k.absolutePath)
    }
    dirs.sort()
    if (dirs.isEmpty()) {
      snack(getString(R.string.err_generic))
      return
    }
    val labels = dirs.map { File(it).name }
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.add_folder)
      .setItems(labels.toTypedArray()) { _, i ->
        val cur = pins().toMutableList()
        if (!cur.contains(dirs[i])) cur.add(dirs[i])
        prefs.edit().putString("pins", JSONArray(cur).toString()).apply()
        snack(getString(R.string.pinned_added))
        buildSections()
      }
      .show()
  }

  private fun unpin(path: String) {
    val cur = pins().toMutableList()
    cur.remove(path)
    prefs.edit().putString("pins", JSONArray(cur).toString()).apply()
    buildSections()
  }

  private fun buildStorageBar() {
    try {
      val st = StatFs(root)
      val total = st.blockCountLong * st.blockSizeLong
      val free = st.availableBlocksLong * st.blockSizeLong
      val used = (total - free).coerceAtLeast(0L)
      storageRight.text = getString(R.string.storage_used_of, fmtSizeShort(used), fmtSizeShort(total))
      storageSub.text = getString(R.string.free_of, fmtSizeShort(free))
      barSegments.removeAllViews()
      legend.removeAllViews()
      val cats = listOf(Cat.PHOTOS, Cat.VIDEOS, Cat.AUDIO, Cat.DOCS, Cat.APK, Cat.ARCHIVES)
      var accounted = 0L
      for (c in cats) {
        val sz = scan?.sizes?.get(c) ?: 0L
        if (sz <= 0L) continue
        accounted += sz
        addSegment(sz.toFloat(), getColor(c.colorRes))
      }
      val other = (used - accounted).coerceAtLeast(0L)
      if (other > 0L) addSegment(other.toFloat(), getColor(R.color.tint_file))
      if (free > 0L) addSegment(free.toFloat(), getColor(R.color.track))
      if (barSegments.childCount == 0) addSegment(1f, getColor(R.color.nakl_blue))
      for (c in listOf(Cat.PHOTOS, Cat.VIDEOS, Cat.DOCS)) {
        val sz = scan?.sizes?.get(c) ?: 0L
        if (sz <= 0L) continue
        val row = LinearLayout(this).apply {
          orientation = LinearLayout.HORIZONTAL
          gravity = Gravity.CENTER_VERTICAL
          setPadding(0, 0, dp(14f).toInt(), 0)
        }
        val dot = View(this)
        val lp = LinearLayout.LayoutParams(dp(8f).toInt(), dp(8f).toInt())
        lp.marginEnd = dp(6f).toInt()
        dot.layoutParams = lp
        dot.background = GradientDrawable().apply {
          shape = GradientDrawable.OVAL
          setColor(getColor(c.colorRes))
        }
        row.addView(dot)
        row.addView(TextView(this).apply {
          text = getString(c.labelRes) + " " + fmtSizeShort(sz)
          textSize = 11f
          setTextColor(getColor(R.color.text_secondary))
        })
        legend.addView(row)
      }
    } catch (t: Throwable) {
    }
  }

  private fun addSegment(weight: Float, color: Int) {
    val v = View(this)
    v.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight)
    v.setBackgroundColor(color)
    barSegments.addView(v)
  }

  private fun overflow(anchor: View) {
    val popup = PopupMenu(this, anchor)
    popup.menuInflater.inflate(R.menu.menu_main, popup.menu)
    popup.setOnMenuItemClickListener { item ->
      when (item.itemId) {
        R.id.m_sources -> sourcesDialog()
        R.id.m_shizuku -> connect()
        R.id.m_images_pdf -> imagesPdf()
        R.id.m_text_pdf -> textPdf()
        R.id.m_junk -> junkClean()
      R.id.m_wifi -> toggleWifi()
      R.id.m_link -> linkDevice()
      R.id.m_update -> update()
        R.id.m_settings -> startActivity(android.content.Intent(this, SettingsActivity::class.java))
        R.id.m_about -> about()
        else -> return@setOnMenuItemClickListener false
      }
      true
    }
    popup.show()
  }

  private fun fabMenu() {
    val popup = PopupMenu(this, fab)
    popup.menu.add(0, 1, 0, getString(R.string.new_folder))
    val pasteItem = popup.menu.add(0, 2, 1, getString(R.string.paste))
    pasteItem.isEnabled = clipList.isNotEmpty()
    if (loc.contains("!/")) {
      popup.menu.add(0, 3, 2, getString(R.string.extract_all))
    }
    popup.setOnMenuItemClickListener { item ->
      when (item.itemId) {
        1 -> newFolder()
        2 -> paste()
        3 -> extractAll()
      }
      true
    }
    popup.show()
  }

  private val accents = intArrayOf(
    0xFF35D07F.toInt(), 0xFF4FA8FF.toInt(), 0xFFA78BFA.toInt(),
    0xFFF59E0B.toInt(), 0xFFF472B6.toInt()
  )

  private fun applyAccent() {
    val c = accents[accent.coerceIn(0, accents.size - 1)]
    try {
      fab.backgroundTintList = ColorStateList.valueOf(c)
    } catch (t: Throwable) {
    }
  }

  private fun settings() {
    val box = MaterialCheckBox(this).apply {
      text = getString(R.string.show_hidden)
      isChecked = prefs.getBoolean("hidden", false)
    }
    val wrap = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(24f).toInt(), dp(16f).toInt(), dp(24f).toInt(), 0)
      addView(box)
    }
    wrap.addView(TextView(this).apply {
      text = getString(R.string.accent)
      textSize = 13f
      setTextColor(getColor(R.color.text_secondary))
      setPadding(0, dp(14f).toInt(), 0, dp(8f).toInt())
    })
    val colors = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    for ((i, c) in accents.withIndex()) {
      val dot = View(this)
      val lp = LinearLayout.LayoutParams(dp(34f).toInt(), dp(34f).toInt())
      lp.marginEnd = dp(12f).toInt()
      dot.layoutParams = lp
      dot.background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(c)
        if (i == accent) setStroke(dp(3f).toInt(), 0xFFFFFFFF.toInt())
      }
      dot.setOnClickListener {
        accent = i
        prefs.edit().putInt("accent", i).apply()
        applyAccent()
        for (j in 0 until colors.childCount) {
          val v = colors.getChildAt(j)
          (v.background as? GradientDrawable)?.setStroke(
            if (j == accent) dp(3f).toInt() else 0,
            0xFFFFFFFF.toInt()
          )
        }
      }
      colors.addView(dot)
    }
    wrap.addView(colors)

    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.settings)
      .setView(wrap)
      .setPositiveButton(R.string.ok) { _, _ ->
        prefs.edit().putBoolean("hidden", box.isChecked).apply()
        refreshCurrent()
      }
      .setNegativeButton(R.string.cancel, null)
      .show()
  }

  private fun junkClean() {
    snack(getString(R.string.junk_scanning))
    scanExec.execute {
      val found = ArrayList<File>()
      var total = 0L
      val cutoff = System.currentTimeMillis() - 1000L * 60 * 60 * 24 * 7
      for (c in listOf(
        File(root, "DCIM/.thumbnails"),
        File(root, ".thumbnails"),
        File(root, "Android/data/com.android.providers.media.module/cache")
      )) {
        if (c.exists()) {
          found.add(c)
          total += dirSize(c, 0)
        }
      }
      for (name in listOf("", "Download", "Documents", "DCIM", "Pictures", "Movies", "Music")) {
        val d = if (name.isEmpty()) File(root) else File(root, name)
        val kids = d.listFiles() ?: continue
        for (k in kids) {
          if (k.isDirectory && !k.name.startsWith(".") && (k.list()?.isEmpty() == true)) {
            if (!found.contains(k)) {
              found.add(k)
              total += 0
            }
          } else if (k.isFile) {
            val n = k.name.lowercase()
            val old = k.lastModified() < cutoff
            if (k.length() == 0L || (old && (n.endsWith(".log") || n.endsWith(".tmp") || n.endsWith(".apk") || n.endsWith(".zip")))) {
              if (!found.contains(k)) {
                found.add(k)
                total += k.length()
              }
            }
          }
        }
      }
      val items = found
      val sum = total
      runOnUiThread {
        if (items.isEmpty()) {
          snack(getString(R.string.junk_none))
          return@runOnUiThread
        }
        MaterialAlertDialogBuilder(this)
          .setTitle(R.string.junk)
          .setMessage(getString(R.string.junk_confirm, items.size, fmtSize(sum)))
          .setPositiveButton(R.string.junk) { _, _ ->
            snack(getString(R.string.working))
            scanExec.execute {
              var freed = 0L
              for (f in items) {
                val sz = if (f.isDirectory) dirSize(f, 0) else f.length()
                val r = if (f.isDirectory) sh("rm", "-rf", f.absolutePath) else sh("rm", "-f", f.absolutePath)
                if (!r.startsWith("ERR:") || !f.exists()) freed += sz
              }
              val fr = freed
              runOnUiThread {
                showCleanDone(fr)
                refreshCurrent()
              }
            }
          }
          .setNegativeButton(R.string.cancel, null)
          .show()
      }
    }
  }

  private fun about() {
    val body = getString(
      R.string.about_body,
      BuildConfig.VERSION_NAME,
      BuildConfig.VERSION_CODE,
      BuildConfig.REPO
    ) + "\n\n" + getString(R.string.licences) + ":\n" + getString(R.string.licences_body)
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.about)
      .setMessage(body)
      .setPositiveButton(R.string.ok, null)
      .show()
  }

  private fun update() {
    snack(getString(R.string.working))
    io.execute {
      var error: String? = null
      var url: String? = null
      var newer = false
      try {
        val json = URL("https://api.github.com/repos/${BuildConfig.REPO}/releases/latest").readText()
        val obj = JSONObject(json)
        val tag = obj.getString("tag_name").removePrefix("v").toIntOrNull() ?: 0
        if (tag > BuildConfig.VERSION_CODE) {
          newer = true
          url = obj.getJSONArray("assets").getJSONObject(0).getString("browser_download_url")
        }
      } catch (t: Throwable) {
        error = t.message ?: t.toString()
      }
      val e = error
      val u = url
      val n = newer
      runOnUiThread {
        when {
          e != null -> snack(e)
          n && u != null -> {
            snack(getString(R.string.update_found))
            try {
              startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
            } catch (t: Throwable) {
              snack(getString(R.string.err_generic))
            }
          }
          else -> snack(getString(R.string.up_to_date))
        }
      }
    }
  }

  // ---------------- wifi transfer ----------------

  private fun localIp(): String? {
    try {
      for (ni in java.net.NetworkInterface.getNetworkInterfaces()) {
        if (!ni.isUp || ni.isLoopback) continue
        for (a in ni.inetAddresses) {
          if (!a.isLoopbackAddress && a is java.net.Inet4Address) return a.hostAddress
        }
      }
    } catch (t: Throwable) {
    }
    return null
  }

  private fun showCleanDone(freed: Long) {
    val box = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER_HORIZONTAL
      setPadding(dp(24f).toInt(), dp(28f).toInt(), dp(24f).toInt(), dp(8f).toInt())
    }
    val check = ImageView(this)
    check.layoutParams = LinearLayout.LayoutParams(dp(72f).toInt(), dp(72f).toInt())
    check.setImageResource(R.drawable.ic_check)
    check.imageTintList = ColorStateList.valueOf(getColor(R.color.nakl_blue))
    box.addView(check)
    box.addView(TextView(this).apply {
      text = getString(R.string.clean_done)
      textSize = 18f
      setTextColor(getColor(R.color.text_primary))
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      setPadding(0, dp(14f).toInt(), 0, dp(4f).toInt())
    })
    box.addView(TextView(this).apply {
      text = getString(R.string.clean_done_sub, fmtSize(freed))
      textSize = 13f
      setTextColor(getColor(R.color.text_secondary))
    })
    MaterialAlertDialogBuilder(this)
      .setView(box)
      .setPositiveButton(R.string.ok, null)
      .show()
  }

  private fun toggleWifi() {
    val running = wifi
    if (running != null) {
      running.stop()
      wifi = null
      snack(getString(R.string.wifi_stopped))
      return
    }
    val dirAtStart = if (loc.contains("!/")) {
      archiveFile?.let { File(it).parentFile?.absolutePath } ?: root
    } else loc
    val ip = localIp()
    if (ip == null) {
      snack(getString(R.string.wifi_no_net))
      return
    }
    val code = (1000..9999).random().toString()
    val srv = WifiServer(File(dirAtStart), 8080, code)
    try {
      srv.start()
    } catch (t: Throwable) {
      snack(getString(R.string.wifi_failed, t.message ?: ""))
      return
    }
    wifi = srv
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.wifi)
      .setMessage(getString(R.string.wifi_body, ip, code, dirAtStart))
      .setPositiveButton(R.string.ok, null)
      .setNeutralButton(R.string.wifi_stop) { _, _ ->
        srv.stop()
        wifi = null
      }
      .show()
  }

  // ---------------- device linking ----------------

  private fun linkDevice() {
    val wrap = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(24f).toInt(), dp(12f).toInt(), dp(24f).toInt(), 0)
    }
    val ipInput = EditText(this).apply {
      hint = getString(R.string.link_ip_hint)
      setSingleLine()
    }
    val codeInput = EditText(this).apply {
      hint = getString(R.string.link_code_hint)
      inputType = android.text.InputType.TYPE_CLASS_NUMBER
      setSingleLine()
    }
    wrap.addView(ipInput)
    wrap.addView(codeInput)
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.link_device)
      .setView(wrap)
      .setMessage(R.string.link_device_hint)
      .setPositiveButton(R.string.ok) { _, _ ->
        val ip = ipInput.text.toString().trim()
        val code = codeInput.text.toString().trim()
        if (ip.isNotEmpty() && code.isNotEmpty()) fetchRemote(ip, code)
      }
      .setNegativeButton(R.string.cancel, null)
      .show()
  }

  private fun fetchRemote(ip: String, code: String) {
    snack(getString(R.string.working))
    io.execute {
      var names: List<Pair<String, Long>> = emptyList()
      var error: String? = null
      try {
        val c = URL("http://$ip:8080/api?code=$code").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 6000
        c.readTimeout = 10000
        val text = c.inputStream.bufferedReader().readText()
        val arr = JSONArray(text)
        val out = ArrayList<Pair<String, Long>>()
        for (i in 0 until arr.length()) {
          val o = arr.getJSONObject(i)
          out.add(o.getString("name") to o.optLong("size", 0L))
        }
        names = out
      } catch (t: Throwable) {
        error = t.message ?: t.toString()
      }
      val list = names
      val e = error
      runOnUiThread {
        if (e != null || list.isEmpty()) {
          snack(getString(R.string.link_failed, e ?: getString(R.string.empty_folder)))
          return@runOnUiThread
        }
        val labels = list.map { it.first + "  (" + fmtSize(it.second) + ")" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
          .setTitle(getString(R.string.remote_files, list.size))
          .setItems(labels) { _, which -> downloadRemote(ip, code, list[which].first) }
          .setNegativeButton(R.string.cancel, null)
          .show()
      }
    }
  }

  private fun downloadRemote(ip: String, code: String, name: String) {
    snack(getString(R.string.working))
    io.execute {
      var error: String? = null
      var path: String? = null
      try {
        val dest = File(root, "Download/nakl")
        dest.mkdirs()
        val out = File(dest, name)
        val encoded = java.net.URLEncoder.encode(name, "UTF-8")
        val c = URL("http://$ip:8080/f/$encoded?code=$code").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 120000
        c.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
        path = out.absolutePath
      } catch (t: Throwable) {
        error = t.message ?: t.toString()
      }
      val p = path
      val e = error
      runOnUiThread {
        if (p != null) {
          snack(getString(R.string.downloaded, p))
          refreshCurrent()
        } else {
          snack(getString(R.string.link_failed, e ?: ""))
        }
      }
    }
  }

  // ---------------- shizuku ----------------

  private fun shizukuInstalled(): Boolean = try {
    packageManager.getPackageInfo("moe.shizuku.privileged.api", 0) != null
  } catch (t: Throwable) {
    false
  }

  private fun shizukuGranted(): Boolean = try {
    Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
  } catch (t: Throwable) {
    false
  }

  private fun updateShizukuBanner() {
    try {
      shizukuBanner.visibility =
        if (shizukuInstalled() && !shizukuGranted()) View.VISIBLE else View.GONE
    } catch (t: Throwable) {
    }
  }

  /**
   * A working file manager asks Shizuku on its own the first time it opens; the user
   * should never have to hunt for a row. The binder can arrive a moment after the
   * process starts, so retry for a couple of seconds before giving up.
   */
  private fun autoAskShizuku() {
    if (!ShizukuBoot.installed(this) || ShizukuBoot.granted()) return
    for (i in 1..6) ui.postDelayed({ if (!ShizukuBoot.granted()) autoRequestShizuku() }, 350L * i)
    ui.postDelayed({
      if (!ShizukuBoot.granted() && !shizukuAskedThisRun && !ShizukuBoot.ping()) showShizukuExplainer()
    }, 2600)
  }

  private fun autoRequestShizuku() {
    if (shizukuAskedThisRun || ShizukuBoot.granted()) return
    if (!ShizukuBoot.installed(this)) return
    ShizukuBoot.fetchBinder(this)
    if (!ShizukuBoot.ping()) return
    shizukuAskedThisRun = true
    try {
      Shizuku.requestPermission(REQ_SHIZUKU)
    } catch (t: Throwable) {
      shizukuAskedThisRun = false
      lastShizukuError = t.message ?: t.toString()
    }
  }

  private fun showShizukuExplainer() {
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.shizuku_dialog_title)
      .setMessage(R.string.shizuku_dialog_body)
      .setPositiveButton(R.string.shizuku_request) { _, _ -> connect() }
      .setNeutralButton(R.string.open_shizuku) { _, _ -> openShizukuManager() }
      .setNegativeButton(R.string.later, null)
      .show()
  }

  private fun openShizukuManager() {
    try {
      val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
      if (i != null) startActivity(i) else snack(getString(R.string.shizuku_missing))
    } catch (t: Throwable) {
      snack(getString(R.string.shizuku_missing))
    }
  }

  private fun autoShizuku() {
    try {
      if (!Shizuku.pingBinder()) return
      if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) bind()
    } catch (t: Throwable) {
    }
  }

  private var lastShizukuError: String? = null

  private fun shizukuStateText(): String = when {
    !shizukuInstalled() -> getString(R.string.shizuku_state_off)
    !shizukuPing() -> getString(R.string.shizuku_state_dead)
    !shizukuGranted() -> getString(R.string.shizuku_state_denied)
    remote != null -> getString(R.string.shizuku_state_ok)
    else -> getString(R.string.shizuku_state_denied)
  }

  private fun shizukuPing(): Boolean = try {
    Shizuku.pingBinder()
  } catch (t: Throwable) {
    false
  }

  private fun connect() = connect(0)

  private fun connect(attempt: Int) {
    lastShizukuError = null
    if (!shizukuInstalled()) {
      MaterialAlertDialogBuilder(this)
        .setTitle(R.string.shizuku_dialog_title)
        .setMessage(R.string.shizuku_not_installed)
        .setPositiveButton(R.string.ok, null)
        .show()
      return
    }
    ShizukuBoot.fetchBinder(this)
    if (!shizukuPing()) {
      if (attempt < 3) {
        ui.postDelayed({ connect(attempt + 1) }, 450)
        return
      }
      MaterialAlertDialogBuilder(this)
        .setTitle(R.string.shizuku_dialog_title)
        .setMessage(R.string.shizuku_not_running)
        .setPositiveButton(R.string.open_shizuku) { _, _ -> openShizukuManager() }
        .setNegativeButton(R.string.later, null)
        .show()
      return
    }
    if (!shizukuGranted()) {
      try {
        Shizuku.requestPermission(REQ_SHIZUKU)
        shizukuAskedThisRun = true
        MaterialAlertDialogBuilder(this)
          .setTitle(R.string.shizuku_dialog_title)
          .setMessage(R.string.shizuku_requested)
          .setPositiveButton(R.string.ok, null)
          .setNeutralButton(R.string.open_shizuku) { _, _ -> openShizukuManager() }
          .show()
      } catch (t: Throwable) {
        lastShizukuError = t.message ?: t.toString()
        MaterialAlertDialogBuilder(this)
          .setTitle(R.string.shizuku_dialog_title)
          .setMessage(getString(R.string.shizuku_request_failed, lastShizukuError ?: ""))
          .setPositiveButton(R.string.ok, null)
          .show()
      }
      return
    }
    bind()
  }

  private fun bind() {
    lastShizukuError = null
    try {
      Shizuku.bindUserService(
        Shizuku.UserServiceArgs(ComponentName(packageName, ShellService::class.java.name))
          .processNameSuffix("shell")
          .version(BuildConfig.VERSION_CODE),
        conn
      )
    } catch (t: Throwable) {
      lastShizukuError = t.message ?: t.toString()
      MaterialAlertDialogBuilder(this)
        .setTitle(R.string.shizuku_dialog_title)
        .setMessage(getString(R.string.shizuku_bind_failed, lastShizukuError ?: ""))
        .setPositiveButton(R.string.ok, null)
        .show()
    }
  }

  private fun shizukuStatus() {
    val ping = shizukuPing()
    val granted = shizukuGranted()
    val body = buildString {
      append("متثبت: ").append(if (shizukuInstalled()) "أيوه" else "لأ").append('\n')
      append("شغّال: ").append(if (ping) "أيوه" else "لأ").append('\n')
      append("الصلاحية: ").append(if (granted) "ممنوحة" else "مش ممنوحة").append('\n')
      append("الاتصال: ").append(if (remote != null) "متوصل" else "مش متوصل")
      val err = lastShizukuError
      if (err != null) append('\n').append("آخر خطأ: ").append(err)
    }
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.shizuku_status_title)
      .setMessage(body)
      .setPositiveButton(R.string.shizuku_request) { _, _ -> connect() }
      .setNeutralButton(R.string.open_shizuku) { _, _ -> openShizukuManager() }
      .setNegativeButton(R.string.copy) { _, _ ->
        try {
          val cb = getSystemService(android.content.ClipboardManager::class.java)
          cb?.setPrimaryClip(android.content.ClipData.newPlainText("nakl", body))
          snack(getString(R.string.done))
        } catch (t: Throwable) {
        }
      }
      .show()
  }

  // ---------------- pdf ----------------

  private fun savePdf(doc: PdfDocument): String {
    val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
    if (!folder.exists()) folder.mkdirs()
    val f = File(folder, "nakl_${System.currentTimeMillis()}.pdf")
    f.outputStream().use { doc.writeTo(it) }
    doc.close()
    return try {
      f.canonicalPath
    } catch (t: Throwable) {
      f.absolutePath
    }
  }

  private fun imagesPdf() {
    val d = loc.substringBefore("!/")
    snack(getString(R.string.working))
    io.execute {
      var error: String? = null
      var path: String? = null
      var pages = 0
      try {
        val files = File(d).listFiles { f -> extOf(f.name) in FileAdapter.IMAGE_EXT }?.sortedBy { it.name }
        if (files.isNullOrEmpty()) {
          error = getString(R.string.pdf_no_images)
        } else {
          val doc = PdfDocument()
          for (f in files) {
            val bmp = decodeSampled(f) ?: continue
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pages + 1).create())
            val s = minOf(595f / bmp.width, 842f / bmp.height)
            val w = bmp.width * s
            val h = bmp.height * s
            page.canvas.drawColor(android.graphics.Color.WHITE)
            page.canvas.drawBitmap(
              bmp, null,
              RectF((595 - w) / 2f, (842 - h) / 2f, (595 + w) / 2f, (842 + h) / 2f),
              Paint(Paint.FILTER_BITMAP_FLAG)
            )
            doc.finishPage(page)
            bmp.recycle()
            pages++
          }
          if (pages == 0) {
            doc.close()
            error = getString(R.string.pdf_failed)
          } else {
            path = savePdf(doc)
          }
        }
      } catch (t: Throwable) {
        error = t.message ?: t.toString()
      }
      val e = error
      val p = path
      val n = pages
      runOnUiThread {
        if (p != null) snack(getString(R.string.pdf_pages, n, p))
        else snack(e ?: getString(R.string.pdf_failed))
      }
    }
  }

  private fun decodeSampled(f: File): android.graphics.Bitmap? {
    try {
      val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
      android.graphics.BitmapFactory.decodeFile(f.absolutePath, bounds)
      if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        var sample = 1
        val side = maxOf(bounds.outWidth, bounds.outHeight)
        while (side / sample > 1600) sample *= 2
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = android.graphics.BitmapFactory.decodeFile(f.absolutePath, opts)
        if (bmp != null) return bmp
      }
    } catch (t: Throwable) {
    }
    return try {
      ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { dec, info, _ ->
        dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val side = maxOf(info.size.width, info.size.height)
        if (side > 1600) dec.setTargetSampleSize(maxOf(1, side / 1600))
      }
    } catch (t: Throwable) {
      null
    }
  }

  private fun textPdf() {
    val input = EditText(this).apply { minLines = 6 }
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.pdf_text_title)
      .setView(input)
      .setPositiveButton(R.string.pdf_save) { _, _ ->
        val text = input.text.toString()
        snack(getString(R.string.working))
        io.execute {
          var error: String? = null
          var path: String? = null
          try {
            val layout = StaticLayout.Builder
              .obtain(text, 0, text.length, TextPaint().apply {
                textSize = 14f
                isAntiAlias = true
              }, 515)
              .build()
            val doc = PdfDocument()
            var line = 0
            var pageNo = 1
            while (line < layout.lineCount) {
              val top = layout.getLineTop(line)
              var end = line
              while (end < layout.lineCount && layout.getLineBottom(end) - top <= 762) end++
              if (end == line) end = line + 1
              val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo++).create())
              page.canvas.translate(40f, 40f - top)
              page.canvas.clipRect(0, top, 515, layout.getLineBottom(end - 1))
              layout.draw(page.canvas)
              doc.finishPage(page)
              line = end
            }
            if (layout.lineCount == 0) {
              val blank = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
              doc.finishPage(blank)
            }
            path = savePdf(doc)
          } catch (t: Throwable) {
            error = t.message ?: t.toString()
          }
          val e = error
          val p = path
          runOnUiThread {
            if (p != null) snack(getString(R.string.pdf_saved, p))
            else snack(e ?: getString(R.string.err_generic))
          }
        }
      }
      .setNegativeButton(R.string.cancel, null)
      .show()
  }

  // ---------------- helpers ----------------

  private fun snack(msg: String) {
    val bar = Snackbar.make(findViewById(R.id.root), msg, Snackbar.LENGTH_LONG)
    bar.setBackgroundTint(getColor(R.color.card_bg))
    bar.setTextColor(getColor(R.color.text_primary))
    bar.show()
  }

  private fun sh(vararg c: String): String = remote?.run(arrayOf(*c)) ?: shell(c)

  private fun dp(v: Float): Float = v * resources.displayMetrics.density
}
