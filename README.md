# PokéScan Inventory

Aplicativo Android nativo (Kotlin + Jetpack Compose) para captura e gestão de inventário de cartas Pokémon TCG.

## A ideia

O PokéScan Inventory transforma uma pilha de cartas de Pokémon TCG em um inventário pronto para importação. Você fotografa as cartas pela câmera, pela galeria ou a partir de uma pasta inteira. O app identifica cada uma no próprio aparelho, combinando OCR, comparação visual e o catálogo oficial da [TCGdex](https://tcgdex.dev/pt-br), e agrupa as repetidas por SKU (carta + idioma + versão + condição). No fim, exporta um CSV compatível com importação UPSERT, sem digitação manual. Só as cartas com baixa confiança vão para uma revisão rápida.

Descrição completa: [docs/VISAO_DO_PRODUTO.md](docs/VISAO_DO_PRODUTO.md)

## Situação atual

**Momento atual (02/12/2026):** Fases 0 a 4 entregues em código. Fase 5 (motores reais de visão) em andamento: OpenCV com detecção de contorno/perspectiva implementado; MediaPipe e Gemini com correções de DI/segurança aplicadas, **aguardando execução de `./gradlew test` e `:app:assembleDebug`** para validar.

O projeto está sendo executado em **fases incrementais**.

- ✅ **Fase 0 — Planejamento e arquitetura**: concluída
- ✅ **Fase 1 — Core de dados, catálogo e CSV**: concluída
- ✅ **Fase 2 — Captura e fila em lote**: concluída e verificada (37 testes unitários passando em 8 módulos, `app:assembleDebug` gerando o APK, sem warnings de índice do Room)
- ✅ **Fase 3 — Motor de reconhecimento híbrido**: concluída (41 testes passando no ambiente do agente anterior)
- ✅ **Fase 4 — UI Compose e revisão rápida**: concluída (83 testes passando no ambiente do agente anterior)
- 🚧 **Fase 5 — Motores reais (OpenCV / MediaPipe / Gemini)**: em andamento, build pendente de validação

## Roadmap por fase

### Fase 0 — Planejamento e arquitetura (concluída)
- Estrutura multi-módulo definida
- Version Catalog e convenções Gradle Kotlin DSL
- Modelagem inicial de domínio e banco

### Fase 1 — Core de dados, catálogo e CSV (concluída)
- Room (entidades, DAOs, migração inicial)
- Repositório de inventário e deduplicação por SKU/lote
- Integração de catálogo
- Exportação CSV
- Testes unitários e Robolectric da base

### Fase 2 — Captura e fila em lote (concluída)
- Módulo `feature-capture` com fluxo de captura
- Overlay de enquadramento (proporção 63:88)
- Debounce de burst e detector de estabilidade de luminância
- Importação por SAF/pasta
- Fila de processamento em lote no domínio/dados
- WorkManager + Worker para processamento em background
- Pausa/retomada por lote e progresso
- Correções finais: imports de `WindowInsets.safeDrawing`, `room-runtime` exposto como `api`, teste do overlay dividido em telas estreitas e largas
- Reconhecimento ainda é um estágio *no-op* (retorna UNIDENTIFIED), a ser substituído na Fase 3

### Fase 3 — Motor de reconhecimento híbrido (concluída)
- Módulos `domain-recognition`, `data-recognition`, `vision-opencv`, `vision-ocr`, `vision-embedding`, `vision-fallback`
- `CardRecognitionEngine`: pré-processamento → OCR estruturado (ML Kit Latim/Japonês) → desempate visual (cosine similarity) → fallback opcional
- Saída com `confidenceScore`, `bestTcgdexId`, top-3 candidatos e `reviewStatus`
- `EngineRecognitionStage` substitui o estágio *no-op* da Fase 2 no worker
- Fallback remoto opt-in com consentimento LGPD explícito
- Detalhes: [docs/fases/fase3_resumo.md](docs/fases/fase3_resumo.md)

### Fase 4 — UI Compose e revisão rápida (concluída)
- `feature-inventory`: inventário por lote, detalhe editável da carta e revisão rápida com candidatos
- `feature-settings`: fallback/consentimento LGPD e exportação CSV UPSERT
- Navegação com barra inferior (Captura, Inventário, Revisão, Configurações)
- Detalhes: [docs/fases/fase4_resumo.md](docs/fases/fase4_resumo.md)

### Fase 5 — Motores reais de visão (em andamento)
- ✅ OpenCV: detecção de quadrilátero (Canny + `approxPolyDP`) e `warpPerspective`, com fallback para crop central
- ✅ MediaPipe `ImageEmbedder` com cache LRU e degradação para stub quando o modelo não está disponível
- ✅ Gemini Vision: chave no header `x-goog-api-key`, payload JSON via kotlinx.serialization, retry em 429/5xx, chave lida do `SecretStore` (nunca embutida no APK)
- ⏳ Rodar `./gradlew test` e `:app:assembleDebug` e medir o APK
- ⏳ Adicionar o modelo `mobilenet_v3_small_embedder.tflite` em `vision/vision-embedding/src/main/assets/`
- ⏳ Campo para o usuário cadastrar a API key do Gemini na tela de Configurações
- ⏳ Reduzir o APK (~235 MB) com `abiFilters`/splits por ABI
- ⏳ Migrar rotas para Navigation Compose Type-Safe (`@Serializable`)
- ⏳ Validação em dispositivo físico (câmera, iluminação, OCR japonês)

## Stack técnica

- **Linguagem:** Kotlin
- **UI:** Jetpack Compose
- **Arquitetura:** multi-módulo por camadas
- **DI:** Hilt
- **Persistência:** Room
- **Processamento assíncrono:** Coroutines + WorkManager
- **Build:** Gradle Kotlin DSL + Version Catalog + KSP

## Estrutura de módulos

- `app`
- `core-common`
- `core-model`
- `core-database`
- `core-datastore`
- `core-network`
- `core-security`
- `core-testing`
- `domain-inventory`
- `data-inventory`
- `data-catalog`
- `domain/domain-recognition`
- `data/data-recognition`
- `vision/vision-opencv`
- `vision/vision-ocr`
- `vision/vision-embedding`
- `vision/vision-fallback`
- `feature/feature-capture`
- `feature/feature-inventory`
- `feature/feature-settings`

## Como compilar

```bash
./gradlew :app:assembleDebug
```

## Como rodar os testes

```bash
./gradlew test
```

Requisitos: JDK 17 e Android SDK (API 35) configurado em `local.properties` (`sdk.dir=...`) ou `ANDROID_HOME`.

## Observação

O projeto segue o fluxo incremental com validação por fase antes de avançar para as próximas etapas.
