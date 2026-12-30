package app.nakl

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

class WifiServer(private val dir: File, private val port: Int, val code: String) {

  private var socket: ServerSocket? = null

  @Volatile
  private var running = false

  fun start() {
    val ss = ServerSocket()
    ss.reuseAddress = true
    ss.bind(InetSocketAddress(port))
    socket = ss
    running = true
    Thread {
      while (running) {
        val client = try {
          ss.accept()
        } catch (t: Throwable) {
          null
        } ?: continue
        try {
          Thread { handle(client) }.start()
        } catch (t: Throwable) {
          try {
            client.close()
          } catch (ignored: Throwable) {
          }
        }
      }
    }.apply {
      isDaemon = true
      start()
    }
  }

  fun stop() {
    running = false
    try {
      socket?.close()
    } catch (t: Throwable) {
    }
  }

  private fun handle(c: Socket) {
    try {
      c.soTimeout = 20000
      val reader = c.getInputStream().bufferedReader()
      val requestLine = reader.readLine() ?: return
      while (true) {
        val line = reader.readLine() ?: break
        if (line.isEmpty()) break
      }
      val parts = requestLine.split(' ')
      if (parts.size < 2) return
      val target = parts[1]
      val query = if (target.contains('?')) target.substringAfter('?') else ""
      val params = HashMap<String, String>()
      for (kv in query.split('&')) {
        if (kv.isEmpty()) continue
        val i = kv.indexOf('=')
        if (i < 0) params[kv] = "" else params[kv.substring(0, i)] = URLDecoder.decode(kv.substring(i + 1), "UTF-8")
      }
      val given = params["code"] ?: ""
      val out: OutputStream = BufferedOutputStream(c.getOutputStream())
      if (given != code) {
        sendHtml(out, pairPage())
      } else {
        val path = target.substringBefore('?')
        when {
          path == "/" || path.isEmpty() -> sendHtml(out, indexHtml())
          path == "/api" -> sendJson(out, apiJson())
          path.startsWith("/f/") -> {
            val name = URLDecoder.decode(path.removePrefix("/f/"), "UTF-8")
            val f = File(dir, name)
            val ok = try {
              f.isFile && f.canonicalPath.startsWith(dir.canonicalPath)
            } catch (t: Throwable) {
              false
            }
            if (ok) sendFile(out, f) else send404(out)
          }
          else -> send404(out)
        }
      }
      out.flush()
    } catch (t: Throwable) {
    } finally {
      try {
        c.close()
      } catch (t: Throwable) {
      }
    }
  }

  private fun apiJson(): String {
    val arr = JSONArray()
    for (f in dir.listFiles() ?: emptyArray()) {
      if (!f.isFile) continue
      val o = JSONObject()
      o.put("name", f.name)
      o.put("size", f.length())
      arr.put(o)
    }
    return arr.toString()
  }

  private fun send404(out: OutputStream) {
    val body = "not found".toByteArray()
    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
    out.write(body)
  }

  private fun sendJson(out: OutputStream, json: String) {
    val body = json.toByteArray(Charsets.UTF_8)
    out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
    out.write(body)
  }

  private fun sendHtml(out: OutputStream, html: String) {
    val body = html.toByteArray(Charsets.UTF_8)
    out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
    out.write(body)
  }

  private fun sendFile(out: OutputStream, f: File) {
    val size = f.length()
    val name = f.name.replace("\"", "")
    out.write(
      ("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\n" +
        "Content-Length: $size\r\nContent-Disposition: attachment; filename=\"$name\"\r\n" +
        "Connection: close\r\n\r\n").toByteArray()
    )
    f.inputStream().use { it.copyTo(out) }
  }

  private fun pairPage(): String {
    val sb = StringBuilder()
    sb.append(page("Nakl"))
    sb.append("<h1>Nakl</h1><p>اكتب الكود اللي ظاهر على الموبايل</p>")
    sb.append("<form method=get action=/><input name=code inputmode=numeric placeholder=\"0000\" autofocus>")
    sb.append("<button type=submit>دخول</button></form></body></html>")
    return sb.toString()
  }

  private fun indexHtml(): String {
    val files = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()
    val sb = StringBuilder()
    sb.append(page("Nakl"))
    sb.append("<h1>Nakl</h1><p>").append(escape(dir.absolutePath)).append("</p>")
    if (files.isEmpty()) sb.append("<p>لا توجد ملفات</p>")
    for (f in files) {
      sb.append("<a href=\"/f/").append(escape(java.net.URLEncoder.encode(f.name, "UTF-8")))
        .append("?code=").append(code)
        .append("\"><b>").append(escape(f.name)).append("</b><span class=s>")
        .append(fmtSize(f.length())).append("</span></a>")
    }
    sb.append("</body></html>")
    return sb.toString()
  }

  private fun page(title: String): String = StringBuilder()
    .append("<!doctype html><html dir=rtl><head><meta charset=utf-8>")
    .append("<meta name=viewport content=\"width=device-width,initial-scale=1\">")
    .append("<title>").append(escape(title)).append("</title><style>")
    .append("body{background:#07080A;color:#F2F4F5;font-family:sans-serif;margin:0;padding:18px}")
    .append("h1{font-size:22px;margin:0 0 4px}p{color:#8C9499;font-size:13px;margin:0 0 18px}")
    .append("a{display:flex;justify-content:space-between;align-items:center;padding:14px 12px;")
    .append("background:#16191C;border-radius:16px;margin-bottom:8px;color:#F2F4F5;text-decoration:none}")
    .append("span.s{color:#8C9499;font-size:12px}")
    .append("input{width:100%;padding:14px;border-radius:14px;border:1px solid #232A30;background:#16191C;")
    .append("color:#F2F4F5;font-size:18px;text-align:center;margin-bottom:12px;box-sizing:border-box}")
    .append("button{width:100%;padding:16px;border:0;border-radius:26px;background:#35D07F;color:#04220F;")
    .append("font-size:16px;font-weight:bold}</style></head><body>")
    .toString()

  private fun escape(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
}
