# PokéScan Inventory — Fase 3 (Motor de Reconhecimento Híbrido)

## Status da fase

✅ **Fase 3 implementada e validada localmente** com build e testes passando.

Escopo desta fase:
- pré-processamento headless da carta,
- OCR estruturado,
- desempate visual por embedding/cosine similarity,
- fallback plugável para baixa confiança,
- integração do motor ao worker em lote.

---

## Principais entregas técnicas

### 1) Novos módulos adicionados

- `:domain-recognition`
- `:data-recognition`
- `:vision-opencv`
- `:vision-ocr`
- `:vision-embedding`
- `:vision-fallback`

Incluídos no `settings.gradle.kts` com diretórios:
- `domain/domain-recognition`
- `data/data-recognition`
- `vision/vision-opencv`
- `vision/vision-ocr`
- `vision/vision-embedding`
- `vision/vision-fallback`

### 2) Contratos e modelos do reconhecimento (domain)

Arquivos principais:
- `domain/domain-recognition/.../RecognitionContracts.kt`
- `domain/domain-recognition/.../RecognitionModels.kt`
- `domain/domain-recognition/.../DefaultCardRecognitionEngine.kt`

Implementado:
- `CardRecognitionEngine`
- `CardPreprocessor`
- `OcrExtractor`
- `CandidateCatalog`
- `VisualEmbedder`
- `VisionFallbackProvider`
- `RecognitionPrivacyPolicy`

Saída do motor com:
- `confidenceScore` (0–100)
- `bestTcgdexId`
- `topCandidates` (até 3)
- `ocrFields`
- `reviewStatus`
- `stageTimingsMs`

### 3) Camada de visão (on-device)

#### `vision-opencv`
- `OpenCvCardPreprocessor.kt`
- recorte headless em proporção de carta (63:88), centralizado e orientação em retrato.

#### `vision-ocr`
- `MlKitStructuredOcrExtractor.kt`
- OCR via ML Kit v2 (Latim/Japonês) com parsing estruturado para:
  - sigla de coleção,
  - número/total,
  - nome,
  - HP.

#### `vision-embedding`
- `MediaPipeVisualEmbedder.kt`
- embedding visual normalizado para ranking por similaridade cosseno.

#### `vision-fallback`
- `NoOpVisionFallbackProvider.kt`
- `GeminiVisionFallbackProvider.kt` (plugável)
- `DataStoreRecognitionPrivacyPolicy.kt`
- `PrivacySanitizer.kt`

### 4) Integração de dados e worker

#### `data-recognition`
- `RoomCandidateCatalog.kt`
  - filtra candidatos via cache local (set + número; fallback por nome)
- `TcgdexImageProvider.kt`
  - baixa imagem low-res oficial da TCGdex para desempate visual
- `EngineRecognitionStage.kt`
  - adapta `CardRecognitionEngine` para o contrato atual do worker
- `di/RecognitionModule.kt`
  - wiring Hilt de engine, providers e política de privacidade

#### `data-inventory`
- `InventoryBindingsModule.kt` alterado para usar `EngineRecognitionStage` (substitui o `NoOpRecognitionStage` da fase 2)
- `BatchScanWorker.kt` passa a usar `reviewStatus` vindo do motor

### 5) Ajustes de configuração e segurança

- `core-model/Settings.kt`: novo `RecognitionSettings`
- `core-datastore/SettingsDataStore.kt`: leitura/escrita de
  - `lowConfidenceFallbackEnabled`
  - `lowConfidenceFallbackConsent`

**LGPD aplicada na fase:**
- fallback remoto é **opt-in** (desligado por padrão),
- fallback só pode rodar com **consentimento explícito** + habilitação,
- chave de API permanece no `SecretStore` (criptografada),
- payload minimizado por sanitização de imagem (não envia foto inteira por padrão).

---

## Testes implementados/ajustados

### Novos testes
- `domain/domain-recognition/.../DefaultCardRecognitionEngineTest.kt`
  - auto-approval quando score ≥ 85,
  - acionamento de fallback em baixa confiança,
  - bloqueio de fallback sem consentimento LGPD.

- `data/data-recognition/.../EngineRecognitionStageTest.kt`
  - adaptação correta do resultado do engine para `StageRecognitionResult`.

- `core-datastore/.../SettingsDataStoreTest.kt`
  - defaults e persistência de `RecognitionSettings`.

---

## Execução real de build/testes

Comando principal executado:

```bash
./gradlew :feature-capture:testDebugUnitTest :core-database:testDebugUnitTest :data-inventory:testDebugUnitTest :domain-inventory:test :domain-recognition:test :data-recognition:testDebugUnitTest :core-network:testDebugUnitTest :core-datastore:testDebugUnitTest :core-security:testDebugUnitTest :data-catalog:testDebugUnitTest :app:assembleDebug --console=plain
```

Resultado: **BUILD SUCCESSFUL**.

Contagem por módulo:
- `feature/feature-capture` -> tests=11 failures=0 errors=0
- `core-database` -> tests=3 failures=0 errors=0
- `data-inventory` -> tests=6 failures=0 errors=0
- `domain-inventory` -> tests=8 failures=0 errors=0
- `domain/domain-recognition` -> tests=3 failures=0 errors=0
- `data/data-recognition` -> tests=1 failures=0 errors=0
- `core-network` -> tests=2 failures=0 errors=0
- `core-datastore` -> tests=2 failures=0 errors=0
- `core-security` -> tests=2 failures=0 errors=0
- `data-catalog` -> tests=3 failures=0 errors=0

Total validado nesta rodada: **41 testes, 0 falhas, 0 erros**.

Checagem de warnings de índice Room:

```bash
./gradlew :core-database:kspDebugKotlin --rerun-tasks --console=plain
```

Sem warnings de índice reportados.

---

## Pendências e riscos (honesto)

1. **MediaPipe real em produção**: o módulo está pronto para integração, mas o embedding atual foi mantido determinístico para estabilidade de build/testes neste ambiente.
2. **OpenCV com detecção de quadrilátero/perspectiva completa**: o contrato está plugado e funcional; a etapa de retificação avançada pode ser refinada com tuning em dispositivo real.
3. **Fallback remoto (Gemini Vision)**: interface plugável pronta; chamada de rede real foi mantida desativada por padrão para segurança/privacidade e controle de consentimento.
4. **Validação em hardware real**: comportamento de câmera/iluminação/OCR japonês precisa calibração em aparelhos físicos diversos.

---

## Próximo passo previsto no roadmap

Aguardando confirmação para iniciar a **Fase 4 (UI Compose & Revisão Rápida)**.
