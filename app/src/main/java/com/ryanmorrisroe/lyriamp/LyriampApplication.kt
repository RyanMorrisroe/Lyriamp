package com.ryanmorrisroe.lyriamp

import android.app.Application
import android.content.pm.ApplicationInfo
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.ryanmorrisroe.lyriamp.data.lms.LmsActivePlayerStore
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlaybackTransferCoordinator
import com.ryanmorrisroe.lyriamp.data.lms.JourneyCoordinator
import com.ryanmorrisroe.lyriamp.data.lms.LmsConnectionGateway
import com.ryanmorrisroe.lyriamp.data.lms.LmsJsonRpcClient
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibraryGateway
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerDirectory
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerRemoteGateway
import com.ryanmorrisroe.lyriamp.data.receiver.OnkyoEiscpController
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverControllerRegistry
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverHandoffCoordinator
import com.ryanmorrisroe.lyriamp.data.persistence.AndroidKeystoreCredentialCipher
import com.ryanmorrisroe.lyriamp.data.persistence.DataStoreSavedServerRepository
import com.ryanmorrisroe.lyriamp.data.persistence.DataStoreLastSessionRepository
import com.ryanmorrisroe.lyriamp.data.persistence.DataStoreDisplayPreferencesRepository
import com.ryanmorrisroe.lyriamp.data.persistence.DataStorePlayerGroupRepository
import com.ryanmorrisroe.lyriamp.data.persistence.DataStoreJourneyRepository
import com.ryanmorrisroe.lyriamp.data.persistence.DisplayPreferencesRepository
import com.ryanmorrisroe.lyriamp.data.persistence.HomePreferencesRepository
import com.ryanmorrisroe.lyriamp.data.persistence.DataStoreHomePreferencesRepository
import com.ryanmorrisroe.lyriamp.data.persistence.displayPreferencesDataStore
import com.ryanmorrisroe.lyriamp.data.persistence.DataStoreLoggingSettingsRepository
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingSettingsRepository
import com.ryanmorrisroe.lyriamp.data.persistence.loggingSettingsDataStore
import com.ryanmorrisroe.lyriamp.data.persistence.LastSessionRepository
import com.ryanmorrisroe.lyriamp.data.persistence.PlayerGroupRepository
import com.ryanmorrisroe.lyriamp.data.persistence.SavedServerRepository
import com.ryanmorrisroe.lyriamp.data.persistence.DataStoreReceiverRepository
import com.ryanmorrisroe.lyriamp.data.persistence.ReceiverRepository
import com.ryanmorrisroe.lyriamp.data.persistence.receiverDataStore
import com.ryanmorrisroe.lyriamp.data.persistence.savedServerDataStore
import com.ryanmorrisroe.lyriamp.logging.AppLog
import com.ryanmorrisroe.lyriamp.logging.AppLogTags
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class LyriampApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val activePlayerStore = LmsActivePlayerStore()
    val receiverRepository: ReceiverRepository by lazy {
        DataStoreReceiverRepository(applicationContext.receiverDataStore)
    }
    val receiverControllerRegistry by lazy {
        ReceiverControllerRegistry(listOf(OnkyoEiscpController()))
    }
    val receiverHandoffCoordinator by lazy {
        ReceiverHandoffCoordinator(
            activePlayerStore = activePlayerStore,
            receiverRepository = receiverRepository,
            controllerRegistry = receiverControllerRegistry,
            scope = applicationScope
        )
    }
    val artworkImageLoader: ImageLoader by lazy {
        ImageLoader.Builder(applicationContext)
            .memoryCache {
                MemoryCache.Builder(applicationContext)
                    .maxSizePercent(0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("artwork"))
                    .maxSizePercent(0.02)
                    .build()
            }
            .build()
    }
    val savedServerRepository: SavedServerRepository by lazy {
        DataStoreSavedServerRepository(
            applicationContext.savedServerDataStore,
            AndroidKeystoreCredentialCipher()
        )
    }
    val lastSessionRepository: LastSessionRepository by lazy {
        DataStoreLastSessionRepository(applicationContext.savedServerDataStore)
    }
    val playerGroupRepository: PlayerGroupRepository by lazy {
        DataStorePlayerGroupRepository(applicationContext.savedServerDataStore)
    }
    val journeyRepository by lazy {
        DataStoreJourneyRepository(applicationContext.savedServerDataStore)
    }
    val playbackTransferCoordinator by lazy {
        LmsPlaybackTransferCoordinator(playerRemoteGateway)
    }
    val journeyCoordinator by lazy {
        JourneyCoordinator(
            journeyRepository,
            playerGroupRepository,
            playerDirectory,
            playbackTransferCoordinator,
            activePlayerStore
        )
    }
    val displayPreferencesRepository: DisplayPreferencesRepository by lazy {
        DataStoreDisplayPreferencesRepository(applicationContext.displayPreferencesDataStore)
    }
    val homePreferencesRepository: HomePreferencesRepository by lazy {
        DataStoreHomePreferencesRepository(applicationContext.displayPreferencesDataStore)
    }
    val loggingSettingsRepository: LoggingSettingsRepository by lazy {
        DataStoreLoggingSettingsRepository(applicationContext.loggingSettingsDataStore)
    }

    lateinit var connectionGateway: LmsConnectionGateway
        private set
    lateinit var playerDirectory: LmsPlayerDirectory
        private set
    lateinit var playerRemoteGateway: LmsPlayerRemoteGateway
        private set
    lateinit var libraryGateway: LmsLibraryGateway
        private set

    override fun onCreate() {
        super.onCreate()
        val isDebugBuild = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        AppLog.initialize(noBackupFilesDir, isDebugBuild)
        receiverHandoffCoordinator
        applicationScope.launch {
            try {
                AppLog.initializeSettings(loggingSettingsRepository.observe().first())
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                AppLog.warning(
                    AppLogTags.PREFERENCES,
                    "logging.settings.startup_read_failed",
                    exception
                )
            }
        }
        val httpClient = HttpClient(Android) {
            expectSuccess = false
            install(HttpTimeout) {
                requestTimeoutMillis = 8_000
                connectTimeoutMillis = 5_000
                socketTimeoutMillis = 8_000
            }
        }
        val lmsJsonRpcClient = LmsJsonRpcClient(httpClient)
        connectionGateway = lmsJsonRpcClient
        playerDirectory = lmsJsonRpcClient
        playerRemoteGateway = lmsJsonRpcClient
        libraryGateway = lmsJsonRpcClient
    }
}