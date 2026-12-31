package com.example.thesuzettetime

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/** One request seen by [FakeServer]. */
data class SeenRequest(val method: String, val path: String, val authorization: String?, val headers: Map<String, List<String>>, val body: String)

/** Local HTTP server standing in for the Suzette server (JDK only, no extra dependency). */
class FakeServer(
    /** Serves requests in parallel when set; by default they are served one at a time. */
    executor: java.util.concurrent.Executor? = null,
    private val routes: (SeenRequest) -> Pair<Int, ByteArray>,
) {
    val requests = CopyOnWriteArrayList<SeenRequest>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            val req = SeenRequest(
                ex.requestMethod, ex.requestURI.toString(), ex.requestHeaders.getFirst("Authorization"),
                ex.requestHeaders.toMap(), ex.requestBody.readBytes().toString(Charsets.UTF_8),
            )
            requests += req
            val (code, body) = routes(req)
            ex.sendResponseHeaders(code, if (body.isEmpty()) -1 else body.size.toLong())
            if (body.isNotEmpty()) ex.responseBody.use { it.write(body) } else ex.close()
        }
        this.executor = executor
        start()
    }
    val url: String get() = "http://127.0.0.1:${server.address.port}"
    fun stop() = server.stop(0)
}

/** Sample edition text (the shared contract example), with an optional date. */
fun sampleEditionText(date: String = "2026-12-03"): String =
    FakeServer::class.java.classLoader!!.getResourceAsStream("edition-exemple.json")!!.bufferedReader().readText()
        .replace("\"date\": \"2026-12-03\"", "\"date\": \"$date\"")
