package app.nakl

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Cat(val labelRes: Int, val iconRes: Int, val colorRes: Int) {
  PHOTOS(R.string.cat_photos, R.drawable.ic_image, R.color.tint_image),
  VIDEOS(R.string.cat_videos, R.drawable.ic_video, R.color.tint_video),
  AUDIO(R.string.cat_audio, R.drawable.ic_audio, R.color.tint_audio),
  DOCS(R.string.cat_docs, R.drawable.ic_doc, R.color.tint_doc),
  APK(R.string.cat_apk, R.drawable.ic_apk, R.color.tint_apk),
  ARCHIVES(R.string.cat_archives, R.drawable.ic_zip, R.color.tint_zip),
  APPS(R.string.cat_apps, R.drawable.ic_apps, R.color.tint_folder)
}

fun fmtSizeShort(bytes: Long): String = when {
  bytes <= 0L -> "0"
  bytes < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
  bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.0f MB", bytes / 1048576.0)
  bytes < 1024L * 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f GB", bytes / 1073741824.0)
  else -> String.format(Locale.US, "%.2f TB", bytes / 1099511627776.0)
}

data class Entry(
  val name: String,
  val isDir: Boolean,
  val size: Long,
  val modified: Long,
  val path: String,
  val children: Int = -1,
  val isUp: Boolean = false
)

fun fmtSize(bytes: Long): String = when {
  bytes <= 0L -> "—"
  bytes < 1024L -> "$bytes B"
  bytes < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
  bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
  else -> String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
}

fun fmtDateShort(ms: Long): String =
  if (ms <= 0L) "" else SimpleDateFormat("d MMM", Locale.US).format(Date(ms))

fun fmtDate(ms: Long): String =
  if (ms <= 0L) "—" else SimpleDateFormat("d MMM yyyy · HH:mm", Locale.US).format(Date(ms))

fun extOf(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.US)

fun iconFor(e: Entry): Int {
  if (e.isDir) return R.drawable.ic_folder
  return when (extOf(e.name)) {
    "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif" -> R.drawable.ic_image
    "mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts" -> R.drawable.ic_video
    "mp3", "wav", "m4a", "ogg", "flac", "aac", "opus", "amr", "mid" -> R.drawable.ic_audio
    "pdf" -> R.drawable.ic_pdf
    "doc", "docx", "odt", "rtf", "pages", "xls", "xlsx", "ods", "csv", "ppt", "pptx", "odp" -> R.drawable.ic_doc
    "apk", "apks", "xapk", "aab" -> R.drawable.ic_apk
    "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "jar" -> R.drawable.ic_zip
    "txt", "md", "log", "json", "xml", "html", "htm", "kt", "java", "js", "py", "yml", "yaml", "ini", "conf", "sh", "properties" -> R.drawable.ic_text
    else -> R.drawable.ic_file
  }
}

fun colorFor(e: Entry): Int {
  if (e.isDir) return R.color.tint_folder
  return when (extOf(e.name)) {
    "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif" -> R.color.tint_image
    "mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts" -> R.color.tint_video
    "mp3", "wav", "m4a", "ogg", "flac", "aac", "opus", "amr", "mid" -> R.color.tint_audio
    "pdf" -> R.color.tint_pdf
    "doc", "docx", "odt", "rtf", "pages", "xls", "xlsx", "ods", "csv", "ppt", "pptx", "odp" -> R.color.tint_doc
    "apk", "apks", "xapk", "aab" -> R.color.tint_apk
    "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "jar" -> R.color.tint_zip
    "txt", "md", "log", "json", "xml", "html", "htm", "kt", "java", "js", "py", "yml", "yaml", "ini", "conf", "sh", "properties" -> R.color.tint_text
    else -> R.color.tint_file
  }
}

fun typeLabel(e: Entry): String {
  if (e.isDir) return "فولدر"
  val x = extOf(e.name)
  return if (x.isEmpty()) "ملف" else x.uppercase(Locale.US)
}
