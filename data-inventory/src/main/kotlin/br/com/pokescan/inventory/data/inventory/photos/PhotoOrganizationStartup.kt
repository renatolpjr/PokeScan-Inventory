package br.com.pokescan.inventory.data.inventory.photos

import android.util.Log
import br.com.pokescan.inventory.core.common.ApplicationScope
import br.com.pokescan.inventory.core.common.Dispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.domain.inventory.photos.ItemPhotoOrganizer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Na abertura do app: leva para Imagens/PokeScan/<lote> as fotos das cartas reconhecidas antes
 * desta função existir (e as que falharam antes). Idempotente: foto já no lugar não muda.
 */
@Singleton
class PhotoOrganizationStartup @Inject constructor(
    private val organizer: ItemPhotoOrganizer,
    @ApplicationScope private val scope: CoroutineScope,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    fun run() {
        scope.launch(ioDispatcher) {
            val moved = organizer.organizeAll()
            if (moved > 0) Log.i(TAG, "Fotos organizadas na abertura: $moved")
        }
    }

    private companion object {
        const val TAG = "PokeScanPhotos"
    }
}
