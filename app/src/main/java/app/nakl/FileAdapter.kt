package app.nakl

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.Size
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.util.concurrent.Executors

class FileAdapter(
  private val onClick: (Entry) -> Unit,
  private val onLongClick: (Entry) -> Unit,
  private val onSelectionChanged: (Int) -> Unit
) : RecyclerView.Adapter<FileAdapter.VH>() {

  private val items = ArrayList<Entry>()
  private val selected = LinkedHashSet<String>()
  private val thumbs = LruCache<String, Bitmap>(120)
  private val thumbExec = Executors.newFixedThreadPool(2)
  private val main = Handler(Looper.getMainLooper())

  var selectionMode = false
    private set

  fun submit(list: List<Entry>) {
    items.clear()
    items.addAll(list)
    selected.clear()
    selectionMode = false
    notifyDataSetChanged()
  }

  fun selectedEntries(): List<Entry> = items.filter { selected.contains(it.path) }

  fun isSelected(e: Entry): Boolean = selected.contains(e.path)

  fun startSelection(e: Entry) {
    if (e.isUp) return
    selectionMode = true
    selected.add(e.path)
    notifyDataSetChanged()
    onSelectionChanged(selected.size)
  }

  fun toggle(e: Entry) {
    if (e.isUp) return
    if (selected.contains(e.path)) selected.remove(e.path) else selected.add(e.path)
    if (selected.isEmpty()) selectionMode = false
    notifyDataSetChanged()
    onSelectionChanged(selected.size)
  }

  fun clearSelection() {
    val was = selectionMode || selected.isNotEmpty()
    selectionMode = false
    selected.clear()
    if (was) {
      notifyDataSetChanged()
      onSelectionChanged(0)
    }
  }

  class VH(v: View) : RecyclerView.ViewHolder(v) {
    val icon: ImageView = v.findViewById(R.id.icon)
    val name: TextView = v.findViewById(R.id.name)
    val sub: TextView = v.findViewById(R.id.sub)
    val date: TextView = v.findViewById(R.id.date)
  }

  override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
    VH(LayoutInflater.from(parent.context).inflate(R.layout.item_file, parent, false))

  override fun getItemCount(): Int = items.size

  override fun onBindViewHolder(h: VH, position: Int) {
    val e = items[position]
    val ctx = h.itemView.context
    h.name.text = e.name
    h.sub.text = when {
      e.isUp -> ""
      e.isDir -> when {
        e.children == 0 -> ctx.getString(R.string.folder_empty)
        e.children > 0 -> ctx.getString(R.string.items_count_dir, e.children)
        else -> ctx.getString(R.string.folder)
      }
      else -> fmtSize(e.size)
    }
    h.date.text = if (e.isUp) "" else fmtDateShort(e.modified)

    val base = if (e.isUp) ContextCompat.getColor(ctx, R.color.text_secondary)
    else ContextCompat.getColor(ctx, colorFor(e))

    val isImage = !e.isUp && !e.isDir && extOf(e.name) in IMAGE_EXT
    val cached = if (isImage) thumbs.get(e.path) else null
    if (cached != null) {
      h.icon.setImageBitmap(cached)
      h.icon.imageTintList = null
    } else {
      h.icon.setImageResource(if (e.isUp) R.drawable.ic_arrow_up else iconFor(e))
      h.icon.imageTintList = ColorStateList.valueOf(base)
      if (isImage) {
        h.icon.tag = e.path
        thumbExec.execute {
          val bmp = try {
            android.media.ThumbnailUtils.createImageThumbnail(File(e.path), Size(128, 128), null)
          } catch (t: Throwable) {
            null
          }
          if (bmp != null) main.post {
            if (h.icon.tag == e.path) {
              thumbs.put(e.path, bmp)
              h.icon.setImageBitmap(bmp)
              h.icon.imageTintList = null
            }
          }
        }
      }
    }

    val sel = selected.contains(e.path)
    h.itemView.setBackgroundColor(
      if (sel) ContextCompat.getColor(ctx, R.color.sel_bg) else android.graphics.Color.TRANSPARENT
    )

    h.itemView.setOnClickListener {
      if (selectionMode) toggle(e) else onClick(e)
    }
    h.itemView.setOnLongClickListener {
      if (selectionMode) toggle(e) else onLongClick(e)
      true
    }
  }

  companion object {
    val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
  }
}
