package app.nakl
import kotlin.system.exitProcess

fun shell(cmd: Array<out String>): String {
  val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
  val out = p.inputStream.bufferedReader().readText()
  return if (p.waitFor() == 0) out else "ERR:$out"
}
class ShellService : IShell.Stub() {
  override fun run(cmd: Array<String>) = shell(cmd)
  override fun destroy() { exitProcess(0) }
}
