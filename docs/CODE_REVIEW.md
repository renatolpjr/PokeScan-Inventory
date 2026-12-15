# Code Review — PokéScan Inventory

Auditoria técnica de 02/12/2026 sobre a branch `feature/fase3-4-reconhecimento-ui`.
Legenda: `[ ]` pendente · `[x]` concluído · `[~]` parcial / com ressalva (ver nota).

Cada item tem um ID (C = Crítico, I = Importante, M = Melhoria) e a etapa do plano em que será tratado.

---

## 0. Estabilização (pré-requisito)

- [x] **E1** — Rodar `./gradlew test` e `:app:assembleDebug` com sucesso (etapa 1) — _73 testes unitários passando (0 falhas) e `:app:assembleDebug` OK — APK debug 107 MB (antes ~235 MB)_
- [x] **E2** — Commitar pendências: campo de API key, rotas type-safe, `abiFilters`, modelo `.tflite` (etapa 1) — _commit `60c525c`_
- [x] **E3** — `SettingsScreen.kt` (`ApiKeySection`): trocar `rememberSaveable` por `remember` para não persistir a API key no estado salvo (etapa 1) — _feito_

---

## 1. Crítico

### 1.1 Background / WorkManager
- [x] **C1** — `BatchScanNotificationFactory.kt` (`create`) + `AndroidManifest.xml`: `ForegroundInfo` sem `foregroundServiceType` e `SystemForegroundService` sem `dataSync` → `MissingForegroundServiceTypeException` no Android 14+ (etapa 2) — _manifest com `SystemForegroundService` `dataSync` + `ForegroundInfo` com tipo_

### 1.2 CameraX
- [x] **C2** — `CaptureScreen.kt` (`CameraPreview.update`): `bind()` a cada recomposição reinicia a câmera e derruba capturas em andamento (etapa 3) — _bind em `LaunchedEffect(permissão, lifecycle)`, `PreviewView` lembrado, `release()` no `DisposableEffect`_
- [x] **C3** — `CameraCaptureController.kt` (`bind`): `ImageAnalysis` na main thread, alocação/boxing por frame, `imageProxy.close()` fora de `finally` (etapa 3) — _executor dedicado, média por amostragem sem alocação, `close()` em `finally`, callback na main_

### 1.3 SAF / Main thread
- [x] **C4** — `CaptureScreen.kt` (`folderLauncher`) + `DocumentTreeImageCollector.collect`: varredura IPC bloqueante na main thread (ANR), escopo de UI, `SecurityException` não tratada (etapa 4) — _`DocumentTreeImageCollector` injetado no ViewModel, `suspend` em `Dispatchers.IO`, cancelável, `SecurityException` tratada_

### 1.4 Memória
- [x] **C8** — `OpenCvCardPreprocessor.kt` (`decodeBitmap`, `ensurePortrait`): decode em resolução cheia (risco de OOM) e orientação EXIF ignorada (etapa 5) — _decode com `inSampleSize` (lado máx. ~1600 px), orientação EXIF, processamento em `Dispatchers.Default`_

### 1.5 Integridade de dados
- [x] **C9** — _(encontrado na execução)_ `ScannedCardItemDao.upsertSummingStock`: `INSERT ... ON CONFLICT DO UPDATE` exige SQLite 3.24+; Android 8–10 (API 26–29, dentro do `minSdk`) têm SQLite 3.18–3.22 → falha ao salvar qualquer carta. Substituído por "busca + insert ou incremento" dentro da transação (etapa 6)
- [x] **C5** — `BatchScanWorker.kt` (`tcgdexId = "UNIDENTIFIED"`): todas as não identificadas do lote colapsam em um único SKU/linha (etapa 6) — _só AUTO_APPROVED usa SKU determinístico; demais recebem SKU provisório por foto_
- [x] **C6** — `BatchScanWorker.kt` (`name = "Carta identificada"`) + `QuickReviewViewModel.confirmarCandidato` (`colecao = null`): itens sem dados do catálogo vão para o CSV (etapa 6) — _worker preenche nome/coleção/número/raridade/imagem do catálogo; revisão repassa a coleção; SKU recalculado na confirmação_
- [x] **C7** — `CardDetailViewModel.salvarEdicao`: colisão do índice único `(batchId, sku)` derruba o app; `skuManuallyEdited` não marcado (etapa 6) — _`updateItemMergingDuplicates` soma estoque no item existente; erros viram mensagem; `skuManuallyEdited` marcado_

---

## 2. Importante

### 2.1 Reconhecimento e fila
- [x] **I1** — `DefaultCardRecognitionEngine.computeOcrScore`: compara código impresso (`SVI`) com `setId` (`sv01`) → nada é auto-aprovado (etapa 7) — _`CandidateCatalog.resolveSetId` usado no score + teste_
- [x] **I2** — `QuickReviewViewModel` (`init`/`avancar`): índice desloca com a lista refiltrada e pula cartas (etapa 7) — _item rastreado por id + teste de regressão_
- [x] **I3** — `WorkManagerBatchScheduler.enqueueBatch`: `ExistingWorkPolicy.KEEP` ignora entradas novas durante a execução (etapa 7) — _`APPEND_OR_REPLACE` + worker reconsulta a fila em laço_
- [x] **I4** — `BatchScanWorker.doWork`: entradas presas em `PROCESSING`; `FAILED` reprocessadas além de `MAX_ATTEMPTS` (etapa 7) — _`PROCESSING` retomadas; `FAILED` só até `MAX_ATTEMPTS`; cancelamento não marca falha_
- [x] **I5** — `BatchScanWorker`: `setForeground` em background (Android 12+) lança exceção sem tratamento (etapa 2) — _`setForeground` protegido_
- [x] **I6** — `CaptureViewModel.obtainOrCreateCameraBatchId` + `CaptureScreen`: lotes duplicados e capturas concorrentes (etapa 3) — _`Mutex` na criação do lote + uma captura por vez_

### 2.2 Performance / Coroutines
- [x] **I7** — Pipeline sem `Dispatchers.IO`: `TcgdexImageProvider`, transporte Gemini e OCR com chamadas bloqueantes (etapa 8) — _`withContext(Dispatchers.IO)` em `TcgdexImageProvider`, transporte Gemini e OCR; sanitização em `Default`_
- [x] **I8** — `runCatching` em funções `suspend` engole `CancellationException` (pausa não interrompe) (etapa 8) — _`runCatchingCancellable` (core-common) no motor e no provider; worker relança `CancellationException`_
- [x] **I9** — `TcgdexImageProvider`: detalhe + download + embedding por candidato sem cache (`VisionEmbeddingDao` não usado) (etapa 8) — _`RoomCandidateEmbeddingCache` sobre `VisionEmbeddingDao` (chave idioma+id, dimensão validada) + teste do codec_
- [x] **I10** — `MlKitStructuredOcrExtractor.extract`: `TextRecognizer` criado por carta e nunca fechado; bitmaps não reciclados (etapa 8) — _reconhecedores criados uma vez (singleton, `Closeable`), bitmap reciclado_

### 2.3 Compose / Edge-to-edge
- [x] **I11** — `MainActivity` sem `enableEdgeToEdge()`; `Scaffold` aninhados sem `consumeWindowInsets`; `CaptureOverlay` soma insets em dobro (etapa 10) — _`enableEdgeToEdge()`, `consumeWindowInsets` no NavHost, overlay usa só insets não consumidos_
- [x] **I12** — `CaptureOverlay`: `BlendMode.Clear` sem compositing offscreen (etapa 10) — _`graphicsLayer(compositingStrategy = Offscreen)`_

### 2.4 Dados / Segurança
- [x] **I13** — `DefaultSettingsRepository.buildOutputPath`: CSV salvo em `filesDir` inacessível ao usuário (etapa 9) — _exportação via SAF `CreateDocument("text/csv")`, escrita em `Dispatchers.IO`_
- [x] **I14** — `CsvExporter.escapeCsv`: sem proteção contra CSV/formula injection (etapa 9) — _textos iniciados por = + - @ tab/CR recebem apóstrofo; números preservados + teste_
- [x] **I15** — `RecognitionModule.provideTcgdexClient`: `isDebug = true` fixo (log HTTP em release) (etapa 9) — _log HTTP só quando o app é debuggable_
- [x] **I16** — `AndroidManifest.xml`: `allowBackup` sem regras; segredo cifrado restaurado sem a chave do Keystore (etapa 9) — _`data_extraction_rules.xml` e `backup_rules.xml` excluem `pokescan_secure_store`_
- [x] **I17** — Falta `POST_NOTIFICATIONS` (Android 13+) (etapa 2) — _permissão no manifest e pedida após a da câmera_
- [x] **I18** — Idioma fixo `"pt"` no SKU (`BatchScanWorker`) e `"Português"` no CSV, ignorando o idioma configurado (etapa 9) — _`CatalogLanguages` deriva código/nome do idioma configurado_

### 2.5 Build / Release
- [~] **I19** — `app/build.gradle.kts`: R8 desligado, `proguard-rules.pro` vazio (MediaPipe/protobuf, OpenCV, serialização), sem `signingConfig` (etapa 11) — _R8 + `shrinkResources` ligados, regras para MediaPipe/protobuf/OpenCV/rotas, `signingConfig` por variáveis `POKESCAN_*`. **`assembleRelease` não foi executado** (máquina com 8 GB): validar antes de publicar_
- [x] **I20** — `build-logic`: `-Xcontext-receivers` depreciado no Kotlin 2.x (etapa 11) — _flag removida das 4 convenções (não havia uso de context receivers)_
- [x] **I21** — `gradle.properties`: `-Xmx4g` derruba o daemon em máquinas de 8 GB (etapa 11) — _`-Xmx2g` + `kotlin.daemon.jvmargs=-Xmx1g`_

---

## 3. Melhorias

- [x] **M1** — CameraX: obter `ProcessCameraProvider` uma vez; luminância ignora `rowStride` (etapa 3) — _provider obtido uma vez; `rowStride`/`pixelStride` respeitados_
- [x] **M2** — Permissão de câmera pedida a cada entrada, sem rationale nem estado "negada" (etapa 12) — _explicação + botão "Permitir câmera"; após negar, atalho para as configurações do app_
- [x] **M3** — `CardDetailRoute`: `confirmarExclusao` com `remember` (perde o diálogo ao girar) (etapa 12) — _`rememberSaveable`_
- [x] **M4** — `salvarEdicao`: preço `"1.234,56"` vira `null` silenciosamente (etapa 12) — _`parsePreco` aceita 12,50 / 1.234,56 e avisa formato inválido_
- [x] **M5** — Acessibilidade: linhas com `Switch` sem `toggleable`/semântica mesclada (etapa 12) — _`Modifier.toggleable(role = Role.Switch)` na linha inteira (Configurações e Captura)_
- [x] **M6** — Tema do manifest `Theme.Material.Light` (flash claro no modo escuro) (etapa 12) — _tema `Theme.PokeScan` com variante `values-night`_
- [x] **M7** — `navigate(RevisaoRoute)` a partir do Inventário sem `launchSingleTop` (etapa 12) — _`launchSingleTop = true`_
- [x] **M8** — `takePersistableUriPermission` acumula grants nunca liberados (etapa 4) — _grants mais antigos liberados acima de 100_

---

## Histórico de execução

| Data | Itens | Commit | Observações |
|---|---|---|---|
| 02/12/2026 | E2, E3, C1–C9, I1–I6, I17, I18, M1, M4, M8 | `60c525c` | 71 testes passando; C9 encontrado durante a execução |
| 02/12/2026 | E1, I7–I16, I19–I21, M2, M3, M5–M7 | `ffa3fc1` | 73 testes passando, `assembleDebug` OK; I19 parcial (release não executado) |

## Pendências fora deste review
- Executar `./gradlew :app:assembleRelease` numa máquina com mais memória e testar o APK minificado (MediaPipe/OpenCV são os pontos de risco do R8).
- Validação em aparelho físico: câmera, iluminação, OCR japonês, foreground service no Android 14+ e app em Android 8–10 (C9).
- Atualizar AGP/Kotlin/Compose BOM (nota histórica de dez/2024; o AGP já foi migrado para 9.5.3. Veja `AUDITORIA.md` para o estado atual).
