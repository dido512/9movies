package com.zaka.sevenmovies

import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import org.json.JSONArray
import org.json.JSONObject

/**
 * 7Movies provider.
 *
 * The site is a Next.js frontend that talks to its own public JSON endpoints:
 *   /api/discover?type=movie|tv&page=N[&genre=ID]
 *   /api/search?q=...
 *   /api/tv/{tmdbId}/season/{n}
 *   /api/downloads?type=...&id=...
 *   /api/downloads/file?t={token}  -> {"url": "<direct signed video url>"}
 *
 * Titles are keyed by their TMDB ids, which makes urls stable.
 */
class SevenMoviesProvider : MainAPI() {
    override var mainUrl = "https://7movies.mn"
    override var name = "7Movies"
    override var lang = "en"

    override val hasMainPage = true
    override val hasQuickSearch = true
    override val hasDownloadSupport = true

    override val supportedTypes = setOf(
        TvType.Movie,
        TvType.TvSeries,
    )

    override val mainPage = mainPageOf(
        "movie&page=" to "أفلام · Movies",
        "tv&page=" to "مسلسلات · TV Series",
        "movie&genre=28&page=" to "أكشن · Action",
        "movie&genre=35&page=" to "كوميدي · Comedy",
        "movie&genre=27&page=" to "رعب · Horror",
        "movie&genre=16&page=" to "أنيميشن · Animation",
        "tv&genre=10759&page=" to "أكشن ومغامرة · Action & Adventure",
        "tv&genre=9648&page=" to "غموض · Mystery",
    )

    private val userAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/124.0.0.0 Safari/537.36"

    private fun headers(): Map<String, String> = mapOf(
        "User-Agent" to userAgent,
        "Accept" to "application/json, text/plain, */*",
        "Referer" to "$mainUrl/",
    )

    // ------------------------------------------------------------------ home

    override suspend fun getMainPage(
        page: Int,
        request: MainPageRequest,
    ): HomePageResponse {
        val query = request.data
        val url = "$mainUrl/api/discover?type=$query$page"
        val body = app.get(url, headers = headers()).text
        val items = runCatching { JSONObject(body).optJSONArray("items") }.getOrNull() ?: JSONArray()

        val cards = ArrayList<SearchResponse>(items.length())
        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            toCard(obj)?.let { cards.add(it) }
        }

        return newHomePageResponse(request.name, cards, hasNext = cards.isNotEmpty())
    }

    // ---------------------------------------------------------------- search

    override suspend fun search(query: String): List<SearchResponse> {
        val url = "$mainUrl/api/search?q=${query.replace(" ", "%20")}"
        val body = app.get(url, headers = headers()).text
        val results = runCatching { JSONObject(body).optJSONArray("results") }.getOrNull()
            ?: JSONArray()

        val cards = ArrayList<SearchResponse>(results.length())
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            toCard(obj)?.let { cards.add(it) }
        }
        return cards
    }

    override suspend fun quickSearch(query: String): List<SearchResponse> = search(query)

    private fun toCard(obj: JSONObject): SearchResponse? {
        val id = obj.optInt("id", 0)
        if (id == 0) return null

        val isTv = obj.optString("mediaType").equals("tv", ignoreCase = true) ||
            obj.optString("media_type").equals("tv", ignoreCase = true)
        val title = obj.optString("title").ifBlank { obj.optString("name") }.ifBlank { "Untitled" }
        val poster = obj.optString("poster").ifBlank { null }
        val year = parseYear(obj.optString("year").ifBlank { obj.optString("releaseDate") })
        val rating = obj.optDouble("rating", 0.0)
        val score = if (rating > 0) Score.from(rating, 10) else null

        return if (isTv) {
            newTvSeriesSearchResponse(title, "$mainUrl/tv/$id") {
                this.posterUrl = poster
                this.year = year
                this.score = score
            }
        } else {
            newMovieSearchResponse(title, "$mainUrl/movie/$id") {
                this.posterUrl = poster
                this.year = year
                this.score = score
            }
        }
    }

    private fun parseYear(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        return Regex("(19|20)\\d{2}").find(raw)?.value?.toIntOrNull()
    }

    // ------------------------------------------------------------------ load

    override suspend fun load(url: String): LoadResponse {
        val isTv = url.contains("/tv/")
        val id = Regex("/(movie|tv)/(\\d+)").find(url)?.groupValues?.get(2)?.toIntOrNull()

        val html = app.get(url, headers = headers()).text
        val ld = parseJsonLd(html)

        val title = ld?.optString("name")?.ifBlank { null } ?: "Untitled"
        val plot = ld?.optString("description")?.ifBlank { null }
        val poster = ld?.optString("image")?.ifBlank { null }
        val year = parseYear(ld?.optString("datePublished"))
        val genres = ld?.optJSONArray("genre")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it)?.ifBlank { null } }
        }
        val score = ld?.optJSONObject("aggregateRating")?.optDouble("ratingValue", 0.0)
            ?.takeIf { it > 0 }?.let { Score.from(it, 10) }

        if (id == null) {
            return if (isTv) {
                newTvSeriesLoadResponse(title, url, TvType.TvSeries, emptyList()) {
                    this.posterUrl = poster
                    this.year = year
                    this.plot = plot
                }
            } else {
                newMovieLoadResponse(title, url, TvType.Movie, "") {
                    this.posterUrl = poster
                    this.year = year
                    this.plot = plot
                    this.comingSoon = true
                }
            }
        }

        return if (isTv) {
            val episodes = fetchEpisodes(id, ld)
            newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes) {
                this.posterUrl = poster
                this.year = year
                this.plot = plot
                this.tags = genres
                this.score = score
            }
        } else {
            newMovieLoadResponse(title, url, TvType.Movie, "movie:$id") {
                this.posterUrl = poster
                this.year = year
                this.plot = plot
                this.tags = genres
                this.score = score
            }
        }
    }

    private suspend fun fetchEpisodes(id: Int, ld: JSONObject?): List<Episode> {
        val seasonCount = ld?.optInt("numberOfSeasons", 0) ?: 0
        val maxSeasons = if (seasonCount in 1..40) seasonCount else 40

        val out = ArrayList<Episode>()
        for (season in 1..maxSeasons) {
            val body = runCatching {
                app.get("$mainUrl/api/tv/$id/season/$season", headers = headers()).text
            }.getOrNull() ?: break

            val arr = runCatching { JSONObject(body).optJSONArray("episodes") }.getOrNull()
            if (arr == null || arr.length() == 0) {
                if (seasonCount == 0 && season >= 1) break
                continue
            }

            for (i in 0 until arr.length()) {
                val ep = arr.optJSONObject(i) ?: continue
                val number = ep.optInt("episode_number", 0)
                if (number <= 0) continue
                val epName = ep.optString("name").ifBlank { "Episode $number" }
                val overview = ep.optString("overview").ifBlank { null }
                val still = ep.optString("still_path").ifBlank { null }
                val runtime = ep.optInt("runtime", 0)

                out.add(
                    newEpisode(
                        url = "tv:$id:$season:$number",
                        fix = false,
                        initializer = {
                            this.name = epName
                            this.season = season
                            this.episode = number
                            this.description = overview
                            this.posterUrl = still?.let { "https://image.tmdb.org/t/p/w300$it" }
                            if (runtime > 0) this.runTime = runtime * 60
                        },
                    )
                )
            }

            // If the show reports no season count we probe until the api runs dry.
            if (seasonCount == 0 && season >= maxSeasons) break
        }
        return out
    }

    // ------------------------------------------------------------- loadLinks

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val apiUrl = buildDownloadApi(data) ?: return false

        val body = runCatching { app.get(apiUrl, headers = headers()).text }.getOrNull() ?: return false
        val rows = runCatching { JSONObject(body).optJSONArray("rows") }.getOrNull() ?: return false

        var found = false
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val token = row.optString("token")
            if (token.isBlank()) continue

            val direct = resolveToken(token) ?: continue

            val quality = row.optString("quality")
            val tags = row.optJSONArray("tags")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it)?.ifBlank { null } }
            } ?: emptyList()
            val size = row.optString("size")
            val label = listOfNotNull(
                quality.ifBlank { null },
                tags.joinToString("/").ifBlank { null },
                size.ifBlank { null },
            ).joinToString(" · ").ifBlank { name }

            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = label,
                    url = direct,
                    type = ExtractorLinkType.VIDEO,
                ) {
                    this.referer = "$mainUrl/"
                    this.quality = parseQuality(quality)
                    this.headers = mapOf("User-Agent" to userAgent)
                }
            )
            found = true
        }

        return found
    }

    private fun buildDownloadApi(data: String): String? {
        // Tolerate a raw api url (e.g. restored from older saved data).
        if (data.startsWith("http")) return data
        val parts = data.split(":")
        return when {
            parts.size >= 4 && parts[0] == "tv" ->
                "$mainUrl/api/downloads?type=tv&id=${parts[1]}&season=${parts[2]}&episode=${parts[3]}"

            parts.size >= 2 && parts[0] == "movie" ->
                "$mainUrl/api/downloads?type=movie&id=${parts[1]}"

            else -> null
        }
    }

    private suspend fun resolveToken(token: String): String? {
        val body = runCatching {
            app.get("$mainUrl/api/downloads/file?t=$token", headers = headers()).text
        }.getOrNull() ?: return null

        return runCatching { JSONObject(body).optString("url").ifBlank { null } }.getOrNull()
    }

    private fun parseQuality(raw: String): Int {
        val digits = Regex("(\\d{3,4})").find(raw)?.value?.toIntOrNull() ?: return 0
        return when {
            digits >= 2000 -> 2160
            digits >= 1000 -> 1080
            digits >= 700 -> 720
            digits >= 400 -> 480
            else -> digits
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun parseJsonLd(html: String): JSONObject? {
        val regex = Regex(
            "<script[^>]*type=\"application/ld\\+json\"[^>]*>(.*?)</script>",
            RegexOption.DOT_MATCHES_ALL,
        )
        for (match in regex.findAll(html)) {
            val obj = runCatching { JSONObject(match.groupValues[1].trim()) }.getOrNull() ?: continue
            val type = obj.optString("@type")
            if (type == "Movie" || type == "TVSeries" || type == "TVEpisode") return obj
        }
        return null
    }

}
