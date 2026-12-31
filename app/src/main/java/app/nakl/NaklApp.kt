package app.nakl

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider

/**
 * Shizuku only hands the binder to a process that asks for it. The ShizukuProvider
 * does that once when the process starts, but if Shizuku was not running at that
 * moment the app is left with no binder and every later call (pingBinder,
 * requestPermission) fails silently. So ask again on every cold start.
 */
object ShizukuBoot {
  const val MANAGER = "moe.shizuku.privileged.api"

  @Volatile var lastError: String? = null

  fun installed(ctx: Context): Boolean = try {
    ctx.packageManager.getPackageInfo(MANAGER, 0) != null
  } catch (t: Throwable) {
    false
  }

  fun ping(): Boolean = try {
    Shizuku.pingBinder()
  } catch (t: Throwable) {
    false
  }

  fun granted(): Boolean = try {
    ping() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
  } catch (t: Throwable) {
    false
  }

  fun fetchBinder(ctx: Context) {
    try {
      if (!ping()) ShizukuProvider.requestBinderForNonProviderProcess(ctx)
    } catch (t: Throwable) {
      lastError = t.message ?: t.toString()
    }
  }
}

class NaklApp : Application() {
  override fun onCreate() {
    super.onCreate()
    ShizukuBoot.fetchBinder(this)
  }
}
