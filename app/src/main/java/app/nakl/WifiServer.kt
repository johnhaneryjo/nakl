package app.nakl

import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

class WifiServer(private val dir: File, private val port: Int) {

  private var socket: ServerSocket? = null
  private var thread: Thread? = null

  @Volatile
  private var running = false

  fun start() {
    val ss = ServerSocket()
    ss.reuseAddress = true
    ss.bind(InetSocketAddress(port))
    socket = ss
    running = true
    thread = Thread {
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
      c.soTimeout = 15000
      val input: InputStream = c.getInputStream()
      val reader = input.bufferedReader()
      val requestLine = reader.readLine() ?: return
      while (true) {
        val line = reader.readLine() ?: break
        if (line.isEmpty()) break
      }
      val parts = requestLine.split(' ')
      if (parts.size < 2) return
      val path = parts[1]
      val out: OutputStream = BufferedOutputStream(c.getOutputStream())
      when {
        path == "/" || path.startsWith("/?") -> sendHtml(out, indexHtml())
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
      out.flush()
    } catch (t: Throwable) {
    } finally {
      try {
        c.close()
      } catch (t: Throwable) {
      }
    }
  }

  private fun send404(out: OutputStream) {
    val body = "not found".toByteArray()
    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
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

  private fun indexHtml(): String {
    val files = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()
    val sb = StringBuilder()
    sb.append("<!doctype html><html dir=rtl><head><meta charset=utf-8>")
    sb.append("<meta name=viewport content=\"width=device-width,initial-scale=1\">")
    sb.append("<title>Nakl</title><style>")
    sb.append("body{background:#0B0E12;color:#E8EAED;font-family:sans-serif;margin:0;padding:18px}")
    sb.append("h1{font-size:20px;margin:0 0 4px}p{color:#98A2B0;font-size:13px;margin:0 0 18px}")
    sb.append("a{display:flex;justify-content:space-between;align-items:center;padding:14px 12px;")
    sb.append("background:#161C24;border-radius:14px;margin-bottom:8px;color:#E8EAED;text-decoration:none}")
    sb.append("span.s{color:#98A2B0;font-size:12px}</style></head><body>")
    sb.append("<h1>Nakl</h1><p>").append(escape(dir.absolutePath)).append("</p>")
    if (files.isEmpty()) sb.append("<p>لا توجد ملفات</p>")
    for (f in files) {
      sb.append("<a href=\"/f/").append(escape(java.net.URLEncoder.encode(f.name, "UTF-8")))
        .append("\"><b>").append(escape(f.name)).append("</b><span class=s>")
        .append(fmtSize(f.length())).append("</span></a>")
    }
    sb.append("</body></html>")
    return sb.toString()
  }

  private fun escape(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
}
