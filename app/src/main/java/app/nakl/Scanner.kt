package app.nakl

import java.io.File

class ScanResult {
  val counts = HashMap<Cat, Int>()
  val paths = HashMap<Cat, MutableList<String>>()
  val sizes = HashMap<Cat, Long>()
}

object Scanner {
  private const val MAX_FILES = 150000

  fun scan(roots: List<String>, maxPerCat: Int = 400, onProgress: ((Int) -> Unit)? = null): ScanResult {
    val res = ScanResult()
    var seen = 0
    val stack = ArrayList<File>()
    for (r in roots) {
      val f = File(r)
      if (f.exists()) stack.add(f)
    }
    while (stack.isNotEmpty() && seen < MAX_FILES) {
      val d = stack.removeAt(stack.size - 1)
      val kids = try {
        d.listFiles()
      } catch (t: Throwable) {
        null
      } ?: continue
      for (f in kids) {
        val n = f.name
        if (n.startsWith(".")) continue
        val isDir = try {
          f.isDirectory
        } catch (t: Throwable) {
          false
        }
        if (isDir) {
          stack.add(f)
        } else {
          seen++
          val c = categoryOf(n) ?: continue
          res.counts[c] = (res.counts[c] ?: 0) + 1
          res.sizes[c] = (res.sizes[c] ?: 0L) + try {
            f.length()
          } catch (t: Throwable) {
            0L
          }
          val l = res.paths.getOrPut(c) { ArrayList() }
          if (l.size < maxPerCat) l.add(f.absolutePath)
        }
      }
      if (seen % 300 == 0) onProgress?.invoke(seen)
    }
    onProgress?.invoke(seen)
    return res
  }

  fun search(root: String, query: String, limit: Int): List<Entry> {
    val out = ArrayList<Entry>()
    val needle = query.lowercase()
    val stack = ArrayList<File>()
    stack.add(File(root))
    var guard = 0
    while (stack.isNotEmpty() && out.size < limit && guard < 400000) {
      guard++
      val d = stack.removeAt(stack.size - 1)
      val kids = try {
        d.listFiles()
      } catch (t: Throwable) {
        null
      } ?: continue
      for (f in kids) {
        val n = f.name
        if (n.startsWith(".")) continue
        val isDir = try {
          f.isDirectory
        } catch (t: Throwable) {
          false
        }
        if (isDir) {
          stack.add(f)
        } else if (n.lowercase().contains(needle)) {
          out.add(Entry(n, false, f.length(), f.lastModified(), f.absolutePath))
        }
      }
    }
    out.sortByDescending { it.modified }
    return out
  }

  fun categoryOf(name: String): Cat? = when (extOf(name)) {
    "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif" -> Cat.PHOTOS
    "mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts" -> Cat.VIDEOS
    "mp3", "wav", "m4a", "ogg", "flac", "aac", "opus", "amr", "mid" -> Cat.AUDIO
    "pdf", "doc", "docx", "odt", "rtf", "xls", "xlsx", "ods", "csv", "ppt", "pptx", "odp", "txt", "md" -> Cat.DOCS
    "apk", "apks", "xapk", "aab" -> Cat.APK
    "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "jar" -> Cat.ARCHIVES
    else -> null
  }
}
