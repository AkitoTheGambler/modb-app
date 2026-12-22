package io.github.manamiproject.modb.app.crawlers.anidb

import io.github.manamiproject.modb.anidb.AnidbAnimeConverter
import io.github.manamiproject.modb.anidb.AnidbApiAnimeConverter
import io.github.manamiproject.modb.anidb.AnidbApiDownloader
import io.github.manamiproject.modb.anidb.AnidbConfig
import io.github.manamiproject.modb.anidb.AnidbDownloader
import io.github.manamiproject.modb.anidb.AnidbWebsiteConfig
import io.github.manamiproject.modb.app.network.ClearanceHttpClients
import io.github.manamiproject.modb.app.network.NetworkControllers
import io.github.manamiproject.modb.app.network.ProxiedHttpClients
import io.github.manamiproject.modb.core.config.ConfigRegistry
import io.github.manamiproject.modb.core.config.DefaultConfigRegistry
import io.github.manamiproject.modb.core.config.MetaDataProviderConfig
import io.github.manamiproject.modb.core.config.StringPropertyDelegate
import io.github.manamiproject.modb.core.converter.AnimeConverter
import io.github.manamiproject.modb.core.downloader.Downloader
import io.github.manamiproject.modb.core.httpclient.HttpClient
import io.github.manamiproject.modb.core.logging.LoggerDelegate

/**
 * Decides where anidb entries are read from.
 *
 * The API is the access path AniDB sanctions, but it is granted per client and can be withdrawn.
 * The website carries the same data and is reachable with a browser check solved, which is slower
 * to set up and outside what the API terms describe. Which one is in use is a deployment decision,
 * so it lives in configuration rather than in the crawler.
 *
 * Everything downstream, the file suffix, the converter and the entries the conversion service
 * watches for, follows from this one choice, so it must be made in a single place.
 * @since 1.0.0
 */
object AnidbSource {

    private val log by LoggerDelegate()

    private val source: String by StringPropertyDelegate(
        configRegistry = DefaultConfigRegistry.instance,
        namespace = CONFIG_NAMESPACE,
        default = API,
    )

    /**
     * @since 1.0.0
     * @return `true` if entries are read from the website rather than the API.
     */
    fun isWebsite(): Boolean = source.equals(WEBSITE, ignoreCase = true)

    /**
     * @since 1.0.0
     * @return Configuration matching the chosen source. Anime links are identical either way.
     */
    fun config(): MetaDataProviderConfig = when {
        isWebsite() -> AnidbWebsiteConfig
        else -> AnidbConfig
    }

    /**
     * @since 1.0.0
     * @return Converter which understands what the chosen source returns.
     */
    fun converter(): AnimeConverter = when {
        isWebsite() -> AnidbAnimeConverter.instance
        else -> AnidbApiAnimeConverter.instance
    }

    /**
     * @since 1.0.0
     * @return Client able to reach the chosen source.
     */
    fun httpClient(configRegistry: ConfigRegistry = DefaultConfigRegistry.instance): HttpClient = when {
        isWebsite() -> ClearanceHttpClients.forHost(config().hostname(), configRegistry)
        // Without a proxy pool this is the same direct client as before.
        else -> ProxiedHttpClients.suspendable(configRegistry, config().hostname())
    }

    /**
     * @since 1.0.0
     * @param httpClient Client to download with.
     * @param configRegistry Source of the proxy pool definition and of `modb.anidb.switchConnectionOnApiBan`, which lets a
     * ban switch to the next proxy instead of waiting. **Default:** `false`
     * @return Downloader for the chosen source.
     */
    fun downloader(httpClient: HttpClient, configRegistry: ConfigRegistry = DefaultConfigRegistry.instance): Downloader = when {
        isWebsite() -> AnidbDownloader(metaDataProviderConfig = config(), httpClient = httpClient)
        else -> {
            // The same controller as the one the proxied client leaves through, so a switch moves the next request.
            val networkController = NetworkControllers.forHost(config().hostname(), configRegistry)
            var changeConnection: (suspend () -> Unit)? = null
            val switchConnectionOnApiBan = configRegistry.boolean("$CONFIG_NAMESPACE.$SWITCH_CONNECTION_ON_API_BAN") ?: false

            if (switchConnectionOnApiBan && networkController.hasProxies()) {
                changeConnection = { networkController.restartAsync().await() }
            }

            when {
                changeConnection != null -> log.info { "AniDB API: switching the connection on a ban is on ($SWITCH_CONNECTION_ON_API_BAN)." }
                switchConnectionOnApiBan -> log.info { "AniDB API: switching the connection on a ban is on ($SWITCH_CONNECTION_ON_API_BAN), but no proxies are configured, so a ban waits on the same connection." }
                else -> log.info { "AniDB API: switching the connection on a ban is off ($SWITCH_CONNECTION_ON_API_BAN)." }
            }

            AnidbApiDownloader(
                metaDataProviderConfig = config(),
                httpClient = httpClient,
                changeConnection = changeConnection,
            )
        }
    }

    /**
     * Name of the property which lets a ban of the API switch to the next proxy instead of waiting. Off by default.
     */
    private const val SWITCH_CONNECTION_ON_API_BAN = "switchConnectionOnApiBan"

    private const val API = "api"
    private const val WEBSITE = "website"

    /**
     * Prefix of the properties read by this class.
     * @since 1.0.0
     */
    const val CONFIG_NAMESPACE: String = "modb.anidb"
}
