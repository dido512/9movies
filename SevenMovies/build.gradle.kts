// Use an integer for version numbers
version = 1

cloudstream {
    description = "7Movies - stream movies & TV series in HD (English/Arabic friendly)"

    authors = listOf("Zaka")

    /**
     * Status int as one of the following:
     * 0: Down
     * 1: Ok
     * 2: Slow
     * 3: Beta-only
     */
    status = 1

    tvTypes = listOf("Movie", "TvSeries")

    iconUrl = "https://7movies.mn/7-icon.png"

    language = "en"
}
