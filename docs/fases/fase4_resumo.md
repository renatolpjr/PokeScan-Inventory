# PokéScan Inventory — Resumo da Fase 4

## Entregas concluídas

### 1) Tela de inventário
- Implementada no módulo `:feature-inventory` com agrupamento por lote.
- Cada card mostra miniatura, nome, número/coleção, quantidade e indicador de confiança (Alta / Revisar / Baixa).
- Cabeçalho com total de cartas e total pendente de revisão.
- Estado vazio amigável em português.
- Ação para iniciar revisão rápida quando há pendências.

### 2) Tela de detalhe da carta
- Exibe imagem ampliada, confiança e campos editáveis:
  - nome, coleção, número, raridade, idioma, condição, quantidade, SKU e preço.
- Ações de salvar edição, marcar revisado e excluir carta.
- Exclusão com diálogo de confirmação.
- Feedback por Snackbar.

### 3) Fluxo de revisão rápida
- Tela dedicada apenas para itens com revisão pendente.
- Mostra item atual, imagem e candidatos (`topCandidateIds` resolvidos no catálogo).
- Um toque para confirmar candidato.
- Opção de rejeitar todos e editar manualmente no detalhe.
- Opção de pular item.
- Progresso em formato `X de Y`.
- Resumo final com confirmadas e pendentes.
- Correção aplicada para contabilizar corretamente pendentes ao rejeitar/editar manualmente e evitar reprocessamento do mesmo item na sessão.

### 4) Tela de configurações
- Implementada no módulo `:feature-settings`.
- Controles de `RecognitionSettings`:
  - fallback generativo (ON/OFF)
  - consentimento LGPD (ON/OFF)
- Regra aplicada: consentimento não pode ser ativado sem fallback ativo.
- Texto explicativo sobre o que sai/não sai do dispositivo.
- Ação de exportar CSV UPSERT (36 colunas) reutilizando `CsvExporter` existente.
- Feedback de sucesso/erro na exportação.

### 5) Navegação Compose
- `NavHost` com barra inferior integrando:
  - Captura
  - Inventário
  - Revisão rápida
  - Configurações
- Rota de detalhe por `itemId`.
- Tela de captura permaneceu acessível.

## Decisões de arquitetura
- Mantido padrão MVVM com `ViewModel + StateFlow`, estado imutável por `data class` e eventos pontuais por `SharedFlow`.
- Novos casos de uso e contratos em `domain-inventory` para:
  - listar lotes/itens
  - listar pendentes de revisão
  - obter item por id
  - atualizar item
  - marcar revisado
  - excluir item
  - listar candidatos
  - confirmar item por candidato
  - observar/atualizar configurações
  - exportar CSV
- Implementações no `data-inventory` com transação (`withTransaction`) preservando deduplicação atômica `(batchId, sku)`.
- Persistência de candidatos de reconhecimento para suportar revisão rápida.
- Módulos novos adicionados e integrados:
  - `feature/feature-inventory` (`:feature-inventory`)
  - `feature/feature-settings` (`:feature-settings`)

## Validações executadas

### Testes
Comando:
- `./gradlew --no-daemon -Dorg.gradle.java.installations.paths=/usr/lib/jvm/java-17-openjdk-amd64 test`

Resultado:
- **BUILD SUCCESSFUL**
- Total de testes contabilizados nos XMLs: **83**
- Falhas: **0**
- Skipped: **0**

### Build APK debug
Comando:
- `./gradlew --no-daemon -Dorg.gradle.java.installations.paths=/usr/lib/jvm/java-17-openjdk-amd64 :app:assembleDebug`

Resultado:
- **BUILD SUCCESSFUL**
- APK: `app/build/outputs/apk/debug/app-debug.apk`
- Tamanho: **246.537.615 bytes (~235,12 MB)**

### Warnings de Room/KSP
- Verificação nos logs de `test` e `assembleDebug`: **nenhum warning encontrado** relacionado a índice do Room/KSP.

## Principais arquivos criados/alterados

### Novos módulos / UI
- `feature/feature-inventory/build.gradle.kts`
- `feature/feature-inventory/src/main/kotlin/br/com/pokescan/inventory/feature/inventory/ui/InventoryUiState.kt`
- `feature/feature-inventory/src/main/kotlin/br/com/pokescan/inventory/feature/inventory/ui/InventoryViewModels.kt`
- `feature/feature-inventory/src/main/kotlin/br/com/pokescan/inventory/feature/inventory/ui/InventoryScreens.kt`
- `feature/feature-settings/build.gradle.kts`
- `feature/feature-settings/src/main/kotlin/br/com/pokescan/inventory/feature/settings/ui/SettingsScreen.kt`
- `app/src/main/kotlin/br/com/pokescan/inventory/navigation/AppNavHost.kt`
- `app/src/main/kotlin/br/com/pokescan/inventory/ui/theme/PokeScanTheme.kt`

### Domínio e dados
- `domain-inventory/src/main/kotlin/br/com/pokescan/inventory/domain/inventory/InventoryManagementUseCases.kt`
- `domain-inventory/src/main/kotlin/br/com/pokescan/inventory/domain/inventory/SettingsContracts.kt`
- `domain-inventory/src/main/kotlin/br/com/pokescan/inventory/domain/inventory/UpsertContracts.kt`
- `data-inventory/src/main/kotlin/br/com/pokescan/inventory/data/inventory/repository/RoomInventoryRepository.kt`
- `data-inventory/src/main/kotlin/br/com/pokescan/inventory/data/inventory/repository/DefaultSettingsRepository.kt`
- `data-inventory/src/main/kotlin/br/com/pokescan/inventory/data/inventory/di/InventoryBindingsModule.kt`
- `data-inventory/src/main/kotlin/br/com/pokescan/inventory/data/inventory/work/BatchScanWorker.kt`

### Configuração e integração
- `settings.gradle.kts`
- `app/build.gradle.kts`
- `app/src/main/kotlin/br/com/pokescan/inventory/MainActivity.kt`

### Testes novos/atualizados
- `feature/feature-inventory/src/test/kotlin/br/com/pokescan/inventory/feature/inventory/ui/InventoryViewModelTest.kt`
- `feature/feature-inventory/src/test/kotlin/br/com/pokescan/inventory/feature/inventory/ui/QuickReviewViewModelTest.kt`
- `feature/feature-settings/src/test/kotlin/br/com/pokescan/inventory/feature/settings/ui/SettingsViewModelTest.kt`
- `domain-inventory/src/test/kotlin/br/com/pokescan/inventory/domain/inventory/UpsertScannedCardUseCaseTest.kt`

## Limitações remanescentes
- `CaptureOverlay` está com insets temporários em `0f` (ajuste visual fino pendente para barras do sistema em dispositivos reais).
- Embedding visual (MediaPipe) permanece em stub SHA-256.
- Fallback Gemini continua sem chamada efetiva (retorna `null`).
- Pré-processamento OpenCV ainda focado em crop central.
- Validação final de câmera em dispositivo físico permanece pendente.

## Observação operacional
- Nesta etapa, **não foi realizado commit nem push**, conforme solicitado.
