package br.com.pokescan.inventory.data.inventory.work

import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.core.model.QueueStatus
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.BatchQueueRepository
import br.com.pokescan.inventory.domain.inventory.BuildSkuUseCase
import br.com.pokescan.inventory.domain.inventory.CatalogLanguages
import br.com.pokescan.inventory.domain.inventory.QueueEntrySnapshot
import br.com.pokescan.inventory.domain.inventory.RecognitionStage
import br.com.pokescan.inventory.domain.inventory.UNIDENTIFIED_ID
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateScheduler
import br.com.pokescan.inventory.domain.inventory.UpsertScannedCardUseCase
import br.com.pokescan.inventory.domain.inventory.photos.ItemPhotoOrganizer
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.UUID

@HiltWorker
class BatchScanWorker @AssistedInject constructor(
    @Assisted appContext: android.content.Context,
    @Assisted workerParams: WorkerParameters,
    private val queueRepository: BatchQueueRepository,
    private val upsertScannedCardUseCase: UpsertScannedCardUseCase,
    private val buildSkuUseCase: BuildSkuUseCase,
    private val recognitionStage: RecognitionStage,
    private val notificationFactory: BatchScanNotificationFactory,
    private val clockProvider: ClockProvider,
    private val settingsDataStore: SettingsDataStore,
    private val priceUpdateScheduler: PriceUpdateScheduler,
    private val photoOrganizer: ItemPhotoOrganizer,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val batchId = inputData.getString(KEY_BATCH_ID) ?: return Result.failure()

        val catalogSettings = settingsDataStore.catalogSettings.first()
        val catalogLanguage = catalogSettings.catalogLanguage
        val languageCode = CatalogLanguages.skuCode(catalogLanguage)
        val languageName = CatalogLanguages.displayName(catalogLanguage)

        val attempted = mutableSetOf<String>()
        var processed = 0
        var failed = 0
        var foregroundStarted = false

        // Reconsulta a fila a cada volta: entradas adicionadas durante a execução
        // (ex.: fotos novas do lote da câmera) também são processadas.
        while (true) {
            val pending = eligibleEntries(batchId).filterNot { it.id in attempted }
            if (pending.isEmpty()) break

            if (!foregroundStarted) {
                promoteToForeground(progress = 0, total = pending.size, failed = 0)
                foregroundStarted = true
            }

            for (entry in pending) {
                attempted += entry.id
                val total = attempted.size + (pending.size - pending.indexOf(entry) - 1)
                val nextAttempts = entry.attempts + 1
                queueRepository.updateEntryStatus(
                    entryId = entry.id,
                    status = QueueStatus.PROCESSING,
                    attempts = nextAttempts,
                    lastError = null,
                    updatedAt = clockProvider.now(),
                )

                val result = try {
                    processEntry(entry, batchId, catalogSettings, catalogLanguage, languageCode, languageName)
                    null
                } catch (e: CancellationException) {
                    // Pausa/cancelamento: a entrada fica em PROCESSING e é retomada na próxima execução.
                    throw e
                } catch (e: Exception) {
                    e
                }

                if (result == null) {
                    queueRepository.updateEntryStatus(
                        entryId = entry.id,
                        status = QueueStatus.DONE,
                        attempts = nextAttempts,
                        lastError = null,
                        updatedAt = clockProvider.now(),
                    )
                    processed += 1
                } else {
                    failed += 1
                    queueRepository.updateEntryStatus(
                        entryId = entry.id,
                        status = QueueStatus.FAILED,
                        attempts = nextAttempts,
                        lastError = result.message ?: result.javaClass.simpleName,
                        updatedAt = clockProvider.now(),
                    )
                }

                val current = processed + failed
                setProgress(
                    workDataOf(
                        KEY_PROGRESS_PROCESSED to current,
                        KEY_PROGRESS_TOTAL to total,
                        KEY_PROGRESS_FAILED to failed,
                        KEY_PROGRESS_CURRENT_ITEM to entry.uri,
                    ),
                )
                promoteToForeground(progress = current, total = total, failed = failed)
            }
        }

        val hasRecoverable = queueRepository.getEntriesByStatuses(batchId, setOf(QueueStatus.FAILED))
            .any { it.attempts < MAX_ATTEMPTS }
        // Cartas novas no inventário: busca os preços (MYP Cards) em segundo plano.
        if (processed > 0) priceUpdateScheduler.updateInventoryPrices(force = false)
        return if (hasRecoverable) Result.retry() else Result.success()
    }

    /**
     * PENDING, PROCESSING (interrompidas por pausa ou morte do processo — o trabalho é único
     * por lote, então não há outro worker processando-as) e FAILED com tentativas restantes.
     */
    private suspend fun eligibleEntries(batchId: String): List<QueueEntrySnapshot> =
        queueRepository.getEntriesByStatuses(
            batchId,
            statuses = setOf(QueueStatus.PENDING, QueueStatus.PROCESSING, QueueStatus.FAILED),
        ).filter { it.status != QueueStatus.FAILED || it.attempts < MAX_ATTEMPTS }

    private suspend fun processEntry(
        entry: QueueEntrySnapshot,
        batchId: String,
        catalogSettings: br.com.pokescan.inventory.core.model.CatalogSettings,
        catalogLanguage: String,
        languageCode: String,
        languageName: String,
    ) {
        val stage = recognitionStage.recognize(entry.uri, batchId)
        // O idioma da carta pode vir do rodapé (ex.: carta inglesa com o app em português).
        val cardLanguage = stage.language ?: catalogLanguage
        val cardLanguageCode = if (stage.language != null) CatalogLanguages.skuCode(cardLanguage) else languageCode
        val cardLanguageName = if (stage.language != null) CatalogLanguages.displayName(cardLanguage) else languageName
        val identifiedId = stage.tcgdexId
        var catalogCard = identifiedId?.let { upsertScannedCardUseCase.findCatalogCard(it, cardLanguage) }
        // O rodapé lido completa o que o catálogo não tem (coleções da PokéWallet): o total impresso
        // vai para a coleção (numeração "246/208" e código do MYP das próximas cartas) e a raridade
        // impressa ("SAR") para a carta. Só quando o número lido é o da carta escolhida.
        if (identifiedId != null && catalogCard != null && sameNumber(catalogCard.numero, stage.printedNumber)) {
            val learnedTotal = stage.printedTotal?.trimStart('0')?.toIntOrNull()?.let { total ->
                runCatching { upsertScannedCardUseCase.learnPrintedTotal(identifiedId, cardLanguage, total) }.getOrDefault(false)
            } == true
            val learnedRarity = stage.printedRarity?.let { rarity ->
                runCatching { upsertScannedCardUseCase.learnRarity(identifiedId, cardLanguage, rarity) }.getOrDefault(false)
            } == true
            if (learnedTotal || learnedRarity) catalogCard = upsertScannedCardUseCase.findCatalogCard(identifiedId, cardLanguage)
        }
        val printedFullNumber = printedFullNumber(catalogCard?.numero, stage.printedNumber, stage.printedTotal)
        val autoApproved = identifiedId != null && stage.reviewStatus == ReviewStatus.AUTO_APPROVED

        // Só cartas aprovadas automaticamente usam o SKU determinístico (e somam estoque).
        // As demais recebem SKU provisório único por foto, para não colapsar cartas
        // diferentes numa mesma linha; o SKU definitivo é gerado na confirmação.
        val skuSourceId = if (autoApproved) {
            identifiedId!!
        } else {
            "${identifiedId ?: UNIDENTIFIED_ID}-P${entry.id.take(PROVISIONAL_ID_LENGTH)}"
        }
        val sku = buildSkuUseCase.execute(
            tcgdexId = skuSourceId,
            languageCode = cardLanguageCode,
            cardVersion = catalogSettings.defaultCardVersion,
            condition = catalogSettings.defaultCondition,
            skuManuallyEdited = false,
            currentSku = null,
        )
        val now = clockProvider.now()
        val item = ScannedCardItem(
            id = UUID.randomUUID().toString(),
            batchId = batchId,
            tcgdexId = identifiedId ?: UNIDENTIFIED_ID,
            sku = sku,
            name = catalogCard?.nome ?: if (identifiedId == null) "Carta não identificada" else identifiedId,
            expansion = catalogCard?.colecao,
            cardNumber = printedFullNumber,
            rarity = catalogCard?.raridade ?: stage.printedRarity,
            tcgdexImageUrl = catalogCard?.imagemUrl,
            language = cardLanguageName,
            languageCode = cardLanguageCode,
            cardVersion = catalogSettings.defaultCardVersion,
            condition = catalogSettings.defaultCondition,
            stock = 1,
            localPhotoUri = entry.uri,
            confidenceScore = stage.confidenceScore,
            reviewStatus = stage.reviewStatus,
            createdAt = now,
            updatedAt = now,
            recognitionIssue = stage.diagnosis.takeIf { !autoApproved },
        )
        val remainingId = upsertScannedCardUseCase.execute(item)
        if (stage.topCandidateIds.isNotEmpty()) {
            upsertScannedCardUseCase.saveCandidates(batchId, sku, stage.topCandidateIds)
        }
        // Reconhecida com SKU definitivo: a foto vai para Imagens/PokeScan/<lote>/<SKU>.jpg.
        // As que precisam de revisão são organizadas quando o usuário confirmar a carta.
        if (autoApproved) photoOrganizer.organizeAfterSave(item, remainingId)
    }

    /**
     * No Android 12+ iniciar foreground service com o app em background lança
     * ForegroundServiceStartNotAllowedException (subclasse de IllegalStateException).
     * Nesse caso o lote segue processando sem notificação, em vez de falhar.
     */
    private suspend fun promoteToForeground(progress: Int, total: Int, failed: Int) {
        try {
            setForeground(notificationFactory.create(progress = progress, total = total, failed = failed))
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Não foi possível promover o worker a foreground: ${e.javaClass.simpleName}")
        }
    }

    companion object {
        private const val TAG = "BatchScanWorker"
        private const val PROVISIONAL_ID_LENGTH = 8
        const val KEY_BATCH_ID = "batch_id"
        const val KEY_PROGRESS_PROCESSED = "progress_processed"
        const val KEY_PROGRESS_TOTAL = "progress_total"
        const val KEY_PROGRESS_FAILED = "progress_failed"
        const val KEY_PROGRESS_CURRENT_ITEM = "progress_current_item"
        const val MAX_ATTEMPTS = 3
    }
}
