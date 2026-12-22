package io.github.manamiproject.modb.app.crawlers

/**
 * Creates a list of anime IDs which need to be downloaded.
 * The IDs can be of any type.
 * @since 1.0.0
 */
interface IdRangeSelector<out ANIME_ID_TYPE> {

    /**
     * Creates a list of anime IDs which need to be downloaded.
     * @since 1.0.0
     */
    suspend fun idDownloadList(): List<ANIME_ID_TYPE>

    /**
     * Creates a list of anime IDs which need to be downloaded, without the entries a specific crawler skips on top.
     * [entriesToSkip] is only invoked if there is anything left to download.
     * @since 1.0.0
     * @param entriesToSkip Delivers the entries to skip and how the log names them.
     */
    suspend fun idDownloadList(entriesToSkip: suspend () -> AdditionalSkip<@UnsafeVariance ANIME_ID_TYPE>): List<ANIME_ID_TYPE> {
        val ids = idDownloadList()

        if (ids.isEmpty()) {
            return ids
        }

        val skip = entriesToSkip().ids
        return ids.filterNot { it in skip }
    }
}

/**
 * Entries which a specific crawler skips on top of those every crawler skips.
 * @since 1.0.0
 * @property description How the log names these entries, for example `pending entries`.
 * @property ids The entries to skip.
 */
data class AdditionalSkip<out ANIME_ID_TYPE>(
    val description: String,
    val ids: Set<ANIME_ID_TYPE>,
)