# PokéScan Inventory — contexto para o Claude

App Android (Kotlin + Jetpack Compose) que fotografa cartas de Pokémon TCG, identifica cada uma
no aparelho com o catálogo da [TCGdex](https://tcgdex.dev) e exporta um CSV de inventário
(UPSERT). O dono do projeto se comunica em **português**: responda em português.

## Estado atual
- `main` contém as fases 0–6 (PR #3 já mesclado). Trabalho novo: branch `claude/project-thread-*`
  mesclado na `main` quando o dono pedir.
- Fases 0–4 entregues; a "Fase 5" (motores reais de visão) está implementada e testada num
  aparelho real (Galaxy S24 Ultra, Android 17): as cartas `CRI EN 041/086` (Gourgeist ex) e
  `DLR PT 065/103` (Liepard) são reconhecidas.
- Controle de qualidade: `docs/CODE_REVIEW.md` (auditoria). `assembleRelease` com R8 roda sem avisos
  (APK ~85 MB) e o release assinado com a chave de debug abriu no S24 sem crash (dez/2026).

## Build, testes e execução
```powershell
.\gradlew testDebugUnitTest :domain-inventory:test :domain-recognition:test :core-common:test
.\gradlew :app:assembleDebug
.\gradlew :app:installDebug      # instala no aparelho conectado (USB ou Wi-Fi)
python tools\scripts\check_16kb.py app\build\outputs\apk\debug\app-debug.apk
```
- Qualquer JDK 17+ (o do Android Studio serve). **Não** reintroduza `jvmToolchain(17)` no
  `build-logic`: o sync do Android Studio quebra.
- AGP 8.13.2 / Gradle 8.13 / compileSdk 35 / minSdk 26. `gradle.properties` usa `-Xmx2g`
  (máquina de 8 GB). Builds são lentos: rode em segundo plano.
- Abrir no Android Studio a pasta `PokeScan-Inventory` (não a pasta acima). Run config em
  `.run/app.run.xml`. Guia de aparelho/logs: `docs/EXECUTAR_NO_DISPOSITIVO.md`.
- APK só com ABIs ARM (`abiFilters`); para emulador x86_64 use `-PincludeX86=true`.
- Toda `.so` precisa estar alinhada a 16 KB (Android 15+): após mexer em OpenCV/MediaPipe/
  CameraX/ML Kit, rode `check_16kb.py`.

## Módulos
`app` · `core-*` (common, designsystem/tema+prévias, model, database/Room, datastore, network/Retrofit, security) ·
`domain-inventory` · `domain/domain-recognition` · `data-inventory` · `data-catalog` ·
`data/data-recognition` · `vision/*` (opencv, ocr/ML Kit, embedding/MediaPipe, fallback/Gemini) ·
`feature/*` (capture, inventory, settings, catalog).

## Padrões de código (skill `android-development` em `.claude/skills/`)
- Telas: `XxxRoute` (ViewModel, eventos, navegação) chama `XxxScreen(state, onAction, ...)` sem
  ViewModel, com `@ThemePreviews` e testes de UI Compose em Robolectric (`InventoryScreensUiTest`).
  Ações como `sealed interface` (`InventoryAction`, `CardDetailAction`, `QuickReviewAction`) e
  `viewModel::onAction`.
- Eventos únicos: `Channel(BUFFERED).receiveAsFlow()` no ViewModel + `ObserveAsEvents` (core-designsystem)
  na tela. Navegação decide pelo tipo (`InventoryEvent.CartaRemovida`), **nunca** pelo texto da mensagem.
- Estado: `combine(...).stateIn(WhileSubscribed(5_000))`; teste de ViewModel precisa coletar `uiState`.
- Coroutines: injete `@Dispatcher(PokeScanDispatchers.IO) CoroutineDispatcher` e `@ApplicationScope
  CoroutineScope` (core-common, `CoroutinesModule` no app); não crie `CoroutineScope(...)` solto.
- Room: nova versão = nova `Migration` em `PokeScanDatabase.ALL_MIGRATIONS` + schema exportado;
  `PokeScanDatabaseMigrationTest` valida cada passo e a preservação dos dados.
- Testes com DataStore: arquivo em `TemporaryFolder`, nunca caminho fixo (guarda valores entre execuções).

## Interface (design system em `core-designsystem`)
- Skills de UI em `.claude/skills/`: `mobile-android-design` (wshobson/agents, MIT), `edge-to-edge`,
  `jetpack-compose-performance` e `adaptive` (android/skills, Apache 2.0). Consulte antes de mexer em telas.
- Tema próprio (`PokeScanTheme`): paleta índigo suave gerada da semente `#4F5BD5` (`Color.kt`),
  tipografia do sistema com pesos ajustados (`Type.kt`, `TextStyle.tabular` para números), cantos
  6/10/14/20/28 dp (`Shape.kt`), `Spacing` (grade de 4 dp) e `PokeScanTheme.statusColors`
  (sucesso/atenção). `dynamicColor` é **falso** por padrão (identidade do app).
- Componentes: `SectionCard`, `SectionHeader`, `StatusPill`, `EmptyState`, `LoadingState`. Prefira-os
  a `Card`/textos soltos.
- Edge-to-edge: o `Scaffold` raiz só aplica a barra inferior; cada destino (exceto Captura) passa por
  `StatusBarSafe`. A Captura desenha a câmera sob a barra de status, força tema escuro e ícones claros.
  `adjustResize` + `imePadding()` nas telas com campos (detalhe, Ajustes).
- Animações discretas: `animateItem()` nas listas, `animateColorAsState`/`animateFloatAsState` em
  seleção e progresso, fade de 180 ms entre telas. Nada de animação contínua.

## Como o reconhecimento funciona
1. `BatchScanWorker` (WorkManager + Hilt) processa a fila; `EngineRecognitionStage` chama o
   `DefaultCardRecognitionEngine`.
2. **Recorte** (`OpenCvCardPreprocessor`): decode reduzido (~1600 px) + EXIF; quadrilátero
   (Canny/approxPolyDP) → senão retângulo mínimo do maior contorno → senão crop central.
3. **OCR** (`MlKitStructuredOcrExtractor`) entrega linhas com posição (e largura) → `CardTextParser`:
   **rodapé primeiro** (`CÓDIGO(3) IDIOMA(2) [REG] NNN/NNN`, tolerante a texto grudado como
   `CRIEN041/086` e `PT`→`PI`; promos; `TG05/TG30`), nome e PS/HP pela posição.
   - **Rodapé em alta resolução** (`FooterRoiPlanner` + `RoiFooterRefiner`): se o rodapé não casou,
     a linha da numeração (`036/103`) vira âncora e a região em volta é relida da foto ORIGINAL
     (`BitmapRegionDecoder`, 40–80 px por linha, `CroppedCardImage.source` guarda os cantos do recorte
     no arquivo), depois com variantes `OcrRoiEnhancer` (CLAHE, invertida, binarizada). Log: `rodape_roi=`.
   - Chinês: reconhecedor `zh` do ML Kit via Play Services (`ocr_chinese` no manifest do vision-ocr),
     usado quando a escrita detectada é chinesa ou o catálogo é `zh-*`; sem o modelo baixado, vale o japonês.
   - Barra lida como "1" entre números de 3 dígitos (`2461208` → `246/208`) é corrigida no parser.
4. **Idioma do rodapé escolhe o catálogo**; se a coleção não estiver nele, tenta os outros.
5. **Candidatas** (`RoomCandidateCatalog`): sigla+número → coleção inteira → nome+número →
   número+total impresso → nome. Sigla vira coleção pelo mapa fixo ou por
   `catalog_sets.printedCode` (sincronizado).
6. **Score**: texto 60% + similaridade visual 40% (MobileNetV3 do MediaPipe, cache em
   `vision_embeddings`). Sigla+número+total batendo = texto 100%. ≥85 = aprovada automaticamente.
7. Diagnóstico por foto no Logcat, tag `PokeScanRecognition`.

## Catálogo (armadilhas importantes)
- Na TCGdex, **`pt-br` é só o TCG Pocket (digital)**. O TCG físico em português é **`pt`**.
  Catálogos principais: `pt`, `en`, `ja`, `zh-tw` (`zh-cn` não tem imagens).
- Sincronização: `CatalogSyncWorker`/`CatalogSyncManager` usam `GET /sets` e `GET /sets/{id}`
  (a lista `/cards?set=` não informa a coleção). Na abertura só sincroniza se o catálogo estiver
  vazio; o resto pela aba **Catálogo** (manual, por idioma, por coleção, ou semanal automático).
- Sem catálogo sincronizado nada é reconhecido. Itens não identificados podem ser reprocessados
  no Inventário (aba "Não identificadas").

## Armadilhas já encontradas (não repetir)
- `BitmapFactory` com `inJustDecodeBounds` **sempre** devolve `null`: não use como sinal de falha.
- UPSERT do SQLite (`ON CONFLICT DO UPDATE`) não existe no Android 8–10: use busca + insert/update.
- O WorkManager precisa do inicializador automático removido no manifest (usa `HiltWorkerFactory`).
- Abas da barra inferior: navegar sempre com `navigateToTab` (salva/restaura estado por aba).
- Coil 3 precisa de `coil-network-okhttp` para carregar URLs.
- `android.util.*` nos testes JVM retorna valores padrão (`unitTests.isReturnDefaultValues`).

## Preços (MYP Cards) — fase 6
- API pública `https://mypcards.com/api/v1/` (doc: https://mypcards.github.io/mypcards-api/).
  Sem token: **10 req/min por rota**; com `X-Api-Token`: 60. Atribuição visível ao MYP Cards é
  obrigatória onde os preços aparecem (detalhe da carta e Configurações já mostram).
- Código da carta: `pokemon_<sigla>_<num>/<total>` em Base64 em `GET /pokemon/precos/{b64}`.
  O formato muda por coleção (`cri_041/086`, `tr_028/82`, `n2_026` sem total, `s8B` com
  maiúscula, até `pokemomn_` com erro de digitação) e a sigla pode diferir da TCGdex (RO→TR).
- `MypPriceResolver` (domain-inventory/pricing): produto já conhecido → formato aprendido da
  coleção → busca por nome (`/pokemon/carta/{nome}`, devolve o código exato) → variações
  `041/86` (a mais comum: 143 de 183 coleções), `041/086`, `41/86`, `41/086`, sem total. Cada acerto grava o formato em
  `myp_set_formats`; semente validada (183 coleções) em
  `data-inventory/src/main/assets/mypcards_sets.json`, gerada por `tools/mypcards/build_seed.py`.
  Detalhes e resultados: `docs/fases/fase6_precos.md`.
- Preço salvo em `market_prices` (tcgdexId + idioma): mínimo/médio do MYP (PT+EN); máximo =
  maior "menor preço" entre as impressões, nunca abaixo do médio (a API não dá o máximo real).
  Japonês/chinês usam só as ofertas daquele idioma. CSV: coluna `price` usa o preço manual ou,
  se vazio, o campo do MYP escolhido em Configurações (padrão: médio).
- `PriceUpdateWorker`: roda após cada lote reconhecido e pelo botão em Configurações; preços
  valem 7 dias. Roda em primeiro plano (notificação com progresso) e a barra aparece no
  Inventário, no detalhe e em Ajustes. Também busca a **raridade** (`GET /cards/{id}` da TCGdex,
  1 chamada por carta) e grava no catálogo e nos itens. Logcat: tag `PokeScanPrices`.
- **Preço de venda do item**: o campo escolhido em Ajustes ("Preço de venda preenchido com",
  mesma opção do CSV) é gravado no item pela atualização em lote (só se o preço estiver vazio ou
  já vier do MYP: `scanned_card_items.priceFromMarket = 1`) e pelo botão "Atualizar preço" do
  detalhe (sempre sobrescreve). Editar o preço à mão zera `priceFromMarket`.

## Registros (Ajustes → Registros)
- Tabela `app_logs` (banco v4); `AppLogger`/`AppLogRepository` em `domain-inventory/logging`,
  implementação `RoomAppLogRepository` (nunca lança; guarda 30 dias / 5000 linhas).
- Tipos: Preços, Dados da carta, Reconhecimento, Catálogo, Exportação, Sistema; níveis Info/Aviso/Erro.
  Tela com pesquisa, filtros por tipo/nível/período (hoje, 7, 30 dias, intervalo), detalhe
  ao tocar na linha (bottom sheet com seções Requisição/Resposta/Tempo, texto selecionável e
  copiar) e compartilhamento do que está filtrado.
- Registram: `PriceUpdateWorker`/`DefaultMarketPriceRepository`, `EngineRecognitionStage` (cada
  foto), `CatalogSyncWorker` e a exportação do CSV.
- **Chamadas HTTP**: `HttpCallLogInterceptor` (core-network) + `HttpCallRecorder` (data-inventory)
  gravam cada chamada ao MYP, à PokéWallet e à TCGdex (rápida): método, URL sem chave, código
  Base64 do MYP decodificado, status, ms e corpo até 4 KB, em seções `## Requisição/Resposta/Tempo`
  no `detail` (sem migração). Cabeçalhos nunca são gravados (é onde vão `X-Api-Token`/`X-API-Key`).

## Fontes de dados e catálogo chinês (PokéWallet)
- Dados da carta: cache local → TCGdex (timeout 4 s) → PokéWallet (`ResilientCardDataService`);
  cota da PokéWallet controlada pelo `BackupQuotaGuard` (100/h no plano gratuito; imagens contam).
- Chave da PokéWallet: Ajustes (criptografada no `SecretStore`) ou `POKEWALLET_API_KEY` no
  `local.properties` (fora do Git). **Nunca** grave a chave em código, logs, testes, docs ou commits.
- Catálogo chinês (`zh-tw`) vem da PokéWallet por padrão: ids `pw-…`, coleções `pw--NNN` com a
  sigla impressa (`30THC`, `CSV9.5C`). A PokéWallet não dá o total impresso: ele é aprendido do
  rodapé lido (`learnPrintedTotal`, só se vazio) e a raridade vem do código do rodapé (`SAR`, `AR`…).
  Números `pw` são gravados sem zeros e exibidos com zeros pela largura do total (`036/103`).
- MYP para `pw`: sigla sem ponto (`CSV9.5C` → `pokemon_csv95c_246/208`), tentada antes da busca por nome.

## Reconhecimento e edição manual
- Limite de aprovação automática configurável em Ajustes (padrão **60%**, 40–100); abaixo dele
  roda o fallback (Gemini) se configurado.
- No detalhe/revisão: Nome → Coleção (autocomplete a partir de 3 letras) → Número completo; digitar
  o número preenche os outros campos pelo catálogo (`ManualCardLookup`), mantendo os zeros digitados.
  Botão de reprocessar a foto no detalhe e na revisão rápida.

## CSV
- Padrão **COMPLETO** (chave nova `csvModeV2`; a antiga gravava ENXUTO, que deixa nome/coleção
  vazios). Opções em Ajustes: modo, codificação (UTF-8 com BOM / sem BOM / Windows-1252) e
  separador (vírgula / ponto e vírgula).
- `expansion` = nome da coleção, `edition` = sigla impressa, `cardNumber` = numeração completa
  (`041/086`), via `InventoryRepository.cardIdentity` (catálogo local + `printed_code_map`).

## Validação do reconhecimento (`tools/recognition-eval`)
Harness Python que replica o pipeline sobre 3 cartas por coleção da TCGdex com fotos simuladas.
Último resultado (`RESULTADOS.md`): variante "proposta" acerta 90,8% (pt), 74,1% (en),
55,9% (ja), 51,1% (zh-tw), com **0 aprovações automáticas erradas**. A lógica do app atual
(rodapé por ROIs, `roi.py`) é ainda mais nova que essa medição: rodar de novo com a variante
`roi` em `evaluate.py` é uma pendência. Dados e resultados não vão para o Git (reprodutíveis).

## Nomes latinos (cartas japonesas e chinesas) — banco v6
- Regra: `scanned_card_items.name` é **sempre** em letras latinas; o nome impresso em ideogramas/kana
  fica em `originalName` (exibido no detalhe, pesquisável no Inventário, coluna `original_name` no fim
  do CSV). `catalog_cards.name` continua o impresso (o OCR compara com ele); `latinName` é o latino
  (`""` = já era latino). A regra mora em `ItemNames` e é aplicada pelo `RoomInventoryRepository` a
  cada gravação; o `LatinNameBackfill` completa catálogo e itens antigos na abertura e após sincronizar.
- `LatinNameResolver` (domain-inventory/naming), nesta ordem: dicionário de itens em inglês (PokéAPI)
  → energia básica → **Pokémon** = espécie em inglês (PokéAPI, por nome ja/zh) + formas (Mega, Hisuian,
  Radiant, máscaras da Ogerpon...), donos (`ロケット団の` → Team Rocket's) e sufixo (ex, VMAX...) →
  nome da mesma carta no **TCG indonésio** da TCGdex (Treinadores; latino, mas em indonésio) →
  romanização (kana → romaji; ideogramas pelo ICU `Han-Latin`, Android 10+).
- Dicionário: `data/data-recognition/src/main/assets/latin_names.tsv`, gerado por
  `tools/latin-names/build_latin_names.py` (PokéAPI + TCGdex ja/zh-tw/id). O script também gera
  `domain-inventory/src/test/resources/latin_names_validation.tsv`: o `LatinNameResolverTest` exige
  ≥98% (hoje 99,1% de 800 Pokémon; as 7 diferenças são inglês × indonésio, ex. "Cornerstone Mask Ogerpon").
- Preços: a busca por nome no MYP usa o nome latino só quando ele é inglês (Pokémon/itens/energias).
- **Coleção** segue a mesma regra (`LatinSetNames`): `expansion` do item, `colecao` da revisão e
  `setName` do CSV em inglês pelo id da TCGdex (`SV6` → Mask of Change, igual em `ja` e `zh-tw`);
  fora do dicionário, romanização + id. `catalog_sets.name` continua o impresso; o backfill corrige itens antigos.

## Japonês: sigla = id da coleção
- As coleções `ja`/`zh-tw` da TCGdex vêm com `printedCode` vazio, mas o id é a sigla impressa
  (SV6, S12a, M2a). `RoomCandidateCatalog` resolve pelo id sem caixa e, se a sigla vier torta
  (`M20`, `HSV6` com a regulamentação grudada), pela mais parecida entre as coleções com o número
  lido e o mesmo total impresso. O MYP tenta o código com essa sigla antes da busca por nome.
- Nome igual com número lido diferente nunca aprova sozinho (revisão).

## Fotos organizadas pelo SKU (pasta do lote)
- Carta com SKU definitivo (aprovada automaticamente no `BatchScanWorker`, ou confirmada/revisada/editada
  pelos casos de uso) tem a foto levada para **Imagens/PokeScan/<nome do lote>/<SKU>.jpg**; mesmo SKU
  repetido no lote (estoque somado) vira `<SKU>_2.jpg`, `_3`... Itens em revisão ou não identificados ficam
  onde estão até a confirmação.
- Regras puras em `domain-inventory/photos` (`PhotoNaming`: caracteres seguros, colisão sem diferenciar
  maiúsculas, foto já com o nome do SKU não é renomeada; `DefaultItemPhotoOrganizer`: elegibilidade,
  `Mutex`, nunca lança, falhas em Registros → Sistema).
- Android (`MediaStoreBatchPhotoStore`, data-inventory/photos): 10+ usa MediaStore com `RELATIVE_PATH`,
  sem permissão. Foto da câmera (`filesDir/scans/<lote>`) é copiada e o arquivo interno apagado; foto
  importada (galeria/SAF) é **copiada**, o original do usuário nunca é apagado. Depois disso a entrada é do
  app: renomear/trocar de pasta é `update` e a URI `content://` não muda. Android 8/9: `FilePhotoMover` em
  `Android/data/<pacote>/files/Pictures/PokeScan`.
- Banco: só `localPhotoUri` muda (`updatePhotoUri`), **sem migração**. `PhotoOrganizationStartup` organiza
  as fotos antigas na abertura (idempotente). Opção em Ajustes → Fotos (`organizePhotosBySku`, padrão ligada)
  e botão "Organizar fotos agora". Logcat: tag `PokeScanPhotos`.
- Reprocessar: a foto pode ganhar URI nova; `itemReprocessado` cai para o primeiro item novo do mesmo lote.
- Atenção: entradas do MediaStore deixam de ser "do app" após desinstalar (backup restaurado não lê as
  fotos sem permissão de leitura de mídia).

## Pendências conhecidas
- Rodapé em alta resolução: medir com fotos reais do aparelho (`tools/recognition-eval/footer_eval.py
  --photos <pasta> --degrade none glare dark blur`); com 2 fotos e RapidOCR leu 1 rodapé a mais de 2.
- Recorte: o OpenCV não achou a borda nas fotos com capinha/sleeve (as 2 de `coleta/` caem no crop central).
- Release com R8: falta testar captura, reconhecimento, preços e CSV na versão release.
- Medir a variante `roi` no harness; melhorar o recorte (OpenCV acha o contorno em ~50% das fotos).
- Raridade não vem nas listas da TCGdex: é buscada carta a carta pelo `PriceUpdateWorker`. Japonês/chinês com acerto menor.
- APK debug ~148 MB.

## Convenções
- Commits em português; terminar com `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Commit e push só quando o dono pedir.
