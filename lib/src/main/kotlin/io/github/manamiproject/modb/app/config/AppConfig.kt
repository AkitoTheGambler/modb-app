package io.github.manamiproject.modb.app.config

import io.github.manamiproject.AnimenewsnetworkConfig
import io.github.manamiproject.modb.anidb.AnidbConfig
import io.github.manamiproject.modb.anidb.AnidbWebsiteConfig
import io.github.manamiproject.modb.anilist.AnilistConfig
import io.github.manamiproject.modb.animeplanet.AnimePlanetConfig
import io.github.manamiproject.modb.anisearch.AnisearchConfig
import io.github.manamiproject.modb.anisearch.AnisearchRelationsConfig
import io.github.manamiproject.modb.app.crawlers.animeplanet.AnimePlanetPaginationIdRangeSelectorConfig
import io.github.manamiproject.modb.app.crawlers.livechart.LivechartPaginationIdRangeSelectorConfig
import io.github.manamiproject.modb.app.crawlers.simkl.SimklPaginationIdRangeSelectorConfig
import io.github.manamiproject.modb.core.date.WeekOfYear
import io.github.manamiproject.modb.core.date.weekOfYear
import io.github.manamiproject.modb.core.config.ConfigRegistry
import io.github.manamiproject.modb.core.config.DefaultConfigRegistry
import io.github.manamiproject.modb.core.config.MetaDataProviderConfig
import io.github.manamiproject.modb.core.config.StringPropertyDelegate
import io.github.manamiproject.modb.core.extensions.Directory
import io.github.manamiproject.modb.core.extensions.RegularFile
import io.github.manamiproject.modb.core.extensions.directoryExists
import io.github.manamiproject.modb.core.extensions.regularFileExists
import io.github.manamiproject.modb.kitsu.KitsuConfig
import io.github.manamiproject.modb.livechart.LivechartConfig
import io.github.manamiproject.modb.myanimelist.MyanimelistConfig
import io.github.manamiproject.modb.simkl.SimklConfig
import java.time.LocalDate
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Implementation of [Config] which contains all necessary properties and all derivative configurations.
 * @since 1.0.0
 * @param configRegistry Implementation of [ConfigRegistry] used for populating properties. Uses [DefaultConfigRegistry] by default.
 */
class AppConfig(
    configRegistry: ConfigRegistry = DefaultConfigRegistry.instance,
): Config {

    /**
     * Week of a run which has been started, but never finished. Read once, before this run marks itself as started,
     * so that it only reflects what a previous run left behind.
     */
    private val unfinishedRunWeek: WeekOfYear? by lazy { readUnfinishedRunMarker() }

    /**
     * The week of the download directory. An unfinished run is continued in the week it started in, so that the files
     * it already downloaded are found again instead of being downloaded a second time into the directory of a new week.
     */
    private val weekOfYear: WeekOfYear by lazy { unfinishedRunWeek ?: LocalDate.now(clock()).weekOfYear() }

    private val downloadsDirectory: String by StringPropertyDelegate(
        namespace = CONFIG_NAMESPACE,
        configRegistry = configRegistry,
    )

    private val outputDirectory: String by StringPropertyDelegate(
        namespace = CONFIG_NAMESPACE,
        configRegistry = configRegistry,
    )

    private val downloadControlStateDirectory: String by StringPropertyDelegate(
        namespace = CONFIG_NAMESPACE,
        configRegistry = configRegistry,
    )

    override fun downloadsDirectory(): Directory {
        val dir = Path(downloadsDirectory)
        check(dir.directoryExists()) { "Download directory set by 'downloadsDirectory' to [$downloadsDirectory] doesn't exist or is not a directory." }
        return dir
    }

    override fun currentWeekWorkingDir(): Directory = downloadsDirectory().resolve(weekOfYear.directoryName())

    /**
     * Whether this run continues a previous run which never finished, instead of starting in the current week.
     * @since 1.0.0
     */
    fun isContinuingUnfinishedRun(): Boolean = unfinishedRunWeek != null

    /**
     * File in the downloads directory which exists for as long as a run hasn't finished. Contains the week of that run.
     * @since 1.0.0
     */
    fun unfinishedRunMarker(): RegularFile = Path(downloadsDirectory).resolve(UNFINISHED_RUN_MARKER)

    /**
     * Records that a run has started in the week of [currentWeekWorkingDir]. Keeps an existing marker, so that the
     * week of the run which has originally been started is kept, however often it has been interrupted.
     * @since 1.0.0
     */
    fun markRunAsStarted() {
        val week = weekOfYear.directoryName()
        val marker = unfinishedRunMarker()

        if (!marker.regularFileExists()) {
            marker.writeText(week)
        }
    }

    /**
     * Removes the marker once a run has finished, so that the next run starts in its own week.
     * @since 1.0.0
     */
    fun markRunAsFinished() {
        unfinishedRunMarker().deleteIfExists()
    }

    /**
     * Doesn't log, because the log directory depends on the week, so logging here would start logback while the week
     * is still being determined. A marker which can't be read is ignored and reported by the caller instead.
     */
    private fun readUnfinishedRunMarker(): WeekOfYear? {
        val marker = unfinishedRunMarker()

        if (!marker.regularFileExists()) {
            return null
        }

        val match = WEEK_DIRECTORY_REGEX.matchEntire(marker.readText().trim()) ?: return null

        return try {
            WeekOfYear(year = match.groupValues[1].toInt(), week = match.groupValues[2].toInt())
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun WeekOfYear.directoryName(): String {
        val zeroBasedWeek = if (week < 10) "0$week" else week.toString()
        return "$year-$zeroBasedWeek"
    }

    override fun workingDir(metaDataProviderConfig: MetaDataProviderConfig): Directory {
        val hostname = metaDataProviderConfig.hostname()
        val workingDir = when(metaDataProviderConfig) {
            AnidbConfig,
            AnidbWebsiteConfig,
            AnilistConfig,
            AnimePlanetConfig,
            AnimePlanetPaginationIdRangeSelectorConfig,
            AnimenewsnetworkConfig,
            AnisearchConfig,
            KitsuConfig,
            LivechartConfig,
            LivechartPaginationIdRangeSelectorConfig,
            MyanimelistConfig,
            SimklConfig,
            SimklPaginationIdRangeSelectorConfig -> currentWeekWorkingDir().resolve(hostname)
            AnisearchRelationsConfig -> currentWeekWorkingDir().resolve("$hostname-relations")
            else -> throw IllegalStateException("No working directory mapping for [${metaDataProviderConfig::class.simpleName}]")
        }

        check(!workingDir.regularFileExists()) { "Working directory must not be a regular file." }

        if (!workingDir.directoryExists()) {
            workingDir.createDirectories()
        }

        return workingDir
    }

    override fun outputDirectory(): Directory {
        val dir = Path(outputDirectory)
        check(dir.directoryExists()) { "Output directory set by 'outputDirectory' to [$outputDirectory] doesn't exist or is not a directory." }
        return dir
    }

    override fun downloadControlStateDirectory(): Directory {
        val dir = Path(downloadControlStateDirectory)
        check(dir.directoryExists()) { "Output directory set by 'downloadControlStateDirectory' to [$downloadControlStateDirectory] doesn't exist or is not a directory." }
        return dir
    }

    companion object {
        /**
         * Namespace under which configuration properties are being placed.
         * @since 1.0.0
         */
        const val CONFIG_NAMESPACE = "modb.app"

        /**
         * Name of the file in the downloads directory which marks a run that hasn't finished yet.
         * @since 1.0.0
         */
        const val UNFINISHED_RUN_MARKER = ".run-in-progress"

        private val WEEK_DIRECTORY_REGEX = "^(\\d{4})-(\\d{2})$".toRegex()

        /**
         * Singleton of [AppConfig]
         * @since 1.0.0
         */
        val instance: AppConfig by lazy { AppConfig() }
    }
}