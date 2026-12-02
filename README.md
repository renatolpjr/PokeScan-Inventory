# PokéScan Inventory

Aplicativo Android nativo (Kotlin + Jetpack Compose) para captura e gestão de inventário de cartas Pokémon TCG.

## A ideia

O PokéScan Inventory transforma uma pilha de cartas de Pokémon TCG em um inventário pronto para importação. Você fotografa as cartas pela câmera, pela galeria ou a partir de uma pasta inteira. O app identifica cada uma no próprio aparelho, combinando OCR, comparação visual e o catálogo oficial da [TCGdex](https://tcgdex.dev/pt-br), e agrupa as repetidas por SKU (carta + idioma + versão + condição). No fim, exporta um CSV compatível com importação UPSERT, sem digitação manual. Só as cartas com baixa confiança vão para uma revisão rápida.

Descrição completa: [docs/VISAO_DO_PRODUTO.md](docs/VISAO_DO_PRODUTO.md)

## Situação atual

**Momento atual (01/12/2026):** Fases 0, 1 e 2 entregues. Build e testes validados com output real do Gradle. Próximo passo: Fase 3 (reconhecimento real), mediante aprovação.

O projeto está sendo executado em **4 fases incrementais**.

- ✅ **Fase 0 — Planejamento e arquitetura**: concluída
- ✅ **Fase 1 — Core de dados, catálogo e CSV**: concluída
- ✅ **Fase 2 — Captura e fila em lote**: concluída e verificada (37 testes unitários passando em 8 módulos, `app:assembleDebug` gerando o APK, sem warnings de índice do Room)
- ⏳ **Fase 3 — Reconhecimento real**: próxima etapa, aguardando aprovação para iniciar
- ⏳ **Fase 4 — Revisão final e configurações**: pendente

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

### Fase 3 — Reconhecimento real (pendente)
- Pipeline de visão computacional (OCR + matching + confiança)
- Estratégias de fallback para baixa confiança

### Fase 4 — Revisão final e operação completa (pendente)
- Telas finais de revisão e edição
- Configurações e polimento de UX
- Preparação para release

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
- `feature/feature-capture`

## Como compilar

```bash
./gradlew :app:assembleDebug
```

## Como rodar os testes principais

```bash
./gradlew \
  :feature-capture:testDebugUnitTest \
  :core-database:testDebugUnitTest \
  :data-inventory:testDebugUnitTest \
  :domain-inventory:test \
  :core-network:testDebugUnitTest \
  :core-datastore:testDebugUnitTest \
  :core-security:testDebugUnitTest \
  :data-catalog:testDebugUnitTest
```

## Observação

O projeto segue o fluxo incremental com validação por fase antes de avançar para as próximas etapas.
