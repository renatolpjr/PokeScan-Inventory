# PokéScan Inventory — Fase 2 (Captura & Fila em Lote)

**Resumo de entrega — verificado com output real do Gradle**
Projeto: `/home/ubuntu/pokescan_inventory` · Repositório: `renatolpjr/PokeScan-Inventory`

---

## Resultado da verificação

Bateria completa executada com `--console=plain`. Todos os módulos passaram, sem falhas e sem warnings de índice do Room.

| Módulo | Testes | Falhas | Erros |
|---|---:|---:|---:|
| `feature-capture` | 11 | 0 | 0 |
| `core-database` | 3 | 0 | 0 |
| `data-inventory` | 6 | 0 | 0 |
| `domain-inventory` | 8 | 0 | 0 |
| `core-network` | 2 | 0 | 0 |
| `core-datastore` | 2 | 0 | 0 |
| `core-security` | 2 | 0 | 0 |
| `data-catalog` | 3 | 0 | 0 |
| **Total** | **37** | **0** | **0** |

`app:assembleDebug` produziu `app-debug.apk` com 13.630.117 bytes. `core-database:kspDebugKotlin --rerun-tasks` não emitiu nenhum warning de índice, confirmando a limpeza da dívida técnica herdada da Fase 1.

Comando executado:

```bash
./gradlew :feature-capture:testDebugUnitTest :core-database:testDebugUnitTest \
  :data-inventory:testDebugUnitTest :domain-inventory:test \
  :core-network:testDebugUnitTest :core-datastore:testDebugUnitTest \
  :core-security:testDebugUnitTest :data-catalog:testDebugUnitTest \
  :app:assembleDebug
```

---

## Correções aplicadas nesta rodada

Duas falhas reais de compilação impediam o build, e ambas foram reproduzidas antes de corrigir.

A primeira estava em `CaptureScreen.kt`: `Unresolved reference 'safeDrawing'`. A referência totalmente qualificada `androidx.compose.foundation.layout.WindowInsets.safeDrawing` não resolvia porque `safeDrawing` é uma propriedade de extensão que exige import explícito. Corrigido com os imports `androidx.compose.foundation.layout.safeDrawing` e `androidx.compose.foundation.layout.WindowInsets`.

A segunda estava em `DatabaseModule.kt`: `Unresolved reference 'Room'` e `Cannot access 'androidx.room.RoomDatabase' which is a supertype of 'PokeScanDatabase'`. A causa era escopo de dependência — `core-database` declarava `androidx.room:room-runtime` como `implementation`, então o módulo `app` não enxergava `RoomDatabase` nem os tipos dos DAOs expostos nas assinaturas. Trocado para `api(libs.androidx.room.runtime)`, o que propaga o tipo para os consumidores.

Um teste também estava incorreto, não o código: `OverlayFrameCalculatorTest > ocupa aproximadamente 78 porcento da area util` assumia que a altura seria sempre o fator limitante. Em 411×891 dp, com proporção 63:88, a largura é que limita. O teste foi dividido em dois casos corretos — tela estreita (limitada pela largura) e tela larga (78% da altura) — ambos passando.

---

## Arquivos criados na Fase 2

### Módulo `feature/feature-capture`

| Arquivo | Responsabilidade |
|---|---|
| `overlay/OverlayFrameCalculator.kt` | Calcula o retângulo 63:88 centralizado, respeitando insets e limite de 94% da largura |
| `overlay/LuminanceStabilityDetector.kt` | Detecta estabilidade entre frames por variância de luminância |
| `overlay/BurstCaptureDebouncer.kt` | Debounce do disparo contínuo, padrão 1200 ms |
| `camera/CameraController.kt` | Bind de Preview, ImageCapture e ImageAnalysis via CameraX |
| `picker/QueueEntryMapper.kt` | Converte URIs do Photo Picker em entradas de fila preservando ordem |
| `saf/DocumentTreeImageCollector.kt` | Varredura recursiva da árvore SAF com filtro de extensão e ordenação determinística |
| `ui/CaptureScreen.kt` | Tela Compose com preview, overlay, permissão e ações de captura |
| `ui/CaptureViewModel.kt` | Estado da captura, permissão e enfileiramento |
| `model/OverlayFrame.kt` | Value object do retângulo calculado |

### Domínio e dados da fila

| Arquivo | Responsabilidade |
|---|---|
| `domain-inventory/.../EnqueueBatchUseCase.kt` | Cria lote, insere entradas em ordem e dispara o worker, em transação |
| `domain-inventory/.../PauseBatchUseCase.kt` | Pausa o lote persistindo o estado |
| `domain-inventory/.../ResumeBatchUseCase.kt` | Retoma apenas itens PENDING/FAILED |
| `domain-inventory/.../ObserveBatchProgressUseCase.kt` | Combina WorkInfo e estado do Room em Flow de progresso |
| `domain-inventory/.../BatchQueueRepository.kt` | Contrato de fila |
| `domain-inventory/.../BatchScheduler.kt` | Contrato de agendamento |
| `data-inventory/.../RoomBatchQueueRepository.kt` | Implementação Room da fila |
| `data-inventory/.../WorkManagerBatchScheduler.kt` | Unique work por `batch_scan_<batchId>` com `KEEP` |
| `data-inventory/.../BatchScanWorker.kt` | `@HiltWorker` CoroutineWorker com progresso, retry e foreground |
| `data-inventory/.../NoOpRecognitionStage.kt` | Estágio substituível que retorna UNIDENTIFIED nesta fase |

### Infraestrutura

| Arquivo | Responsabilidade |
|---|---|
| `app/.../PokeScanApplication.kt` | Implementa `Configuration.Provider` com `HiltWorkerFactory` |
| `app/.../di/DatabaseModule.kt` | Provê o banco e os DAOs |
| `core-database/.../entity/CatalogCardEntity.kt` | Índice `idx_cards_set_lang` adicionado |
| `core-database/.../entity/PrintedCodeMapEntity.kt` | Índice `idx_printed_code_set_lang` adicionado |

---

## Decisões de projeto

O overlay usa a proporção física real da carta (63 mm × 88 mm) e nunca distorce: calcula a altura desejada como 78% da área útil, deriva a largura pela proporção e, se essa largura exceder 94% da tela, inverte o cálculo para limitar pela largura. Isso mantém a moldura correta tanto em telefones estreitos quanto em tablets.

O disparo contínuo combina dois filtros independentes: o debounce temporal de 1200 ms evita rajadas, e o detector de estabilidade por variância de luminância evita capturar com a carta em movimento. Ambos são puros e testáveis sem Android.

A pausa não destrói progresso. O worker marca cada entrada como DONE, FAILED ou SKIPPED no Room, e a retomada reenfileira apenas PENDING e FAILED — itens DONE nunca são reprocessados, o que torna a operação idempotente por construção.

O unique work usa `batch_scan_<batchId>` com `ExistingWorkPolicy.KEEP`, impedindo que toques repetidos no botão criem dois workers concorrentes para o mesmo lote.

O retry usa backoff exponencial com limite de 3 tentativas por item e grava `lastError` em cada falha. O worker só retorna `Result.retry()` quando restam itens recuperáveis; caso contrário encerra com `Result.success()` e os itens ficam marcados como FAILED para revisão manual.

---

## Pendências e riscos

O comportamento real de câmera não foi validado em dispositivo físico. Toda a lógica de overlay, debounce e estabilidade tem teste unitário, mas o bind do CameraX, o foco automático e a qualidade do JPEG dependem de hardware e não podem ser verificados neste ambiente.

O SAF foi testado com `DocumentFile` em unidade, não contra um provedor real. Provedores como Google Drive podem retornar nomes ou MIME types inconsistentes, e a varredura recursiva pode ser lenta em árvores grandes.

A notificação de foreground não foi validada em API 34 com as restrições de `FOREGROUND_SERVICE_DATA_SYNC`, que exigem declaração de tipo no manifesto e podem ser rejeitadas em runtime.

A publicação no GitHub por `git push` falhou três vezes com 403 mesmo após reautenticação retornar o usuário `renatolpjr`, enquanto a API do repositório reporta `permissions.push = true`. A via adotada passa a ser a API REST, que não depende da camada de credencial do git.

Nada das Fases 3 e 4 foi implementado: não há OpenCV, ML Kit, MediaPipe, `VisionFallbackProvider` real nem telas de revisão e configurações.
