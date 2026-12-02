# PokéScan Inventory

Aplicativo Android nativo (Kotlin + Jetpack Compose) para digitalização e gestão de inventário de cartas Pokémon TCG.

## Momento atual do projeto

O projeto está em evolução por fases.

### Status por fase

- ✅ **Fase 0 — Planejamento e arquitetura**
  - Árvore de módulos definida
  - Version Catalog fixado
  - Fluxo do reconhecimento definido
  - Esquema Room (DDL) definido

- ✅ **Fase 1 — Core de dados, catálogo e CSV**
  - Multi-módulo Gradle com build-logic e KSP
  - Room v1 com entidades/DAOs/converters e seed
  - DataStore tipado
  - Segurança (AES-GCM/Keystore)
  - Integração de rede base (TCGdex)
  - SKU determinístico + deduplicação por lote
  - Exportação CSV RFC 4180
  - Testes unitários e Robolectric validados

- 🚧 **Fase 2 — Captura e fila em lote (em implementação)**
  - Módulo `feature-capture` criado
  - Estruturas iniciais para CameraX, burst e overlay 63:88
  - Estruturas iniciais para Photo Picker e SAF
  - Contratos e casos de uso de fila em lote adicionados
  - Worker de lote com WorkManager/Hilt iniciado
  - Ajustes de índices Room para remover warnings em progresso

- ⏳ **Fase 3 — Reconhecimento real (visão computacional)**
  - OpenCV + OCR + embeddings + score de confiança
  - Fallback de visão opcional

- ⏳ **Fase 4 — UI final de revisão e operação completa**
  - Fluxos de revisão, ajustes finais e polimento

## Roadmap

## Curto prazo (próximos passos)

1. Concluir a Fase 2 com foco em:
   - captura contínua estável
   - enfileiramento robusto em lote
   - pausa/retomada sem reprocessar itens `DONE`
   - tolerância a falhas com retries e limite de tentativas
2. Consolidar suíte de testes da Fase 2 (unidade + WorkManager TestDriver).
3. Garantir build limpo sem warnings de índice Room.

## Médio prazo

1. Implementar Fase 3 com pipeline de reconhecimento real.
2. Integrar score de confiança e top candidates para revisão.
3. Medir desempenho em lotes grandes e otimizar throughput.

## Longo prazo

1. Finalizar Fase 4 com UX completa de revisão/edição.
2. Endurecer observabilidade e métricas de processamento.
3. Preparar releases beta e ajustes para produção.

## Estrutura atual (alto nível)

- `app`
- `core-common`, `core-model`, `core-database`, `core-datastore`, `core-network`, `core-security`, `core-testing`
- `domain-inventory`
- `data-inventory`, `data-catalog`
- `feature/feature-capture`

## Observação

Este repositório está sendo atualizado incrementalmente conforme aprovação de cada fase do plano.
