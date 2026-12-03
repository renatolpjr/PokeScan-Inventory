package br.com.pokescan.inventory

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import br.com.pokescan.inventory.data.inventory.work.CatalogSyncScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PokeScanApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var catalogSyncScheduler: CatalogSyncScheduler

    override fun onCreate() {
        super.onCreate()
        // Sem o catálogo local o reconhecimento não tem candidatos: baixa se estiver vazio e
        // aplica a sincronização semanal (configurável na aba Catálogo).
        catalogSyncScheduler.scheduleOnStartup()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
