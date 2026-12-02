# PokéScan Inventory — Resumo da Fase 1

## 1) Árvore de arquivos criados

```text
pokescan_inventory/
├── .kotlin
│   └── sessions
├── app
│   ├── src
│   │   └── main
│   │       ├── kotlin
│   │       │   └── br
│   │       │       └── com
│   │       │           └── pokescan
│   │       │               └── inventory
│   │       │                   ├── MainActivity.kt
│   │       │                   └── PokeScanApplication.kt
│   │       ├── res
│   │       │   └── values
│   │       │       └── strings.xml
│   │       └── AndroidManifest.xml
│   ├── build.gradle.kts
│   └── proguard-rules.pro
├── build-logic
│   ├── .kotlin
│   │   └── sessions
│   ├── convention
│   │   ├── src
│   │   │   └── main
│   │   │       └── kotlin
│   │   │           ├── AndroidApplicationConventionPlugin.kt
│   │   │           ├── AndroidConfig.kt
│   │   │           ├── AndroidLibraryConventionPlugin.kt
│   │   │           ├── ComposeConventionPlugin.kt
│   │   │           ├── HiltConventionPlugin.kt
│   │   │           ├── KotlinJvmConventionPlugin.kt
│   │   │           └── KspConventionPlugin.kt
│   │   └── build.gradle.kts
│   ├── build.gradle.kts
│   └── settings.gradle.kts
├── core-common
│   ├── src
│   │   └── main
│   │       └── kotlin
│   │           └── br
│   │               └── com
│   │                   └── pokescan
│   │                       └── inventory
│   │                           └── core
│   │                               └── common
│   │                                   └── ClockProvider.kt
│   └── build.gradle.kts
├── core-database
│   ├── schemas
│   │   └── br.com.pokescan.inventory.core.database.PokeScanDatabase
│   │       └── 1.json
│   ├── src
│   │   ├── main
│   │   │   ├── assets
│   │   │   │   └── printed_codes_pt-br.json
│   │   │   ├── kotlin
│   │   │   │   └── br
│   │   │   │       └── com
│   │   │   │           └── pokescan
│   │   │   │               └── inventory
│   │   │   │                   └── core
│   │   │   │                       └── database
│   │   │   │                           ├── dao
│   │   │   │                           │   └── Daos.kt
│   │   │   │                           ├── entity
│   │   │   │                           │   └── Entities.kt
│   │   │   │                           ├── DatabaseConverters.kt
│   │   │   │                           └── PokeScanDatabase.kt
│   │   │   └── AndroidManifest.xml
│   │   └── test
│   │       └── kotlin
│   │           └── br
│   │               └── com
│   │                   └── pokescan
│   │                       └── inventory
│   │                           └── core
│   │                               └── database
│   │                                   └── ScannedCardItemDaoTest.kt
│   └── build.gradle.kts
├── core-datastore
│   ├── src
│   │   ├── main
│   │   │   ├── kotlin
│   │   │   │   └── br
│   │   │   │       └── com
│   │   │   │           └── pokescan
│   │   │   │               └── inventory
│   │   │   │                   └── core
│   │   │   │                       └── datastore
│   │   │   │                           └── SettingsDataStore.kt
│   │   │   └── AndroidManifest.xml
│   │   └── test
│   │       └── kotlin
│   │           └── br
│   │               └── com
│   │                   └── pokescan
│   │                       └── inventory
│   │                           └── core
│   │                               └── datastore
│   │                                   └── SettingsDataStoreTest.kt
│   └── build.gradle.kts
├── core-model
│   ├── src
│   │   ├── main
│   │   │   └── kotlin
│   │   │       └── br
│   │   │           └── com
│   │   │               └── pokescan
│   │   │                   └── inventory
│   │   │                       └── core
│   │   │                           └── model
│   │   │                               ├── Enums.kt
│   │   │                               ├── InventoryModels.kt
│   │   │                               └── Settings.kt
│   │   └── test
│   │       └── kotlin
│   │           └── br
│   │               └── com
│   │                   └── pokescan
│   │                       └── inventory
│   │                           └── core
│   │                               └── model
│   └── build.gradle.kts
├── core-network
│   ├── src
│   │   ├── main
│   │   │   ├── kotlin
│   │   │   │   └── br
│   │   │   │       └── com
│   │   │   │           └── pokescan
│   │   │   │               └── inventory
│   │   │   │                   └── core
│   │   │   │                       └── network
│   │   │   │                           ├── dto
│   │   │   │                           │   └── TcgdexDtos.kt
│   │   │   │                           ├── NetworkFactory.kt
│   │   │   │                           └── TcgdexApi.kt
│   │   │   └── AndroidManifest.xml
│   │   └── test
│   │       └── kotlin
│   │           └── br
│   │               └── com
│   │                   └── pokescan
│   │                       └── inventory
│   │                           └── core
│   │                               └── network
│   │                                   └── TcgdexApiTest.kt
│   └── build.gradle.kts
├── core-security
│   ├── src
│   │   ├── main
│   │   │   ├── kotlin
│   │   │   │   └── br
│   │   │   │       └── com
│   │   │   │           └── pokescan
│   │   │   │               └── inventory
│   │   │   │                   └── core
│   │   │   │                       └── security
│   │   │   │                           ├── Crypto.kt
│   │   │   │                           └── SecretStore.kt
│   │   │   └── AndroidManifest.xml
│   │   └── test
│   │       └── kotlin
│   │           └── br
│   │               └── com
│   │                   └── pokescan
│   │                       └── inventory
│   │                           └── core
│   │                               └── security
│   │                                   └── SecretStoreTest.kt
│   └── build.gradle.kts
├── core-testing
│   ├── src
│   │   └── main
│   │       └── kotlin
│   │           └── br
│   │               └── com
│   │                   └── pokescan
│   │                       └── inventory
│   │                           └── core
│   │                               └── testing
│   │                                   └── MainDispatcherRule.kt
│   └── build.gradle.kts
├── data-catalog
│   ├── src
│   │   ├── main
│   │   │   ├── kotlin
│   │   │   │   └── br
│   │   │   │       └── com
│   │   │   │           └── pokescan
│   │   │   │               └── inventory
│   │   │   │                   └── data
│   │   │   │                       └── catalog
│   │   │   │                           ├── CatalogSyncManager.kt
│   │   │   │                           └── PrintedCodeResolver.kt
│   │   │   └── AndroidManifest.xml
│   │   └── test
│   │       └── kotlin
│   │           └── br
│   │               └── com
│   │                   └── pokescan
│   │                       └── inventory
│   │                           └── data
│   │                               └── catalog
│   │                                   └── PrintedCodeResolverTest.kt
│   └── build.gradle.kts
├── data-inventory
│   ├── src
│   │   ├── main
│   │   │   ├── kotlin
│   │   │   │   └── br
│   │   │   │       └── com
│   │   │   │           └── pokescan
│   │   │   │               └── inventory
│   │   │   │                   └── data
│   │   │   │                       └── inventory
│   │   │   │                           ├── csv
│   │   │   │                           │   └── CsvExporter.kt
│   │   │   │                           └── repository
│   │   │   │                               └── RoomInventoryRepository.kt
│   │   │   └── AndroidManifest.xml
│   │   └── test
│   │       └── kotlin
│   │           └── br
│   │               └── com
│   │                   └── pokescan
│   │                       └── inventory
│   │                           └── data
│   │                               └── inventory
│   │                                   └── csv
│   │                                       └── CsvExporterTest.kt
│   └── build.gradle.kts
├── domain-inventory
│   ├── src
│   │   ├── main
│   │   │   └── kotlin
│   │   │       └── br
│   │   │           └── com
│   │   │               └── pokescan
│   │   │                   └── inventory
│   │   │                       └── domain
│   │   │                           └── inventory
│   │   │                               ├── BuildSkuUseCase.kt
│   │   │                               └── UpsertContracts.kt
│   │   └── test
│   │       └── kotlin
│   │           └── br
│   │               └── com
│   │                   └── pokescan
│   │                       └── inventory
│   │                           └── domain
│   │                               └── inventory
│   │                                   ├── BuildSkuUseCaseTest.kt
│   │                                   └── UpsertScannedCardUseCaseTest.kt
│   └── build.gradle.kts
├── gradle
│   ├── wrapper
│   │   ├── gradle-wrapper.jar
│   │   └── gradle-wrapper.properties
│   └── libs.versions.toml
├── .abacus.donotdelete
├── .gitignore
├── build.gradle.kts
├── gradle.properties
├── gradlew
├── gradlew.bat
├── local.properties
└── settings.gradle.kts
```

## 2) Tabela de arquivos e responsabilidade

| Arquivo/Pasta | Responsabilidade |
|---|---|
| `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/wrapper/*` | Bootstrap do projeto multi-módulo com Gradle 8.11.1. |
| `gradle/libs.versions.toml` | Catálogo de versões (idêntico ao definido na Fase 0). |
| `build-logic/convention/*` | Plugins de convenção Android/Kotlin/Compose/Hilt/KSP com padrões centralizados (`compileSdk=35`, `minSdk=26`, JVM 17). |
| `app/*` | App mínimo com `@HiltAndroidApp` e `MainActivity` para montagem do projeto. |
| `core-model/*` | Modelos puros/enums de inventário e settings (Kotlin/JVM). |
| `core-common/*` | Utilidades compartilhadas (ex.: relógio). |
| `core-database/*` | Room: 8 entidades, DAOs, converters, banco v1, schema exportado e seed de `printed_code_map`. |
| `core-database/src/main/assets/printed_codes_pt-br.json` | Seed de mapeamentos de códigos impressos (SVI/PAL/OBF/.../DRI). |
| `core-datastore/*` | DataStore tipado para `ExportSettings` e `CatalogSettings`. |
| `core-security/*` | AES-GCM (Keystore) + `SecretStore` com save/read/delete/observeHasKey. |
| `core-network/*` | Retrofit + OkHttp + Kotlinx Serialization e interface `TcgdexApi`. |
| `domain-inventory/*` | `BuildSkuUseCase` e `UpsertScannedCardUseCase`. |
| `data-inventory/*` | `CsvExporter` RFC 4180 e `RoomInventoryRepository` com upsert + atualização de total em transação. |
| `data-catalog/*` | `CatalogSyncManager` e `PrintedCodeResolver` com normalização tolerante a OCR. |
| `core-testing/*` | Regra de teste para dispatcher principal. |

## 3) Testes executados (resultado real)

### 3.1 Comando solicitado pelo enunciado
`./gradlew :core-model:test :data-inventory:testDebugUnitTest :core-database:testDebugUnitTest :core-network:testDebugUnitTest`

- `:core-model:test` → **NO-SOURCE** (sem testes no módulo)
- `:data-inventory:testDebugUnitTest` → **PASSOU**
- `:core-database:testDebugUnitTest` → **PASSOU**
- `:core-network:testDebugUnitTest` → **PASSOU**
- Gradle: **BUILD SUCCESSFUL**

### 3.2 Testes complementares dos módulos implementados
`./gradlew :domain-inventory:test :core-datastore:testDebugUnitTest :core-security:testDebugUnitTest :data-catalog:testDebugUnitTest`

- `:domain-inventory:test` → **PASSOU**
- `:core-datastore:testDebugUnitTest` → **PASSOU**
- `:core-security:testDebugUnitTest` → **PASSOU**
- `:data-catalog:testDebugUnitTest` → **PASSOU**
- Gradle: **BUILD SUCCESSFUL**

### 3.3 Revalidação consolidada final
`./gradlew :core-model:test :data-inventory:testDebugUnitTest :core-database:testDebugUnitTest :core-network:testDebugUnitTest :domain-inventory:test :core-datastore:testDebugUnitTest :core-security:testDebugUnitTest :data-catalog:testDebugUnitTest`

- Todos os targets acima: **PASSOU** (com `:core-model:test` em **NO-SOURCE**)
- Gradle: **BUILD SUCCESSFUL**

### 3.4 Montagem do app
`./gradlew :app:assembleDebug`

- `:app:assembleDebug` → **PASSOU**
- Gradle: **BUILD SUCCESSFUL**

## 4) Comandos usados

```bash
# Java/SDK
sudo -n apt-get update
sudo -n apt-get install -y openjdk-17-jdk
sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"

# Wrapper
/home/ubuntu/.tmp/gradle-8.11.1/bin/gradle -p /home/ubuntu/pokescan_inventory wrapper --gradle-version 8.11.1

# Build/Test
./gradlew :core-model:test :data-inventory:testDebugUnitTest :core-database:testDebugUnitTest :core-network:testDebugUnitTest
./gradlew :domain-inventory:test :core-datastore:testDebugUnitTest :core-security:testDebugUnitTest :data-catalog:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :core-model:test :data-inventory:testDebugUnitTest :core-database:testDebugUnitTest :core-network:testDebugUnitTest :domain-inventory:test :core-datastore:testDebugUnitTest :core-security:testDebugUnitTest :data-catalog:testDebugUnitTest
```

## 5) Pendências e riscos

1. O módulo `core-model` não possui classes de teste no momento (`:core-model:test` retorna `NO-SOURCE`).
2. O Room/KSP emite aviso de índice para foreign key composta em tabelas de catálogo; não impede build/testes, mas pode afetar desempenho em operações específicas.
3. Não foi implementado nada de Fase 2/3/4 (câmera, pipeline de visão, WorkManager avançado, UI funcional completa), conforme solicitado.
