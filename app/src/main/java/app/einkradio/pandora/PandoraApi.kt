package app.einkradio.pandora

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class PandoraException(message: String, val code: Int = -1) : Exception(message)

data class Station(
    val token: String,
    val name: String,
    val isQuickMix: Boolean = false,
    val isThumbprint: Boolean = false,
    val isShared: Boolean = false,
    val artUrl: String? = null,
) {
    val isSpecial: Boolean get() = isQuickMix || isThumbprint
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    /** The album art URL Pandora gave for this song, if any. */
    val artUrl: String?,
    /** Art URLs to try in order: larger renditions first, then the originals, then the station's art. */
    val artUrls: List<String>,
    val audioUrl: String,
    /** The station this song was queued from, so it can be rated after the station changes. */
    val stationToken: String? = null,
    /** Pandora's own rating for the song: 1 if it is already thumbed up, otherwise 0. */
    val rating: Int = 0,
    /** Pandora's web page for the song, if it gave one; used when sharing. */
    val shareUrl: String? = null,
    /** The stream's media type, which a cast device needs to be told. */
    val mimeType: String = "audio/mp4",
) {
    /**
     * Identifies a song by artist and title, the same on every station. Pandora gives each play a
     * fresh track token, so ratings (which belong to the song) can't be matched on that.
     */
    val ratingKey: String get() = "${simplify(artist)}|${simplify(title)}"

    /** What to send when sharing the song: title, artist, album, the station and Pandora's link if known. */
    fun shareText(stationName: String?): String = buildString {
        append("♪ ").append(title)
        if (artist.isNotBlank()) append(" — ").append(artist)
        if (album.isNotBlank()) append("\nAlbum: ").append(album)
        if (!stationName.isNullOrBlank()) append("\nStation: ").append(stationName)
        append("\nHeard on Pandora")
        shareUrl?.let { append('\n').append(it) }
    }

    /**
     * The track token Pandora knows this play by. A replayed copy carries a "replay:N:" prefix on its id
     * so the queue can tell it apart; Pandora needs the original token.
     */
    val pandoraToken: String get() = if (id.startsWith("replay:")) id.removePrefix("replay:").substringAfter(':') else id

    companion object {
        private val BRACKETS = Regex("[(\\[][^)\\]]*[)\\]]")
        private val FEATURING = Regex("\\b(feat|featuring|ft)\\b.*")

        /**
         * Reduces an artist or title to its letters and digits, without bracketed notes such as "(Holiday)" or
         * "(Remastered)" or a "feat." tail. Pandora words the same song slightly differently in a playlist and
         * in the list of rated songs, and an exact match would miss the rating.
         */
        fun simplify(text: String): String {
            val lower = text.lowercase()
            val core = lower.replace(BRACKETS, " ").replace(FEATURING, "").filter { it.isLetterOrDigit() }
            return core.ifEmpty { lower.filter { it.isLetterOrDigit() } }
        }
    }
}

/** The songs thumbed up and down on one station. A track's [Track.id] here is its feedback id. */
class Feedback(val up: List<Track>, val down: List<Track>)

/** One piece of music a station is built from: an artist, a song or a genre. */
data class Seed(val id: String, val name: String, val subtitle: String?, val artUrl: String?)

/** What the station screen shows: its seeds, its thumbs, and when it was created (ms since epoch). */
class StationDetail(val seeds: List<Seed>, val feedback: Feedback, val created: Long?)

enum class HitKind { ARTIST, SONG, GENRE }

data class SearchHit(val token: String, val title: String, val subtitle: String?, val kind: HitKind)

class SearchResults(val artists: List<SearchHit>, val songs: List<SearchHit>, val genres: List<SearchHit>) {
    val isEmpty: Boolean get() = artists.isEmpty() && songs.isEmpty() && genres.isEmpty()
}

/**
 * Client for Pandora's unofficial JSON v5 API (see http://6xq.net/playground/pandora-apidoc/json/).
 * Blocking; call from a background dispatcher.
 */
class PandoraApi {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private var partnerId: String? = null
    private var partnerToken: String? = null
    private var userId: String? = null
    private var userToken: String? = null
    private var timeOffset = 0L

    private var savedUser: String? = null
    private var savedPass: String? = null

    @Synchronized
    fun login(username: String, password: String) {
        savedUser = username
        savedPass = password
        partnerId = null
        partnerToken = null
        userId = null
        userToken = null

        val partner = call(
            "auth.partnerLogin",
            JSONObject()
                .put("username", PARTNER_USER)
                .put("password", PARTNER_PASS)
                .put("deviceModel", DEVICE_MODEL)
                .put("version", "5"),
            encrypted = false,
        )
        partnerId = partner.getString("partnerId")
        partnerToken = partner.getString("partnerAuthToken")

        // The decrypted sync time is 4 bytes of garbage followed by 10 digits of unix time.
        val pandoraTime = String(decrypt(partner.getString("syncTime")), Charsets.ISO_8859_1)
            .substring(4, 14).toLong()
        timeOffset = pandoraTime - System.currentTimeMillis() / 1000

        val user = call(
            "auth.userLogin",
            JSONObject()
                .put("loginType", "user")
                .put("username", username)
                .put("password", password)
                .put("returnIsSubscriber", true),
        )
        userId = user.getString("userId")
        userToken = user.getString("userAuthToken")
    }

    fun getStations(): List<Station> = authed {
        val stations = call("user.getStationList", JSONObject().put("includeStationArtUrl", true))
            .getJSONArray("stations")
        (0 until stations.length()).map {
            val s = stations.getJSONObject(it)
            val name = s.getString("stationName")
            Station(
                token = s.getString("stationToken"),
                name = name,
                isQuickMix = s.optBoolean("isQuickMix"),
                isThumbprint = s.optBoolean("isThumbprint") || name == "Thumbprint Radio",
                isShared = s.optBoolean("isShared"),
                artUrl = s.optString("artUrl").takeIf { it.isNotEmpty() },
            )
        }
    }

    /** [quality] is 0 (high), 1 (medium) or 2 (low); the other streams are fallbacks if that one is missing. */
    fun getPlaylist(station: Station, quality: Int = 0): List<Track> =
        // Art is checked after the request, outside the API lock, so ratings aren't held up behind it.
        fillMissingArt(requestPlaylist(station, quality))

    private fun requestPlaylist(station: Station, quality: Int): List<Track> = authed {
        val order = when (quality) {
            0 -> listOf("highQuality", "mediumQuality", "lowQuality")
            1 -> listOf("mediumQuality", "lowQuality", "highQuality")
            else -> listOf("lowQuality", "mediumQuality", "highQuality")
        }
        val items = call("station.getPlaylist", JSONObject().put("stationToken", station.token))
            .getJSONArray("items")
        (0 until items.length()).mapNotNull { i ->
            val o = items.getJSONObject(i)
            // Only entries that carry an audio stream are playable tracks.
            val urls = o.optJSONObject("audioUrlMap") ?: return@mapNotNull null
            val stream = order.firstNotNullOfOrNull { q ->
                urls.optJSONObject(q)?.takeIf { it.optString("audioUrl").isNotEmpty() }
            } ?: return@mapNotNull null
            val art = artCandidates(o)
            Track(
                id = o.getString("trackToken"),
                title = o.optString("songName"),
                artist = o.optString("artistName"),
                album = o.optString("albumName"),
                artUrl = o.optString("albumArtUrl").takeIf { it.isNotEmpty() } ?: art.firstOrNull(),
                artUrls = art,
                audioUrl = stream.optString("audioUrl"),
                mimeType = if (stream.optString("encoding").startsWith("mp3")) "audio/mpeg" else "audio/mp4",
                rating = o.optInt("songRating"),
                shareUrl = o.optString("songDetailUrl").takeIf { it.isNotEmpty() }?.replaceFirst("http://", "https://"),
            )
        }
    }

    /**
     * Makes sure each song has a cover that really loads. Pandora's art links are sometimes dead, so the
     * candidates are tried in turn (all songs at once) and, if none works or there are none, the cover is
     * looked up by artist and title. Songs where nothing works keep their list and fall back to station art.
     */
    private fun fillMissingArt(tracks: List<Track>): List<Track> {
        if (tracks.isEmpty()) return tracks
        val jobs = tracks.map { t -> java.util.concurrent.Callable { ArtLookup.working(t.artUrls) ?: ArtLookup.find(t.artist, t.title) } }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(jobs.size)
        // A slow art server must not delay the music for long; unfinished lookups are dropped.
        val found = try {
            pool.invokeAll(jobs, ART_TIMEOUT_SECONDS, TimeUnit.SECONDS).map { runCatching { it.get() }.getOrNull() }
        } finally {
            pool.shutdownNow()
        }
        return tracks.zip(found).map { (t, url) ->
            if (url == null) t else t.copy(artUrl = url, artUrls = listOf(url) + t.artUrls.filter { it != url })
        }
    }

    fun getStationDetail(stationToken: String): StationDetail = authed {
        val result = call(
            "station.getStation",
            JSONObject().put("stationToken", stationToken).put("includeExtendedAttributes", true),
        )
        val feedback = result.optJSONObject("feedback")
        StationDetail(
            seeds = parseSeeds(result.optJSONObject("music")),
            feedback = Feedback(
                up = parseFeedback(feedback?.optJSONArray("thumbsUp"), stationToken),
                down = parseFeedback(feedback?.optJSONArray("thumbsDown"), stationToken),
            ),
            created = result.optJSONObject("dateCreated")?.optLong("time")?.takeIf { it > 0 },
        )
    }

    /** Everything thumbed up or down on [stationToken], newest first. */
    fun getFeedback(stationToken: String): Feedback = getStationDetail(stationToken).feedback

    fun search(text: String): SearchResults = authed {
        val result = call(
            "music.search",
            JSONObject()
                .put("searchText", text)
                .put("includeNearMatches", false)
                .put("includeGenreStations", true),
        )
        SearchResults(
            artists = result.optJSONArray("artists").objects().map {
                SearchHit(it.optString("musicToken"), it.optString("artistName"), null, HitKind.ARTIST)
            },
            songs = result.optJSONArray("songs").objects().map {
                SearchHit(it.optString("musicToken"), it.optString("songName"), it.optString("artistName"), HitKind.SONG)
            },
            genres = result.optJSONArray("genreStations").objects().map {
                SearchHit(it.optString("musicToken"), it.optString("stationName"), "Genre station", HitKind.GENRE)
            },
        ).let { r ->
            // The lists are keyed by token on screen, so a repeated one must be dropped.
            fun clean(hits: List<SearchHit>) = hits.filter { it.token.isNotEmpty() }.distinctBy { it.token }
            SearchResults(clean(r.artists), clean(r.songs), clean(r.genres))
        }
    }

    fun addSeed(stationToken: String, musicToken: String) {
        authed {
            call("station.addMusic", JSONObject().put("stationToken", stationToken).put("musicToken", musicToken))
        }
    }

    fun removeSeed(seedId: String) {
        authed { call("station.deleteMusic", JSONObject().put("seedId", seedId)) }
    }

    fun renameStation(stationToken: String, name: String) {
        authed {
            call("station.renameStation", JSONObject().put("stationToken", stationToken).put("stationName", name))
        }
    }

    fun deleteStation(stationToken: String) {
        authed { call("station.deleteStation", JSONObject().put("stationToken", stationToken)) }
    }

    fun createStation(musicToken: String) {
        authed { call("station.createStation", JSONObject().put("musicToken", musicToken)) }
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun parseSeeds(music: JSONObject?): List<Seed> {
        if (music == null) return emptyList()
        fun art(o: JSONObject) = o.optString("artUrl").takeIf { it.isNotEmpty() }
        val seeds = mutableListOf<Seed>()
        music.optJSONArray("artists").objects().forEach {
            seeds += Seed(it.optString("seedId"), it.optString("artistName"), "Artist", art(it))
        }
        music.optJSONArray("songs").objects().forEach {
            seeds += Seed(it.optString("seedId"), it.optString("songName"), it.optString("artistName"), art(it))
        }
        music.optJSONArray("genres").objects().forEach {
            seeds += Seed(it.optString("seedId"), it.optString("genreName"), "Genre", null)
        }
        return seeds.filter { it.id.isNotEmpty() && it.name.isNotEmpty() }
    }

    private fun parseFeedback(entries: JSONArray?, stationToken: String): List<Track> {
        if (entries == null) return emptyList()
        return (0 until entries.length())
            .mapNotNull { entries.optJSONObject(it) }
            .sortedByDescending { it.optJSONObject("dateCreated")?.optLong("time") ?: 0L }
            .map { o ->
                val art = o.optString("albumArtUrl").takeIf { it.isNotEmpty() }
                Track(
                    id = o.optString("feedbackId"),
                    title = o.optString("songName"),
                    artist = o.optString("artistName"),
                    album = o.optString("albumName"),
                    artUrl = art,
                    artUrls = listOfNotNull(art),
                    audioUrl = "",
                    stationToken = stationToken,
                )
            }
            .filter { it.id.isNotEmpty() }
    }

    /**
     * Pandora is inconsistent about album art: some songs only carry a small `albumArtUrl`, some also
     * list several sizes in `albumArt`, and some have neither. Collect everything so the UI can fall
     * through the list when an image fails to load.
     */
    private fun artCandidates(item: JSONObject): List<String> {
        val urls = mutableListOf<String>()
        item.optJSONArray("albumArt")?.let { sizes ->
            (0 until sizes.length())
                .mapNotNull { sizes.optJSONObject(it) }
                .sortedByDescending { it.optInt("size") }
                .forEach { e -> e.optString("url").takeIf { it.isNotEmpty() }?.let(urls::add) }
        }
        item.optString("albumArtUrl").takeIf { it.isNotEmpty() }?.let { base ->
            // The same image is served at several sizes; the large one may not exist, so keep the original.
            listOf("_1080W_1080H", "_500W_500H", "_300W_300H", "_130W_130H").forEach { urls.add(base.replace(ART_SIZE, it)) }
            urls.add(base)
        }
        return urls.distinct()
    }

    /** Returns the feedback id, which [removeRating] needs to undo the rating. */
    fun rate(stationToken: String, track: Track, positive: Boolean): String? = authed {
        call(
            "station.addFeedback",
            JSONObject()
                .put("stationToken", stationToken)
                .put("trackToken", track.pandoraToken)
                .put("isPositive", positive),
        ).optString("feedbackId").takeIf { it.isNotEmpty() }
    }

    /** "I'm tired of this song": Pandora stops playing it for about a month, without rating it. */
    fun sleepSong(track: Track) {
        authed { call("user.sleepSong", JSONObject().put("trackToken", track.pandoraToken)) }
    }

    fun removeRating(feedbackId: String) {
        authed { call("station.deleteFeedback", JSONObject().put("feedbackId", feedbackId)) }
    }

    /** Runs [block], logging in again once if the auth token has expired. */
    @Synchronized
    private fun <T> authed(block: () -> T): T = try {
        block()
    } catch (e: PandoraException) {
        val user = savedUser
        val pass = savedPass
        if ((e.code != INVALID_AUTH_TOKEN && e.code != INVALID_PARTNER_LOGIN) || user == null || pass == null) throw e
        login(user, pass)
        block()
    }

    private fun call(
        method: String,
        args: JSONObject = JSONObject(),
        encrypted: Boolean = true,
    ): JSONObject {
        val query = buildList {
            partnerId?.let { add("partner_id=$it") }
            userId?.let { add("user_id=$it") }
            (userToken ?: partnerToken)?.let { add("auth_token=" + URLEncoder.encode(it, "UTF-8")) }
            add("method=$method")
        }.joinToString("&")

        if (partnerId != null) args.put("syncTime", System.currentTimeMillis() / 1000 + timeOffset)
        val token = userToken
        if (token != null) args.put("userAuthToken", token)
        else partnerToken?.let { args.put("partnerAuthToken", it) }

        val payload = args.toString().toByteArray(Charsets.UTF_8)
        val body = (if (encrypted) encrypt(payload) else String(payload, Charsets.UTF_8))
            .toRequestBody("text/plain".toMediaType())

        val request = Request.Builder().url("https://$HOST/services/json/?$query").post(body).build()
        val text = http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw PandoraException("HTTP ${response.code}")
            response.body?.string() ?: throw PandoraException("Empty response")
        }

        val tree = JSONObject(text)
        if (tree.getString("stat") == "fail") {
            throw PandoraException(tree.optString("message", "Pandora error"), tree.optInt("code", -1))
        }
        return tree.optJSONObject("result") ?: JSONObject()
    }

    private fun cipher(key: String, mode: Int): Cipher =
        Cipher.getInstance("Blowfish/ECB/NoPadding").apply {
            init(mode, SecretKeySpec(key.toByteArray(Charsets.UTF_8), "Blowfish"))
        }

    private fun encrypt(plain: ByteArray): String {
        val padded = plain.copyOf((plain.size + 7) / 8 * 8) // zero padded
        return cipher(ENCRYPT_KEY, Cipher.ENCRYPT_MODE).doFinal(padded)
            .joinToString("") { "%02x".format(it) }
    }

    private fun decrypt(hex: String): ByteArray {
        val bytes = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        return cipher(DECRYPT_KEY, Cipher.DECRYPT_MODE).doFinal(bytes)
    }

    private companion object {
        const val HOST = "tuner.pandora.com"
        const val INVALID_AUTH_TOKEN = 1001
        const val INVALID_PARTNER_LOGIN = 1002
        const val ART_TIMEOUT_SECONDS = 8L

        // Public "android" partner credentials, as documented in the API write-up above.
        const val PARTNER_USER = "android"
        const val PARTNER_PASS = "AC7IBG09A3DTSYM4R41UJWL07VLN8JI7"
        const val DEVICE_MODEL = "android-generic"
        const val ENCRYPT_KEY = "6#26FRL\$ZWD"
        const val DECRYPT_KEY = "R=U!LH\$O2B#"

        val ART_SIZE = Regex("_\\d+W_\\d+H")
    }
}
