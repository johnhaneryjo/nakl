package app.nakl

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

class FileAdapter(
  private val onClick: (Entry) -> Unit,
  private val onLongClick: (Entry) -> Unit
) : RecyclerView.Adapter<FileAdapter.VH>() {

  private val items = ArrayList<Entry>()

  fun submit(list: List<Entry>) {
    items.clear()
    items.addAll(list)
    notifyDataSetChanged()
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
    h.icon.setImageResource(if (e.isUp) R.drawable.ic_arrow_up else iconFor(e))
    val color = if (e.isUp) R.color.text_secondary else colorFor(e)
    h.icon.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, color))
    h.itemView.setOnClickListener { onClick(e) }
    h.itemView.setOnLongClickListener { onLongClick(e); true }
  }
}
