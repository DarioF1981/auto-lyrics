package com.autolyrics.lyrics

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object LrcLibClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()
    private const val BASE_URL = "https://lrclib.net/api"
    private const val USER_AGENT = "AutoLyrics v1.0 (https://github.com/user/auto-lyrics)"

    data class LrcLibResponse(
        @SerializedName("id") val id: Int?,
        @SerializedName("trackName") val trackName: String?,
        @SerializedName("artistName") val artistName: String?,
        @SerializedName("albumName") val albumName: String?,
        @SerializedName("duration") val duration: Double?,
        @SerializedName("instrumental") val instrumental: Boolean?,
        @SerializedName("plainLyrics") val plainLyrics: String?,
        @SerializedName("syncedLyrics") val syncedLyrics: String?
    )

    fun getLyrics(
        trackName: String,
        artistName: String,
        albumName: String,
        durationSec: Int
    ): LrcLibResponse? {
        // Priority 1: exact match with synced lyrics
        if (durationSec > 0 && albumName.isNotBlank()) {
            val exact = getExact(trackName, artistName, albumName, durationSec)
            if (exact?.syncedLyrics != null) return exact
        }

        // Priority 2: search for synced lyrics (duration-guarded)
        val searchResults = searchAll(trackName, artistName)
        val syncedResult = searchResults.firstOrNull {
            it.syncedLyrics != null && withinDuration(it, durationSec)
        }
        if (syncedResult != null) return syncedResult

        // Priority 3: exact match without album for synced lyrics
        if (durationSec > 0) {
            val exactNoAlbum = getExact(trackName, artistName, "", durationSec)
            if (exactNoAlbum?.syncedLyrics != null) return exactNoAlbum
        }

        // Priority 4: exact match with any lyrics (including plain)
        if (durationSec > 0 && albumName.isNotBlank()) {
            val exact = getExact(trackName, artistName, albumName, durationSec)
            if (exact?.plainLyrics != null) return exact
        }

        // Priority 5: search result with plain lyrics (duration-guarded)
        val plainResult = searchResults.firstOrNull {
            it.plainLyrics != null && withinDuration(it, durationSec)
        }
        if (plainResult != null) return plainResult

        return null
    }

    private fun withinDuration(result: LrcLibResponse, durationSec: Int): Boolean {
        if (durationSec <= 0 || result.duration == null) return true
        return kotlin.math.abs(result.duration - durationSec) <= 10
    }

    /**
     * Looser lookup, used when [getLyrics] found nothing synced: tries simplified titles, then a
     * free-text search. Results must match the title. When the recording has a different length the
     * timings would be wrong, so only its plain text is used.
     */
    fun searchLoosely(variants: List<Pair<String, String>>, durationSec: Int): LrcLibResponse? {
        var plain: LrcLibResponse? = null

        fun pick(results: List<LrcLibResponse>, title: String, artist: String): LrcLibResponse? {
            val matching = results.filter { matches(it, title, artist) }
            matching.firstOrNull { !it.syncedLyrics.isNullOrBlank() && withinDuration(it, durationSec) }
                ?.let { return it }
            if (plain == null) {
                plain = matching.firstOrNull { !it.plainLyrics.isNullOrBlank() }
                    ?.copy(syncedLyrics = null)
            }
            return null
        }

        for ((title, artist) in variants) {
            pick(searchAll(title, artist), title, artist)?.let { return it }
        }
        for ((title, artist) in variants.takeLast(2)) {
            pick(searchFree("$title $artist".trim()), title, artist)?.let { return it }
        }
        return plain
    }

    private fun matches(result: LrcLibResponse, title: String, artist: String): Boolean {
        val wantedTitle = MetadataCleaner.normalize(MetadataCleaner.simplifyTitle(title))
        val foundTitle = MetadataCleaner.normalize(MetadataCleaner.simplifyTitle(result.trackName ?: ""))
        if (wantedTitle.isBlank() || wantedTitle != foundTitle) return false

        val wantedArtist = MetadataCleaner.normalize(MetadataCleaner.firstArtist(artist))
        val foundArtist = MetadataCleaner.normalize(result.artistName ?: "")
        return wantedArtist.isBlank() || foundArtist.contains(wantedArtist) ||
            (foundArtist.isNotBlank() && wantedArtist.contains(foundArtist))
    }

    private fun getExact(
        trackName: String,
        artistName: String,
        albumName: String,
        durationSec: Int
    ): LrcLibResponse? {
        val urlBuilder = "$BASE_URL/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", trackName)
            .addQueryParameter("artist_name", artistName)
            .addQueryParameter("album_name", albumName)
            .addQueryParameter("duration", durationSec.toString())

        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", USER_AGENT)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    gson.fromJson(response.body?.string(), LrcLibResponse::class.java)
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun searchFree(query: String): List<LrcLibResponse> {
        return runSearch(
            "$BASE_URL/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .build()
        )
    }

    private fun searchAll(trackName: String, artistName: String): List<LrcLibResponse> {
        val urlBuilder = "$BASE_URL/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", trackName)

        if (artistName.isNotBlank()) {
            urlBuilder.addQueryParameter("artist_name", artistName)
        }
        return runSearch(urlBuilder.build())
    }

    private fun runSearch(url: HttpUrl): List<LrcLibResponse> {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val type = object : TypeToken<List<LrcLibResponse>>() {}.type
                    gson.fromJson(response.body?.string(), type) ?: emptyList()
                } else emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
