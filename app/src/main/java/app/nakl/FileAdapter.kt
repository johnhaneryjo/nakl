package app.nakl

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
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
import com.google.android.material.card.MaterialCardView
import java.io.File
import java.util.concurrent.Executors

class FileAdapter(
  private val onClick: (Entry) -> Unit,
  private val onLongClick: (Entry) -> Unit,
  private val onSelectionChanged: (Int) -> Unit
) : RecyclerView.Adapter<FileAdapter.VH>() {

  private val items = ArrayList<Entry>()
  private val selected = LinkedHashSet<String>()
  private val thumbs = LruCache<String, Bitmap>(140)
  private val thumbExec = Executors.newFixedThreadPool(3)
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
    val tile: MaterialCardView = v.findViewById(R.id.tile)
    val icon: ImageView = v.findViewById(R.id.icon)
    val name: TextView = v.findViewById(R.id.name)
    val sub: TextView = v.findViewById(R.id.sub)
  }

  override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
    VH(LayoutInflater.from(parent.context).inflate(R.layout.item_grid, parent, false))

  override fun getItemCount(): Int = items.size

  override fun onBindViewHolder(h: VH, position: Int) {
    val e = items[position]
    val ctx = h.itemView.context
    h.name.text = if (e.isUp) ".." else e.name
    h.sub.text = when {
      e.isUp -> ""
      e.isDir -> when {
        e.children == 0 -> ctx.getString(R.string.folder_empty)
        e.children > 0 -> ctx.getString(R.string.items_count_dir, e.children)
        else -> ctx.getString(R.string.folder)
      }
      else -> fmtSize(e.size)
    }

    val base = if (e.isUp) ContextCompat.getColor(ctx, R.color.text_secondary)
    else ContextCompat.getColor(ctx, colorFor(e))

    val kind = extOf(e.name)
    val media = !e.isUp && !e.isDir && (kind in IMAGE_EXT || kind in VIDEO_EXT)
    val cached = if (media) thumbs.get(e.path) else null

    h.icon.setPadding(if (media) 0 else 18, if (media) 0 else 18, if (media) 0 else 18, if (media) 0 else 18)
    h.icon.scaleType = if (media) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.CENTER_INSIDE
    if (cached != null) {
      h.icon.setImageBitmap(cached)
      h.icon.imageTintList = null
    } else {
      h.icon.setImageResource(if (e.isUp) R.drawable.ic_arrow_up else iconFor(e))
      h.icon.imageTintList = ColorStateList.valueOf(base)
      if (media) {
        h.icon.tag = e.path
        val isVideo = kind in VIDEO_EXT
        thumbExec.execute {
          val bmp = try {
            if (isVideo) android.media.ThumbnailUtils.createVideoThumbnail(File(e.path), Size(256, 256), null)
            else android.media.ThumbnailUtils.createImageThumbnail(File(e.path), Size(256, 256), null)
          } catch (t: Throwable) {
            null
          }
          if (bmp != null) main.post {
            if (h.icon.tag == e.path) {
              thumbs.put(e.path, bmp)
              h.icon.setPadding(0, 0, 0, 0)
              h.icon.scaleType = ImageView.ScaleType.CENTER_CROP
              h.icon.setImageBitmap(bmp)
              h.icon.imageTintList = null
            }
          }
        }
      }
    }

    val sel = selected.contains(e.path)
    h.tile.strokeWidth = if (sel) dp(ctx, 2) else 0
    h.tile.strokeColor = ContextCompat.getColor(ctx, R.color.nakl_blue)
    h.tile.setCardBackgroundColor(
      ContextCompat.getColor(ctx, if (sel) R.color.sel_bg else R.color.card_bg2)
    )

    val tap = View.OnClickListener {
      if (selectionMode) toggle(e) else onClick(e)
    }
    val hold = View.OnLongClickListener {
      if (selectionMode) toggle(e) else onLongClick(e)
      true
    }
    h.itemView.setOnClickListener(tap)
    h.itemView.setOnLongClickListener(hold)
    h.tile.setOnClickListener(tap)
    h.tile.setOnLongClickListener(hold)
  }

  private fun dp(ctx: android.content.Context, v: Int): Int =
    (v * ctx.resources.displayMetrics.density).toInt()

  companion object {
    val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
    val VIDEO_EXT = setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v")
  }
}
