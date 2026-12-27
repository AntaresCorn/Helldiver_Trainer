package cn.antares.helldiver_trainer.di

import ai.koog.prompt.executor.llms.MultiLLMPromptExecutor
import ai.koog.prompt.executor.model.PromptExecutor
import cn.antares.helldiver_trainer.ai.KtorModelDownloader
import cn.antares.helldiver_trainer.ai.LlamatikLLMClient
import cn.antares.helldiver_trainer.ai.LocalModelManager
import cn.antares.helldiver_trainer.ai.ModelDownloader
import cn.antares.helldiver_trainer.ai.WikiAssistantSessionManager
import cn.antares.helldiver_trainer.bridge.ModelStoragePlatform
import cn.antares.helldiver_trainer.bridge.createPlatformModelStorage
import cn.antares.helldiver_trainer.data.github.datastore.GithubCloudDataStore
import cn.antares.helldiver_trainer.data.github.datastore.createGithubCloudDataStore
import cn.antares.helldiver_trainer.data.github.repository.GithubRepository
import cn.antares.helldiver_trainer.data.github.repository.GithubRepositoryImpl
import cn.antares.helldiver_trainer.data.update.AppUpdateRepository
import cn.antares.helldiver_trainer.data.update.AppUpdateRepositoryImpl
import cn.antares.helldiver_trainer.data.update.CnbReleaseRemoteSource
import cn.antares.helldiver_trainer.data.update.GithubReleaseRemoteSource
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiAssistantEngine
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiReplyVerifier
import cn.antares.helldiver_trainer.data.wiki.datasource.ComposeResourceWikiDataSource
import cn.antares.helldiver_trainer.data.wiki.datasource.WikiPackDataSource
import cn.antares.helldiver_trainer.data.wiki.repository.WikiRepository
import cn.antares.helldiver_trainer.data.wiki.repository.WikiRepositoryImpl
import cn.antares.helldiver_trainer.util.SharedKVManager
import cn.antares.helldiver_trainer.util.WindowInfoManager
import cn.antares.helldiver_trainer.util.WindowInfoManagerImpl
import cn.antares.helldiver_trainer.viewmodel.AppViewModel
import cn.antares.helldiver_trainer.viewmodel.ArrowButtonViewModel
import cn.antares.helldiver_trainer.viewmodel.GameViewModel
import cn.antares.helldiver_trainer.viewmodel.PipeGameViewModel
import cn.antares.helldiver_trainer.viewmodel.WikiViewModel
import de.jensklingenberg.ktorfit.Ktorfit
import io.github.aakira.napier.DebugAntilog
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.logging.LoggingFormat
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.qualifier.named
import org.koin.dsl.module

enum class KoinQualifier {
    GitHubKtorfit,
    ModelDownloadHttpClient,
}

val GlobalComponentModule = module {
    singleOf(::WindowInfoManagerImpl) { bind<WindowInfoManager>() }
    singleOf(::SharedKVManager)
}

val ViewModelModule = module {
    viewModelOf(::GameViewModel)
    viewModel { AppViewModel(appUpdateRepository = get()) }
    viewModelOf(::ArrowButtonViewModel)
    viewModelOf(::PipeGameViewModel)
    viewModelOf(::WikiViewModel)
}

val DataModule = module {
    single<HttpClient> {
        HttpClient(CIO) {
            install(HttpTimeout) {
                connectTimeoutMillis = 5_000L
                socketTimeoutMillis = 8_000L
                requestTimeoutMillis = 10_000L
            }
            install(ContentNegotiation) {
                json(
                    Json {
                        prettyPrint = true
                        ignoreUnknownKeys = true
                        isLenient = true
                    },
                )
            }
            install(Logging) {
                level = LogLevel.BODY
                format = LoggingFormat.OkHttp
                logger = object : Logger {
                    override fun log(message: String) {
                        Napier.v(message, null, "HTTP Client")
                    }
                }
            }
        }.also { Napier.base(DebugAntilog()) }
    }
    single<HttpClient>(named(KoinQualifier.ModelDownloadHttpClient)) {
        HttpClient(CIO) {
            followRedirects = true
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000L
                socketTimeoutMillis = 30_000L
                requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
            }
        }
    }
    single<Ktorfit>(named(KoinQualifier.GitHubKtorfit)) {
        Ktorfit.Builder()
            .baseUrl("https://api.github.com/")
            .httpClient(get<HttpClient>())
            .build()
    }
    single<GithubCloudDataStore> { get<Ktorfit>(named(KoinQualifier.GitHubKtorfit)).createGithubCloudDataStore() }
    singleOf(::GithubRepositoryImpl) { bind<GithubRepository>() }
    single { CnbReleaseRemoteSource(httpClient = get()) }
    single { GithubReleaseRemoteSource(githubRepository = get()) }
    single<AppUpdateRepository> {
        AppUpdateRepositoryImpl(
            listOf(
                get<CnbReleaseRemoteSource>(),
                get<GithubReleaseRemoteSource>(),
            ),
        )
    }
    single<ModelStoragePlatform> { createPlatformModelStorage() }
    single<ModelDownloader> {
        KtorModelDownloader(
            httpClient = get(named(KoinQualifier.ModelDownloadHttpClient)),
            storage = get(),
        )
    }
    single { LlamatikLLMClient() }
    single {
        val kvManager = get<SharedKVManager>()
        LocalModelManager(
            llamatikClient = get(),
            storage = get(),
            downloader = get(),
            activeModelIdGetter = kvManager::getActiveModelId,
            activeModelIdSetter = kvManager::setActiveModelId,
        )
    }
    single<PromptExecutor> { MultiLLMPromptExecutor(get<LlamatikLLMClient>()) }
    single<WikiPackDataSource> { ComposeResourceWikiDataSource() }
    single<WikiRepository> { WikiRepositoryImpl(get()) }
    single { WikiAssistantEngine(get()) }
    single { WikiReplyVerifier() }
    single {
        WikiAssistantSessionManager(
            llamatikClient = get(),
            localModelManager = get(),
            promptExecutor = get(),
            wikiRepository = get(),
            assistantEngine = get(),
            replyVerifier = get(),
        )
    }
}