package app.nakl

import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * Settings, in the same language as the rest of the app: near-black background,
 * one rounded card per section, a right-aligned header with a small icon, and each
 * row carrying its label and description on the start edge with its control at the
 * opposite end.
 */
class SettingsActivity : AppCompatActivity() {

  private lateinit var prefs: SharedPreferences
  private lateinit var body: LinearLayout

  private val accents = intArrayOf(
    0xFF35D07F.toInt(), 0xFF4FA8FF.toInt(), 0xFFA78BFA.toInt(),
    0xFFF59E0B.toInt(), 0xFFF472B6.toInt()
  )

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    prefs = getSharedPreferences("nakl", MODE_PRIVATE)
    window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
    setContentView(root())
    fill()
  }

  private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

  private fun root(): View {
    val page = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setBackgroundColor(getColor(R.color.nakl_surface))
      layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val bar = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(8f), dp(18f), dp(18f), dp(10f))
    }
    bar.addView(ImageButton(this).apply {
      setImageResource(R.drawable.ic_arrow_back)
      imageTintList = ColorStateList.valueOf(getColor(R.color.text_primary))
      background = null
      setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
      contentDescription = getString(R.string.settings)
      setOnClickListener { finish() }
    })
    bar.addView(TextView(this).apply {
      text = getString(R.string.settings)
      textSize = 26f
      setTextColor(getColor(R.color.text_primary))
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      gravity = Gravity.END
      layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    })
    page.addView(bar)

    body = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(0, 0, 0, dp(28f))
    }
    page.addView(ScrollView(this).apply {
      isFillViewport = true
      addView(body)
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
      )
    })
    return page
  }

  private fun fill() {
    body.removeAllViews()
    body.addView(
      section(R.string.settings_appearance, R.drawable.ic_settings, listOf(
        chevronRow(R.string.accent, R.string.settings_accent_sub) { accentDialog() }
      ))
    )
    body.addView(
      section(R.string.settings_browsing, R.drawable.ic_folder, listOf(
        switchRow(
          R.string.show_hidden, R.string.settings_hidden_sub,
          prefs.getBoolean("hidden", false)
        ) { on ->
          prefs.edit().putBoolean("hidden", on).apply()
        }
      ))
    )
    body.addView(
      section(R.string.settings_storage, R.drawable.ic_sdcard, listOf(
        chevronRow(R.string.settings_cache, R.string.settings_cache_sub) { clearThumbs() }
      ))
    )
    body.addView(
      section(R.string.shizuku_state, R.drawable.ic_shizuku, listOf(
        chevronRow(R.string.shizuku_permission, R.string.settings_shizuku_sub) { shizukuDialog() }
      ))
    )
    body.addView(
      section(R.string.settings_updates, R.drawable.ic_refresh, listOf(
        chevronRow(R.string.settings_check_updates, R.string.settings_check_updates_sub) { checkUpdates() }
      ))
    )
    body.addView(
      section(R.string.settings_about, R.drawable.ic_info, listOf(
        plainRow(R.string.settings_version, BuildConfig.VERSION_NAME)
      ))
    )
  }

  // ---------------- rows ----------------

  private fun section(titleRes: Int, iconRes: Int, rows: List<View>): View {
    val wrap = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(14f), dp(16f), dp(14f), dp(2f))
    }
    val head = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(10f), 0, dp(10f), dp(8f))
    }
    head.addView(ImageView(this).apply {
      setImageResource(iconRes)
      imageTintList = ColorStateList.valueOf(getColor(R.color.text_secondary))
      layoutParams = LinearLayout.LayoutParams(dp(18f), dp(18f))
    })
    head.addView(TextView(this).apply {
      text = getString(titleRes)
      textSize = 14f
      setTextColor(getColor(R.color.text_primary))
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      gravity = Gravity.END
      layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    })
    wrap.addView(head)

    val card = MaterialCardView(this).apply {
      setCardBackgroundColor(getColor(R.color.card_bg))
      radius = dp(24f).toFloat()
      cardElevation = 0f
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
      )
    }
    val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    rows.forEachIndexed { i, r ->
      if (i > 0) inner.addView(View(this).apply {
        setBackgroundColor(getColor(R.color.track))
        layoutParams = LinearLayout.LayoutParams(
          LinearLayout.LayoutParams.MATCH_PARENT, dp(0.6f).toInt()
        ).apply { marginStart = dp(18f); marginEnd = dp(18f) }
      })
      inner.addView(r)
    }
    card.addView(inner)
    wrap.addView(card)
    return wrap
  }

  private fun rowShell(titleRes: Int, sub: String?, control: View): LinearLayout {
    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(18f), dp(14f), dp(18f), dp(14f))
      minimumHeight = dp(66f)
    }
    val labels = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }
    labels.addView(TextView(this).apply {
      text = getString(titleRes)
      textSize = 15f
      setTextColor(getColor(R.color.text_primary))
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      gravity = Gravity.END
    })
    if (!sub.isNullOrBlank()) labels.addView(TextView(this).apply {
      text = sub
      textSize = 12f
      setTextColor(getColor(R.color.text_secondary))
      gravity = Gravity.END
      setPadding(0, dp(3f), 0, 0)
    })
    row.addView(labels)
    row.addView(control)
    return row
  }

  private fun iconBox(iconRes: Int, tint: Int): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    gravity = Gravity.CENTER
    background = GradientDrawable().apply {
      cornerRadius = dp(12f).toFloat()
      setColor(getColor(R.color.card_bg2))
    }
    layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { marginStart = dp(14f) }
    addView(ImageView(this@SettingsActivity).apply {
      setImageResource(iconRes)
      imageTintList = ColorStateList.valueOf(getColor(tint))
      layoutParams = LinearLayout.LayoutParams(dp(20f), dp(20f))
    })
  }

  private fun switchRow(titleRes: Int, subRes: Int, checked: Boolean, onChange: (Boolean) -> Unit): View {
    val sw = MaterialSwitch(this).apply {
      isChecked = checked
      thumbTintList = ColorStateList.valueOf(getColor(R.color.nakl_blue_light))
      trackTintList = ColorStateList.valueOf(getColor(R.color.nakl_blue_dark))
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
      ).apply { marginStart = dp(12f) }
      setOnCheckedChangeListener { _, on -> onChange(on) }
    }
    return rowShell(titleRes, getString(subRes), sw)
  }

  private fun chevronRow(titleRes: Int, subRes: Int, onClick: () -> Unit): View {
    val row = rowShell(titleRes, getString(subRes), iconBox(R.drawable.ic_chevron, R.color.text_secondary))
    row.isClickable = true
    row.isFocusable = true
    row.background = getDrawable(R.drawable.bg_row_ripple)
    row.setOnClickListener { onClick() }
    return row
  }

  private fun plainRow(titleRes: Int, value: String): View =
    rowShell(titleRes, value, View(this))

  // ---------------- actions ----------------

  private fun accentDialog() {
    val current = prefs.getInt("accent", 0)
    val picker = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(dp(24f), dp(18f), dp(24f), dp(8f))
      layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val dots = ArrayList<View>()
    for ((i, c) in accents.withIndex()) {
      val dot = View(this)
      dot.layoutParams = LinearLayout.LayoutParams(dp(36f), dp(36f)).apply { marginStart = dp(10f) }
      dot.background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(c)
        if (i == current) setStroke(dp(3f), 0xFFFFFFFF.toInt())
      }
      dot.setOnClickListener {
        prefs.edit().putInt("accent", i).apply()
        dots.forEachIndexed { j, v ->
          (v.background as? GradientDrawable)?.setStroke(if (j == i) dp(3f) else 0, 0xFFFFFFFF.toInt())
        }
      }
      dots.add(dot)
      picker.addView(dot)
    }
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.accent)
      .setView(picker)
      .setPositiveButton(R.string.ok, null)
      .show()
  }

  private fun clearThumbs() {
    var freed = 0L
    try {
      val dir = java.io.File(cacheDir, "thumbs")
      if (dir.exists()) {
        dir.listFiles()?.forEach { f -> freed += f.length(); f.delete() }
      }
      cacheDir.listFiles()?.forEach { f ->
        if (f.isDirectory && f.name.startsWith("thumb")) {
          f.listFiles()?.forEach { k -> freed += k.length(); k.delete() }
        }
      }
    } catch (t: Throwable) {
    }
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.settings_cache)
      .setMessage(getString(R.string.settings_cache_done))
      .setPositiveButton(R.string.ok, null)
      .show()
  }

  private fun shizukuDialog() {
    val installed = try {
      packageManager.getPackageInfo("moe.shizuku.privileged.api", 0) != null
    } catch (t: Throwable) {
      false
    }
    val running = try {
      rikka.shizuku.Shizuku.pingBinder()
    } catch (t: Throwable) {
      false
    }
    val granted = try {
      running && rikka.shizuku.Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
      false
    }
    val msg = buildString {
      append(getString(R.string.shizuku_installed)).append(": ").append(if (installed) "أيوه" else "لأ").append('\n')
      append(getString(R.string.shizuku_running)).append(": ").append(if (running) "أيوه" else "لأ").append('\n')
      append(getString(R.string.shizuku_permission)).append(": ").append(if (granted) "ممنوحة" else "مش ممنوحة")
    }
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.shizuku_state)
      .setMessage(msg)
      .setPositiveButton(R.string.ok, null)
      .show()
  }

  private fun checkUpdates() {
    MaterialAlertDialogBuilder(this)
      .setTitle(R.string.settings_check_updates)
      .setMessage(getString(R.string.settings_check_updates_hint, BuildConfig.VERSION_NAME))
      .setPositiveButton(R.string.ok, null)
      .show()
  }
}
