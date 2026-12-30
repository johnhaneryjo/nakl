package app.nakl

import com.github.junrar.Archive
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

data class ArchiveEntry(
  val path: String,
  val isDir: Boolean,
  val size: Long,
  val modified: Long
)

interface ArchiveSource {
  fun entries(): List<ArchiveEntry>
  fun extract(path: String, out: File)
  fun close()
}

class ZipArchiveSource(private val file: File) : ArchiveSource {
  private val zip = ZipFile(file)
  private val list: List<ArchiveEntry> by lazy {
    val out = ArrayList<ArchiveEntry>()
    val en = zip.entries()
    while (en.hasMoreElements()) {
      val e = en.nextElement()
      val name = e.name.replace('\\', '/').trimEnd('/')
      if (name.isEmpty()) continue
      out.add(ArchiveEntry(name, e.isDirectory, if (e.isDirectory) 0L else e.size, e.time))
    }
    out
  }

  override fun entries(): List<ArchiveEntry> = list

  override fun extract(path: String, out: File) {
    val key = path.trimEnd('/')
    var e = zip.getEntry(key)
    if (e == null) e = zip.getEntry("$key/")
    if (e == null) throw IOException("missing entry")
    if (e.isDirectory) {
      out.mkdirs()
      return
    }
    out.parentFile?.mkdirs()
    zip.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it) } }
  }

  override fun close() {
    try {
      zip.close()
    } catch (t: Throwable) {
    }
  }
}

class RarArchiveSource(private val file: File) : ArchiveSource {
  private val archive = Archive(file)
  private val list: List<ArchiveEntry> by lazy {
    val out = ArrayList<ArchiveEntry>()
    for (h in archive.fileHeaders) {
      val name = h.fileName.replace('\\', '/').trimEnd('/')
      if (name.isEmpty()) continue
      out.add(
        ArchiveEntry(
          name,
          h.isDirectory,
          if (h.isDirectory) 0L else h.fullUnpackSize,
          h.mTime?.time ?: 0L
        )
      )
    }
    out
  }

  override fun entries(): List<ArchiveEntry> = list

  override fun extract(path: String, out: File) {
    val key = path.trimEnd('/')
    val h = archive.fileHeaders.firstOrNull { it.fileName.replace('\\', '/').trimEnd('/') == key }
      ?: throw IOException("missing entry")
    if (h.isDirectory) {
      out.mkdirs()
      return
    }
    out.parentFile?.mkdirs()
    out.outputStream().use { archive.extractFile(h, it) }
  }

  override fun close() {
    try {
      archive.close()
    } catch (t: Throwable) {
    }
  }
}

fun openArchive(file: File): ArchiveSource {
  val n = file.name.lowercase()
  return if (n.endsWith(".rar")) RarArchiveSource(file) else ZipArchiveSource(file)
}

fun isArchiveName(name: String): Boolean {
  val n = name.lowercase()
  return n.endsWith(".zip") || n.endsWith(".rar")
}
