package com.myform.ai.backend

import com.myform.ai.domain.api.VideoHit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Finds exercise videos. The YouTube key stays on the server, like the Anthropic key. */
interface VideoSearcher {
    suspend fun search(query: String): List<VideoHit>
}

class VideoSearchUnavailableException(message: String) : Exception(message)

/**
 * YouTube Data API v3 `search.list`. Only embeddable videos are requested, so every result can be
 * played inside the app with YouTube's official player. Costs 100 quota units per call; the free
 * daily quota is 10,000 units, so results are cached in memory for a day.
 */
class YouTubeSearcher(
    private val apiKey: String,
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
    private val clock: () -> Long = System::currentTimeMillis,
) : VideoSearcher {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<VideoHit>>>()
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun search(query: String): List<VideoHit> {
        val key = query.trim().lowercase()
        cache[key]?.let { (at, hits) -> if (clock() - at < 86_400_000) return hits }
        val url = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&videoEmbeddable=true" +
            "&maxResults=6&safeSearch=strict&relevanceLanguage=en&q=${enc(query)}&key=${enc(apiKey)}"
        val response = withContext(Dispatchers.IO) {
            http.send(HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(15)).GET().build(), HttpResponse.BodyHandlers.ofString())
        }
        if (response.statusCode() != 200) throw VideoSearchUnavailableException("YouTube returned HTTP ${response.statusCode()}")
        val hits = parse(response.body())
        cache[key] = clock() to hits
        return hits
    }

    fun parse(body: String): List<VideoHit> =
        json.parseToJsonElement(body).jsonObject["items"]?.jsonArray.orEmpty().mapNotNull { item ->
            val o = item.jsonObject
            val id = (o["id"] as? JsonObject)?.get("videoId")?.jsonPrimitive?.content ?: return@mapNotNull null
            val snippet = o["snippet"] as? JsonObject
            VideoHit(
                videoId = id,
                title = unescape(snippet?.get("title")?.jsonPrimitive?.content.orEmpty()),
                channel = unescape(snippet?.get("channelTitle")?.jsonPrimitive?.content.orEmpty()),
            )
        }.filter { VIDEO_ID.matches(it.videoId) }

    private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8)

    // search.list returns HTML-escaped titles.
    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")

    companion object {
        val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    }
}
