# PokéScan Inventory — contexto para o Claude

App Android (Kotlin + Jetpack Compose) que fotografa cartas de Pokémon TCG, identifica cada uma
no aparelho com o catálogo da [TCGdex](https://tcgdex.dev) e exporta um CSV de inventário
(UPSERT). O dono do projeto se comunica em **português**: responda em português.

## Estado atual
- Branch de trabalho: `feature/fase3-4-reconhecimento-ui`, com o PR #3 aberto para `main`.
  **A descrição do PR está desatualizada** (é anterior à aba Catálogo, ao reconhecimento pelo
  rodapé, às melhorias de UX e às correções de 16 KB).
- Fases 0–4 entregues; a "Fase 5" (motores reais de visão) está implementada e testada num
  aparelho real (Galaxy S24 Ultra, Android 17): as cartas `CRI EN 041/086` (Gourgeist ex) e
  `DLR PT 065/103` (Liepard) são reconhecidas.
- Controle de qualidade: `docs/CODE_REVIEW.md` (auditoria, 39/40 itens concluídos; pendente:
  `assembleRelease` com R8 nunca foi executado).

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
`app` · `core-*` (common, model, database/Room, datastore, network/Retrofit, security, testing) ·
`domain-inventory` · `domain/domain-recognition` · `data-inventory` · `data-catalog` ·
`data/data-recognition` · `vision/*` (opencv, ocr/ML Kit, embedding/MediaPipe, fallback/Gemini) ·
`feature/*` (capture, inventory, settings, catalog).

## Como o reconhecimento funciona
1. `BatchScanWorker` (WorkManager + Hilt) processa a fila; `EngineRecognitionStage` chama o
   `DefaultCardRecognitionEngine`.
2. **Recorte** (`OpenCvCardPreprocessor`): decode reduzido (~1600 px) + EXIF; quadrilátero
   (Canny/approxPolyDP) → senão retângulo mínimo do maior contorno → senão crop central.
3. **OCR** (`MlKitStructuredOcrExtractor`) entrega linhas com posição → `CardTextParser`:
   **rodapé primeiro** (`CÓDIGO(3) IDIOMA(2) [REG] NNN/NNN`, tolerante a texto grudado como
   `CRIEN041/086` e `PT`→`PI`; promos; `TG05/TG30`), nome e PS/HP pela posição.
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

## Validação do reconhecimento (`tools/recognition-eval`)
Harness Python que replica o pipeline sobre 3 cartas por coleção da TCGdex com fotos simuladas.
Último resultado (`RESULTADOS.md`): variante "proposta" acerta 90,8% (pt), 74,1% (en),
55,9% (ja), 51,1% (zh-tw), com **0 aprovações automáticas erradas**. A lógica do app atual
(rodapé por ROIs, `roi.py`) é ainda mais nova que essa medição: rodar de novo com a variante
`roi` em `evaluate.py` é uma pendência. Dados e resultados não vão para o Git (reprodutíveis).

## Pendências conhecidas
- Atualizar a descrição do PR #3.
- `assembleRelease` com R8 (regras em `app/proguard-rules.pro`) nunca foi executado.
- Medir a variante `roi` no harness; melhorar o recorte (OpenCV acha o contorno em ~50% das fotos).
- Raridade não vem do catálogo (as listas da TCGdex não trazem); japonês/chinês com acerto menor.
- APK debug ~148 MB.

## Convenções
- Commits em português; terminar com `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Commit e push só quando o dono pedir.
