package br.com.pokescan.inventory

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import br.com.pokescan.inventory.data.inventory.photos.PhotoOrganizationStartup
import br.com.pokescan.inventory.data.inventory.work.CatalogSyncScheduler
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Named

@HiltAndroidApp
class PokeScanApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var catalogSyncScheduler: CatalogSyncScheduler

    @Inject
    lateinit var photoOrganizationStartup: PhotoOrganizationStartup

    /** Põe a chave nas imagens da PokéWallet e passa esses downloads pela cota. */
    @Inject
    @Named("cardImages")
    lateinit var cardImagesClient: OkHttpClient

    override fun onCreate() {
        super.onCreate()
        // Sem o catálogo local o reconhecimento não tem candidatos: baixa se estiver vazio e
        // aplica a sincronização semanal (configurável na aba Catálogo).
        catalogSyncScheduler.scheduleOnStartup()
        // Fotos de cartas já reconhecidas vão para Imagens/PokeScan/<lote>/<SKU>.jpg.
        photoOrganizationStartup.run()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { cardImagesClient })) }
            .build()

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
