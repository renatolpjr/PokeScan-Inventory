# PokéScan Inventory — Fase 0 (Planejamento Inicial)

**Documento de arquitetura — Android nativo (Kotlin + Jetpack Compose)**
Versão 1.0 · Escopo: árvore de módulos, catálogo de versões, fluxo do `CardRecognitionEngine` e esquema Room.
Nenhum código de produção é entregue nesta fase, conforme o protocolo em fases.

---

## Decisões e premissas assumidas

Estas premissas fecham as lacunas da especificação. Todas são reversíveis; qualquer uma pode ser alterada antes da Fase 1.

| Item | Decisão | Justificativa |
|---|---|---|
| `applicationId` | `br.com.pokescan.inventory` | Namespace neutro, alinhado ao domínio de inventário |
| `minSdk` | 26 (Android 8.0) | Keystore forte, `ImageDecoder`, MediaPipe e ML Kit estáveis |
| `targetSdk` / `compileSdk` | 35 | Photo Picker nativo e permissões granulares de mídia |
| Módulos Gradle | 18 módulos (multi-módulo) | Isola visão computacional do app; build incremental e testes por camada |
| UI | Single-Activity + Navigation Compose type-safe | Padrão moderno; sem Fragments |
| Idioma padrão do catálogo | `pt-br` | Trocável em runtime (`pt-br`, `en`, `ja`) |
| Chave de deduplicação | `UNIQUE(batchId, sku)` | A regra de soma de `stock` é por lote, não global |
| Fila em lote | WorkManager + tabela `scan_queue_entries` | WorkManager persiste o job; a tabela persiste ordem, tentativas e erro por item |
| OpenCV | `org.opencv:opencv` (Maven Central, headless) | Sem `opencv-android-sdk` manual, sem `System.loadLibrary` em `Activity` |
| Embeddings | `ImageEmbedder` MobileNetV3, 1024-d, L2-normalizado | `cosineSimilarity` = produto escalar após normalização |
| API Key opcional | AES-GCM com chave no Android Keystore | Nunca em `SharedPreferences` nem em texto plano no DataStore |

---

## 1. Árvore de pastas (Clean Architecture + MVVM)

Organização em três anéis: `feature` (UI/Compose) → `domain` (casos de uso, contratos, modelos puros) → `data`/`vision`/`core` (implementações). A regra de dependência aponta sempre para dentro: `feature` conhece `domain`, `domain` não conhece ninguém, `data` e `vision` implementam interfaces de `domain`.

```text
pokescan-inventory/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/gradle-wrapper.properties
│
├── app/                                   # @HiltAndroidApp, MainActivity, NavHost raiz, DI agregadora
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── kotlin/br/com/pokescan/inventory/
│       │   ├── PokeScanApplication.kt
│       │   ├── MainActivity.kt
│       │   ├── navigation/
│       │   │   ├── PokeScanNavHost.kt
│       │   │   └── Routes.kt              # @Serializable sealed interface
│       │   └── di/
│       │       ├── AppModule.kt
│       │       ├── NetworkModule.kt
│       │       ├── DatabaseModule.kt
│       │       ├── VisionModule.kt
│       │       └── WorkerModule.kt        # @IntoSet HiltWorker
│       └── res/ (values, xml/file_paths, mipmap)
│
├── core/
│   ├── core-common/                       # Dispatchers, Result wrapper, Clock, extensões Flow
│   ├── core-model/                        # Modelos puros: Card, Batch, Enums, Sku, Confidence
│   ├── core-database/                     # Room: entidades, DAOs, converters, migrations, seeds
│   ├── core-datastore/                    # Preferences DataStore + ExportSettings
│   ├── core-network/                      # Retrofit, OkHttp, DTOs TCGdex, interceptors
│   ├── core-security/                     # KeystoreCryptoManager (AES-GCM), SecretStore
│   ├── core-ui/                           # Design system: tema M3, tokens, componentes, Coil
│   └── core-testing/                      # Fakes, MainDispatcherRule, test doubles
│
├── domain/
│   ├── domain-inventory/                  # Contratos + use cases de lote, SKU, deduplicação, CSV
│   │   └── src/main/kotlin/.../inventory/
│   │       ├── model/ (InventoryBatch, ScannedCardItem, Condition, CardVersion, ReviewStatus)
│   │       ├── repository/ (InventoryRepository, ExportSettingsRepository, CatalogRepository)
│   │       └── usecase/ (UpsertScannedCardUseCase, BuildSkuUseCase, ExportInventoryCsvUseCase,
│   │                     ObserveBatchProgressUseCase, ConfirmReviewUseCase)
│   └── domain-recognition/                # Contratos do motor + casos de uso de reconhecimento
│       └── src/main/kotlin/.../recognition/
│           ├── model/ (RecognitionInput, RecognitionResult, Candidate, OcrFields, Confidence)
│           ├── engine/ (CardRecognitionEngine, VisionFallbackProvider, Stage interfaces)
│           └── usecase/ (RecognizeCardUseCase, EnqueueBatchUseCase, PauseResumeQueueUseCase)
│
├── data/
│   ├── data-inventory/                    # Implementação Room dos repositórios de inventário
│   │   └── .../inventory/
│   │       ├── mapper/ (ItemEntityMapper, BatchEntityMapper)
│   │       ├── repository/ (RoomInventoryRepository)
│   │       └── csv/ (CsvExporter, CsvSchema, CsvValueFormatter, Rfc4180Writer)
│   ├── data-catalog/                      # TCGdex: sync de sets/cards, cache, tradutor de siglas
│   │   └── .../catalog/
│   │       ├── remote/ (TcgdexApi, dto/)
│   │       ├── local/ (CatalogDao wrappers, PrintedCodeResolver, CatalogSyncManager)
│   │       └── repository/ (DefaultCatalogRepository)
│   └── data-recognition/                  # Orquestração do pipeline + persistência de candidatos
│       └── .../recognition/
│           ├── DefaultCardRecognitionEngine.kt
│           ├── scoring/ (ConfidenceCalculator, CandidateRanker)
│           └── repository/ (RecognitionRepository)
│
├── vision/
│   ├── vision-opencv/                     # Detecção de contorno, warp de perspectiva, recorte
│   │   └── .../opencv/ (CardQuadDetector, PerspectiveWarper, ImagePreprocessor, OpenCvLoader)
│   ├── vision-ocr/                        # ML Kit Text Recognition v2 (Latin + Japanese)
│   │   └── .../ocr/ (MlKitOcrEngine, CardRegionCropper, OcrFieldParser, PrintedCodeNormalizer)
│   ├── vision-embedding/                  # MediaPipe ImageEmbedder + similaridade
│   │   └── .../embedding/ (MediaPipeEmbedder, EmbeddingCache, CosineSimilarity)
│   └── vision-fallback/                   # Implementações plugáveis de VisionFallbackProvider
│       └── .../fallback/ (NoOpFallbackProvider, GeminiVisionFallbackProvider, FallbackSelector)
│
├── feature/
│   ├── feature-home/                      # Lista de lotes, progresso, ações em lote
│   ├── feature-capture/                   # CameraX, Photo Picker, SAF tree picker, overlay 63x88
│   ├── feature-review/                    # Revisão lado a lado, chips, top-3 candidatos
│   └── feature-settings/                  # DataStore, API Key, exportação CSV
│
└── build-logic/
    └── convention/                        # Plugins de convenção: android-library, compose, hilt, ksp
```

Cada módulo `feature` segue o mesmo esqueleto interno, o que mantém o MVVM previsível:

```text
feature/feature-review/src/main/kotlin/.../review/
├── ReviewRoute.kt              # entrada de navegação, coleta estado, sem lógica
├── ReviewScreen.kt             # Composable stateless
├── ReviewViewModel.kt          # @HiltViewModel, StateFlow<ReviewUiState>, eventos one-shot
├── ReviewUiState.kt            # data class imutável + sealed UiEvent
└── components/                 # CardComparisonPane, ConditionChips, CandidateList, ConfidenceBadge
```

---

## 2. `gradle/libs.versions.toml`

Versões pinadas em um conjunto estável e coerente entre si. A Fase 1 valida o build real e ajusta apenas o que o AGP/KSP exigirem — nenhuma versão é "flutuante" (`+` ou `latest.release`) em nenhum ponto do projeto.

```toml
[versions]
agp = "8.7.3"
kotlin = "2.1.0"
ksp = "2.1.0-1.0.29"
coreKtx = "1.15.0"
lifecycle = "2.8.7"
activityCompose = "1.9.3"
composeBom = "2024.12.01"
navigationCompose = "2.8.5"
hilt = "2.53.1"
hiltNavigationCompose = "1.2.0"
androidxHilt = "1.2.0"
room = "2.6.1"
datastore = "1.1.1"
retrofit = "2.11.0"
retrofitKotlinxConverter = "1.0.0"
okhttp = "4.12.0"
kotlinxSerialization = "1.7.3"
kotlinxCoroutines = "1.9.0"
coil = "3.0.4"
camerax = "1.4.1"
workManager = "2.10.0"
exifinterface = "1.3.7"
documentfile = "1.0.1"
mlkitTextLatin = "16.0.1"
mlkitTextJapanese = "16.0.1"
mediapipeTasksVision = "0.10.20"
opencv = "4.10.0"
securityCrypto = "1.1.0-alpha06"
junit = "4.13.2"
mockk = "1.13.13"
turbine = "1.2.0"
truth = "1.4.4"
coroutinesTest = "1.9.0"
androidxTestExt = "1.2.1"
espresso = "3.6.1"
robolectric = "4.14.1"

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
android-library = { id = "com.android.library", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
hilt = { id = "com.google.dagger.hilt.android", version.ref = "hilt" }

[libraries]
# --- AndroidX base ---
androidx-core-ktx = { module = "androidx.core:core-ktx", version.ref = "coreKtx" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }
androidx-lifecycle-runtime-ktx = { module = "androidx.lifecycle:lifecycle-runtime-ktx", version.ref = "lifecycle" }
androidx-lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-exifinterface = { module = "androidx.exifinterface:exifinterface", version.ref = "exifinterface" }
androidx-documentfile = { module = "androidx.documentfile:documentfile", version.ref = "documentfile" }

# --- Compose ---
androidx-compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { module = "androidx.compose.ui:ui" }
androidx-compose-ui-graphics = { module = "androidx.compose.ui:ui-graphics" }
androidx-compose-ui-tooling = { module = "androidx.compose.ui:ui-tooling" }
androidx-compose-ui-tooling-preview = { module = "androidx.compose.ui:ui-tooling-preview" }
androidx-compose-material3 = { module = "androidx.compose.material3:material3" }
androidx-compose-material-icons-extended = { module = "androidx.compose.material:material-icons-extended" }
androidx-navigation-compose = { module = "androidx.navigation:navigation-compose", version.ref = "navigationCompose" }

# --- Hilt ---
hilt-android = { module = "com.google.dagger:hilt-android", version.ref = "hilt" }
hilt-compiler = { module = "com.google.dagger:hilt-android-compiler", version.ref = "hilt" }
androidx-hilt-navigation-compose = { module = "androidx.hilt:hilt-navigation-compose", version.ref = "hiltNavigationCompose" }
androidx-hilt-work = { module = "androidx.hilt:hilt-work", version.ref = "androidxHilt" }
androidx-hilt-compiler = { module = "androidx.hilt:hilt-compiler", version.ref = "androidxHilt" }

# --- Room ---
androidx-room-runtime = { module = "androidx.room:room-runtime", version.ref = "room" }
androidx-room-ktx = { module = "androidx.room:room-ktx", version.ref = "room" }
androidx-room-compiler = { module = "androidx.room:room-compiler", version.ref = "room" }
androidx-room-testing = { module = "androidx.room:room-testing", version.ref = "room" }

# --- DataStore ---
androidx-datastore-preferences = { module = "androidx.datastore:datastore-preferences", version.ref = "datastore" }

# --- Rede ---
retrofit = { module = "com.squareup.retrofit2:retrofit", version.ref = "retrofit" }
retrofit-kotlinx-serialization = { module = "com.jakewharton.retrofit:retrofit2-kotlinx-serialization-converter", version.ref = "retrofitKotlinxConverter" }
okhttp = { module = "com.squareup.okhttp3:okhttp", version.ref = "okhttp" }
okhttp-logging = { module = "com.squareup.okhttp3:logging-interceptor", version.ref = "okhttp" }
okhttp-mockwebserver = { module = "com.squareup.okhttp3:mockwebserver", version.ref = "okhttp" }
kotlinx-serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "kotlinxSerialization" }
kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version.ref = "kotlinxCoroutines" }
kotlinx-coroutines-core = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-core", version.ref = "kotlinxCoroutines" }

# --- Imagens ---
coil-compose = { module = "io.coil-kt.coil3:coil-compose", version.ref = "coil" }
coil-network-okhttp = { module = "io.coil-kt.coil3:coil-network-okhttp", version.ref = "coil" }

# --- Câmera e background ---
androidx-camera-core = { module = "androidx.camera:camera-core", version.ref = "camerax" }
androidx-camera-camera2 = { module = "androidx.camera:camera-camera2", version.ref = "camerax" }
androidx-camera-lifecycle = { module = "androidx.camera:camera-lifecycle", version.ref = "camerax" }
androidx-camera-view = { module = "androidx.camera:camera-view", version.ref = "camerax" }
androidx-work-runtime-ktx = { module = "androidx.work:work-runtime-ktx", version.ref = "workManager" }
androidx-work-testing = { module = "androidx.work:work-testing", version.ref = "workManager" }

# --- Visão e ML on-device ---
mlkit-text-recognition = { module = "com.google.mlkit:text-recognition", version.ref = "mlkitTextLatin" }
mlkit-text-recognition-japanese = { module = "com.google.mlkit:text-recognition-japanese", version.ref = "mlkitTextJapanese" }
mediapipe-tasks-vision = { module = "com.google.mediapipe:tasks-vision", version.ref = "mediapipeTasksVision" }
opencv = { module = "org.opencv:opencv", version.ref = "opencv" }

# --- Segurança ---
androidx-security-crypto = { module = "androidx.security:security-crypto", version.ref = "securityCrypto" }

# --- Testes ---
junit = { module = "junit:junit", version.ref = "junit" }
mockk = { module = "io.mockk:mockk", version.ref = "mockk" }
mockk-android = { module = "io.mockk:mockk-android", version.ref = "mockk" }
turbine = { module = "app.cash.turbine:turbine", version.ref = "turbine" }
truth = { module = "com.google.truth:truth", version.ref = "truth" }
kotlinx-coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutinesTest" }
androidx-test-ext-junit = { module = "androidx.test.ext:junit", version.ref = "androidxTestExt" }
androidx-test-espresso-core = { module = "androidx.test.espresso:espresso-core", version.ref = "espresso" }
robolectric = { module = "org.robolectric:robolectric", version.ref = "robolectric" }
```

Regras de build que acompanham o catálogo: `kapt` é proibido em todos os módulos (apenas `ksp(...)`); todo módulo Android usa `buildFeatures { compose = true }` com o plugin `kotlin-compose`; `build-logic/convention` centraliza `compileSdk`, `minSdk`, `jvmTarget` e `freeCompilerArgs` para não haver divergência entre os 18 módulos.

---

## 3. Fluxo do `CardRecognitionEngine`

O motor é um pipeline determinístico de estágios, cada um com interface própria e testável isoladamente. A entrada é sempre um `RecognitionInput` (URI + bytes + metadados), nunca um `Bitmap` vindo da UI — é isso que permite rodar idêntico na câmera e no WorkManager.

```mermaid
flowchart TD
    A["RecognitionInput<br/>uri + bytes + lang + batchId"] --> B["Estágio 1 · Pré-processamento OpenCV<br/>CardQuadDetector + PerspectiveWarper"]
    B -->|"quad não encontrado"| B1["Fallback de recorte<br/>bounding box + margem 4%"]
    B1 --> C
    B -->|"quad válido"| C["Imagem retificada 63x88mm<br/>~750x1050 px"]

    C --> D["Estágio 2 · OCR ML Kit v2<br/>região inferior + região superior"]
    D --> E["OcrFieldParser<br/>numero / total / sigla / nome / HP"]
    E --> F["PrintedCodeResolver<br/>SVI → sv01 (tabela local)"]
    F --> G["CandidateIndex<br/>filtro no cache Room"]

    G -->|"0 candidatos"| H["confidence = 0<br/>UNIDENTIFIED"]
    G -->|"1 candidato"| I["Estágio 3 · Desempate visual<br/>ImageEmbedder + cosineSimilarity"]
    G -->|"2..N candidatos"| I

    I --> J["CandidateRanker<br/>top-3 + score combinado"]
    J --> K{"confidenceScore<br/>&lt; 85 ?"}
    K -->|"não"| L["RecognitionResult<br/>AUTO_APPROVED"]
    K -->|"sim"| M{"VisionFallbackProvider<br/>configurado?"}
    M -->|"não"| N["RecognitionResult<br/>NEEDS_REVIEW"]
    M -->|"sim"| O["Gemini Vision<br/>apenas arte recortada"]
    O -->|"melhora o score"| L
    O -->|"não melhora / erro"| N

    L --> P["UpsertScannedCardUseCase<br/>SKU + deduplicação por stock"]
    N --> P
    H --> P
    P --> Q["Room: scanned_card_items<br/>+ recognition_candidates"]
```

### Contrato de saída

```kotlin
data class RecognitionResult(
    val confidenceScore: Int,              // 0..100
    val bestTcgdexId: String?,             // "sv01-125"
    val topCandidates: List<Candidate>,    // até 3, ordenados por score
    val ocrFields: OcrFields,              // numero, total, sigla, nome, hp
    val reviewStatus: ReviewStatus,        // AUTO_APPROVED | NEEDS_REVIEW | UNIDENTIFIED
    val stageTimingsMs: Map<String, Long>, // telemetria por estágio
)

data class Candidate(
    val tcgdexId: String,
    val score: Double,                     // 0.0..1.0 combinado
    val ocrScore: Double,
    val visualScore: Double?,              // null quando não houve desempate
    val source: CandidateSource,           // OCR | VISUAL | FALLBACK
)
```

### Fórmula de confiança

O score combinado evita que um OCR perfeito com arte errada vença. Pesos fixos, calibráveis por teste:

```text
ocrScore    = 0.45·numero + 0.30·sigla + 0.15·nome + 0.10·hp        (cada termo 0..1)
visualScore = (cosineSimilarity + 1) / 2                            (0..1)
score       = 0.60·ocrScore + 0.40·visualScore                      (com desempate visual)
score       = ocrScore                                              (sem desempate)
confidence  = round(100 · score)
```

O gate de 85% é aplicado sobre `confidence`, exatamente como especificado, e é o único ponto que decide se o `VisionFallbackProvider` é acionado.

### Interfaces plugáveis

```kotlin
interface CardRecognitionEngine {
    suspend fun recognize(input: RecognitionInput): RecognitionResult
    fun recognizeStream(inputs: Flow<RecognitionInput>): Flow<RecognitionResult>
}

interface VisionFallbackProvider {
    val id: String
    suspend fun isConfigured(): Boolean
    suspend fun refine(cropped: ByteArray, hint: OcrFields): FallbackSuggestion?
}

interface OcrEngine { suspend fun read(bitmap: Bitmap, script: OcrScript): OcrFields }
interface VisualEmbedder { suspend fun embed(bitmap: Bitmap): FloatArray }
interface CardQuadDetector { fun detect(bitmap: Bitmap): CardQuad? }
```

`NoOpFallbackProvider` é o binding padrão do Hilt; `GeminiVisionFallbackProvider` é injetado por `@Binds` condicional quando existe API Key no `SecretStore`. Assim o motor nunca depende de rede para funcionar.

---

## 4. Esquema do banco Room

Banco `pokescan.db`, versão 1, `exportSchema = true` com os JSONs versionados em `core-database/schemas/`. Enums são persistidos como `TEXT` via `TypeConverter` (nunca ordinal), o que mantém o CSV e o banco legíveis e permite reordenar enums sem migração destrutiva.

### Diagrama de entidades

```mermaid
erDiagram
    INVENTORY_BATCHES ||--o{ SCANNED_CARD_ITEMS : "contém"
    INVENTORY_BATCHES ||--o{ SCAN_QUEUE_ENTRIES : "enfileira"
    SCANNED_CARD_ITEMS ||--o{ RECOGNITION_CANDIDATES : "top-3"
    CATALOG_SETS ||--o{ CATALOG_CARDS : "agrupa"
    CATALOG_SETS ||--o{ PRINTED_CODE_MAP : "traduz sigla"
    CATALOG_CARDS ||--o{ VISION_EMBEDDINGS : "cache de vetor"

    INVENTORY_BATCHES {
        TEXT id PK
        TEXT name
        TEXT status
        TEXT sourceType
        INTEGER totalItems
        INTEGER reviewedItems
    }
    SCANNED_CARD_ITEMS {
        TEXT id PK
        TEXT batchId FK
        TEXT tcgdexId
        TEXT sku
        TEXT condition
        TEXT cardVersion
        INTEGER stock
        INTEGER confidenceScore
        TEXT reviewStatus
    }
    CATALOG_SETS {
        TEXT id PK
        TEXT lang PK
        TEXT printedCode
    }
    CATALOG_CARDS {
        TEXT id PK
        TEXT lang PK
        TEXT setId FK
        TEXT localId
    }
    PRINTED_CODE_MAP {
        TEXT printedCode PK
        TEXT lang PK
        TEXT setId FK
    }
    RECOGNITION_CANDIDATES {
        TEXT id PK
        TEXT itemId FK
        TEXT tcgdexId
        REAL score
        INTEGER rank
    }
    VISION_EMBEDDINGS {
        TEXT tcgdexId PK
        TEXT modelVersion PK
        BLOB vector
    }
    SCAN_QUEUE_ENTRIES {
        TEXT id PK
        TEXT batchId FK
        TEXT status
        INTEGER attempts
    }
```

### DDL de referência

```sql
-- 1. Lotes
CREATE TABLE inventory_batches (
    id            TEXT    NOT NULL PRIMARY KEY,
    name          TEXT    NOT NULL,
    status        TEXT    NOT NULL DEFAULT 'OPEN',   -- OPEN|REVIEWING|CLOSED|EXPORTED
    sourceType    TEXT    NOT NULL,                  -- CAMERA|GALLERY|FOLDER
    totalItems    INTEGER NOT NULL DEFAULT 0,
    reviewedItems INTEGER NOT NULL DEFAULT 0,
    notes         TEXT,
    createdAt     INTEGER NOT NULL,
    updatedAt     INTEGER NOT NULL
);
CREATE INDEX idx_batches_status_createdAt ON inventory_batches(status, createdAt DESC);

-- 2. Cartas escaneadas
CREATE TABLE scanned_card_items (
    id                 TEXT    NOT NULL PRIMARY KEY,
    batchId            TEXT    NOT NULL,
    tcgdexId           TEXT    NOT NULL,
    sku                TEXT    NOT NULL,
    skuManuallyEdited  INTEGER NOT NULL DEFAULT 0,
    name               TEXT    NOT NULL,
    expansion          TEXT,
    cardNumber         TEXT,
    rarity             TEXT,
    tcgdexImageUrl     TEXT,
    language           TEXT    NOT NULL DEFAULT 'Português',
    languageCode       TEXT    NOT NULL DEFAULT 'pt',
    condition          TEXT    NOT NULL DEFAULT 'NM',
    cardVersion        TEXT    NOT NULL DEFAULT 'NORMAL',
    stock              INTEGER NOT NULL DEFAULT 1,
    price              REAL,
    costPrice          REAL,
    localPhotoUri      TEXT,
    confidenceScore    INTEGER NOT NULL DEFAULT 0,
    reviewStatus       TEXT    NOT NULL DEFAULT 'NEEDS_REVIEW',
    createdAt          INTEGER NOT NULL,
    updatedAt          INTEGER NOT NULL,
    FOREIGN KEY(batchId) REFERENCES inventory_batches(id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX idx_items_batch_sku ON scanned_card_items(batchId, sku);
CREATE INDEX idx_items_sku        ON scanned_card_items(sku);
CREATE INDEX idx_items_review     ON scanned_card_items(batchId, reviewStatus);
CREATE INDEX idx_items_tcgdexId   ON scanned_card_items(tcgdexId);

-- 3. Cache de coleções TCGdex
CREATE TABLE catalog_sets (
    id           TEXT    NOT NULL,
    lang         TEXT    NOT NULL,
    name         TEXT    NOT NULL,
    serieId      TEXT,
    serieName    TEXT,
    printedTotal INTEGER,
    total        INTEGER,
    releaseDate  TEXT,
    symbolUrl    TEXT,
    logoUrl      TEXT,
    printedCode  TEXT,                     -- sigla do rodapé quando conhecida (SVI, PAL, OBF)
    syncedAt     INTEGER NOT NULL,
    PRIMARY KEY(id, lang)
);
CREATE INDEX idx_sets_lang_printedCode ON catalog_sets(lang, printedCode);

-- 4. Cache de resumos de cartas
CREATE TABLE catalog_cards (
    id         TEXT    NOT NULL,           -- "sv01-125"
    lang       TEXT    NOT NULL,
    localId    TEXT    NOT NULL,           -- "125"
    name       TEXT    NOT NULL,
    setId      TEXT    NOT NULL,
    setName    TEXT,
    imageBase  TEXT,                       -- base para {base}/low.webp
    rarity     TEXT,
    category   TEXT,
    illustrator TEXT,
    hp         INTEGER,
    types      TEXT,                       -- CSV de tipos
    syncedAt   INTEGER NOT NULL,
    PRIMARY KEY(id, lang),
    FOREIGN KEY(setId, lang) REFERENCES catalog_sets(id, lang) ON DELETE CASCADE
);
CREATE INDEX idx_cards_set_localId ON catalog_cards(setId, localId);
CREATE INDEX idx_cards_name        ON catalog_cards(lang, name);

-- 5. Tradutor de siglas impressas -> set.id oficial
CREATE TABLE printed_code_map (
    printedCode TEXT    NOT NULL,          -- "SVI", "PAL", "OBF", "MEW", "SVP"
    lang        TEXT    NOT NULL,
    setId       TEXT    NOT NULL,          -- "sv01", "sv02", "sv03", "sv03.5", "svp"
    confidence  REAL    NOT NULL DEFAULT 1.0,
    source      TEXT    NOT NULL DEFAULT 'SEED',  -- SEED|MANUAL|INFERRED
    updatedAt   INTEGER NOT NULL,
    PRIMARY KEY(printedCode, lang),
    FOREIGN KEY(setId, lang) REFERENCES catalog_sets(id, lang) ON DELETE CASCADE
);

-- 6. Candidatos do reconhecimento (auditoria do top-3)
CREATE TABLE recognition_candidates (
    id        TEXT    NOT NULL PRIMARY KEY,
    itemId    TEXT    NOT NULL,
    tcgdexId  TEXT    NOT NULL,
    score     REAL    NOT NULL,
    ocrScore  REAL    NOT NULL,
    visualScore REAL,
    rank      INTEGER NOT NULL,            -- 1..3
    source    TEXT    NOT NULL,            -- OCR|VISUAL|FALLBACK
    FOREIGN KEY(itemId) REFERENCES scanned_card_items(id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX idx_candidates_item_rank ON recognition_candidates(itemId, rank);

-- 7. Cache de embeddings visuais
CREATE TABLE vision_embeddings (
    tcgdexId     TEXT    NOT NULL,
    modelVersion TEXT    NOT NULL,         -- "mobilenet_v3_large_1024_v1"
    dim          INTEGER NOT NULL,
    vector       BLOB    NOT NULL,         -- FloatArray L2-normalizado
    createdAt    INTEGER NOT NULL,
    PRIMARY KEY(tcgdexId, modelVersion)
);

-- 8. Fila persistente de itens em lote
CREATE TABLE scan_queue_entries (
    id         TEXT    NOT NULL PRIMARY KEY,
    batchId    TEXT    NOT NULL,
    uri        TEXT    NOT NULL,
    orderIndex INTEGER NOT NULL,
    status     TEXT    NOT NULL DEFAULT 'PENDING',  -- PENDING|PROCESSING|DONE|FAILED|SKIPPED
    attempts   INTEGER NOT NULL DEFAULT 0,
    lastError  TEXT,
    createdAt  INTEGER NOT NULL,
    updatedAt  INTEGER NOT NULL,
    FOREIGN KEY(batchId) REFERENCES inventory_batches(id) ON DELETE CASCADE
);
CREATE INDEX idx_queue_batch_status ON scan_queue_entries(batchId, status, orderIndex);
```

### Contrato de deduplicação (SQL exato)

A soma de `stock` é atômica dentro de uma transação, nunca um `SELECT` seguido de `UPDATE` em código:

```sql
INSERT INTO scanned_card_items (id, batchId, tcgdexId, sku, name, /* ... */ stock, createdAt, updatedAt)
VALUES (:id, :batchId, :tcgdexId, :sku, :name, /* ... */ :stock, :now, :now)
ON CONFLICT(batchId, sku) DO UPDATE SET
    stock     = stock + excluded.stock,
    updatedAt = excluded.updatedAt;
```

Consequência de projeto: `stock` é sempre `>= 1`, o `id` do item original é preservado na soma, e `skuManuallyEdited = 1` bloqueia o recálculo automático do SKU em edições posteriores.

### Regra de SKU determinístico

```text
sku = "{TCGDEX_ID}-{LANG}-{VERSION}-{CONDITION}"  em UPPERCASE, hífens preservados
exemplo: sv01-125 + pt + REVERSE_FOIL + NM  ->  SV01-125-PT-REV-NM
```

Mapa de abreviações de versão: `NORMAL→NRM`, `FOIL→FOI`, `HOLO→HOL`, `REVERSE_FOIL→REV`, `FULL_ART→FAR`, `PROMO→PRO`. Condições usam o código literal (`NM`, `EX`, `GD`, `PL`, `HP`, `DMG`). O SKU é gerado em `BuildSkuUseCase` (domínio puro, 100% testável sem Android) e só é recalculado quando `skuManuallyEdited = 0`.

### Migrations e seeds

Versão 1 nasce com `printed_code_map` semeada via `RoomDatabase.Callback` a partir de `assets/printed_codes_pt-br.json`, cobrindo `SVI→sv01`, `PAL→sv02`, `OBF→sv03`, `MEW→sv03.5`, `SVP→svp` e as demais séries Scarlet & Violet. Toda migração futura é `Migration` explícita com teste em `androidTest` usando `MigrationTestHelper` — `fallbackToDestructiveMigration()` é proibido neste projeto.

---

## 5. Rastreabilidade spec → arquitetura

| Requisito da especificação | Onde vive na Fase 0 |
|---|---|
| Clean Architecture + MVVM | Árvore de 18 módulos, seção 1 |
| Version Catalog + KSP, sem kapt/Groovy | `libs.versions.toml`, seção 2 |
| Navigation Compose type-safe | `app/navigation/Routes.kt` com `@Serializable` |
| Hilt + `hilt-work` | `di/WorkerModule.kt`, `androidx-hilt-work` no catálogo |
| Room + DataStore + Keystore | `core-database`, `core-datastore`, `core-security` |
| Retrofit + OkHttp + Kotlinx Serialization + Coil 3 | `core-network`, `coil-network-okhttp` |
| CameraX, Photo Picker, SAF | `feature-capture` |
| WorkManager com progresso e pausa | `scan_queue_entries` + `feature-home` |
| OpenCV headless, ML Kit v2, MediaPipe | `vision-opencv`, `vision-ocr`, `vision-embedding` |
| `VisionFallbackProvider` plugável | `vision-fallback`, seção 3 |
| `confidenceScore` + top-3 | `RecognitionResult`, `recognition_candidates` |
| SKU determinístico + dedup por `stock` | `BuildSkuUseCase`, `ON CONFLICT` na seção 4 |
| CSV de 36 colunas UPSERT | `data-inventory/csv`, detalhado na Fase 1 |

---

**Fim da Fase 0.** Aguardando confirmação para iniciar a Fase 1 (Core de Dados, TCGdex & CSV).
