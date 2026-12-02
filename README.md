# PokéScan Inventory

Aplicativo Android para transformar fotos de cartas Pokémon TCG em inventário estruturado e exportável.

## Ideia principal do app

O **PokéScan Inventory** foi criado para colecionadores, lojistas e jogadores que precisam catalogar cartas Pokémon TCG com rapidez e consistência usando apenas o celular. Em vez de preencher planilhas manualmente, o usuário pode capturar cartas em lote diretamente pela câmera, selecionar imagens da galeria ou importar uma pasta inteira.

A proposta central é reduzir o trabalho operacional de cadastro: o app interpreta os sinais visuais e textuais da carta, sugere automaticamente a identificação e organiza tudo por lote. Isso permite montar inventários grandes sem perder rastreabilidade, mantendo histórico de progresso e controle de itens processados.

Quando a confiança da identificação não é alta o suficiente, o fluxo prioriza revisão rápida para evitar erros silenciosos. Assim, o usuário não precisa revisar tudo do zero: ele foca apenas nos casos duvidosos, com contexto suficiente para decisão.

No final, o inventário pode ser exportado em **CSV de 36 colunas no formato UPSERT**, pronto para importar em planilhas ou sistemas de coleção. O problema que o app resolve é direto: **catalogar coleções manualmente é lento, cansativo e sujeito a erro humano**.

## Como funciona

1. **Captura**: o usuário adiciona imagens pela câmera, galeria ou pasta (SAF).
2. **Pré-processamento da imagem**: enquadramento e recorte para padronizar a área útil da carta.
3. **OCR estruturado**: extração de campos textuais relevantes para identificação.
4. **Embedding visual**: geração de representação vetorial visual para comparação.
5. **Casamento no catálogo TCGdex**: busca de candidatos prováveis por metadados e sinais visuais.
6. **Blend de score**: composição da confiança final com **OCR (0.6) + visual (0.4)**.
7. **Fallback opcional**: quando score < 85, pode acionar visão generativa (somente se habilitada por política de privacidade).
8. **Revisão rápida**: validação humana dos casos com baixa confiança.
9. **Exportação CSV UPSERT**: saída padronizada com 36 colunas.

## Status do projeto

| Fase | Status | Resumo |
|---|---|---|
| Fase 0 — Planejamento e arquitetura | Concluída | Definição da arquitetura multi-módulo, convenções Gradle KTS, modelo de dados e regras de inventário. |
| Fase 1 — Fundação de dados e catálogo | Concluída | Base Room/Hilt/KSP, contratos de domínio, integração de catálogo e exportação CSV UPSERT. |
| Fase 2 — Captura e fila em lote | Concluída | Fluxo de captura (câmera/galeria/pasta), fila com WorkManager, progresso por lote e deduplicação transacional. |
| Fase 3 — Reconhecimento híbrido | Concluída | Engine OCR + visual com blend de score, gate de fallback por privacidade e integração com estágio de reconhecimento. |
| Fase 4 — UI Compose e revisão rápida | Concluída | Entrega da UI Compose com inventário, detalhe, revisão rápida e configurações; navegação com barra inferior; suíte com 83 testes. |

## Arquitetura e módulos

| Módulo Gradle | Responsabilidade |
|---|---|
| `app` | Ponto de entrada Android, agregação de DI e navegação principal. |
| `core-common` | Utilitários compartilhados (clock, helpers e base comum). |
| `core-model` | Modelos de domínio e configurações compartilhadas (incluindo política de privacidade). |
| `core-database` | Entidades, DAOs, schema Room e persistência local. |
| `domain-inventory` | Regras de negócio do inventário, lote, SKU e contratos de fila. |
| `data-inventory` | Implementações Room/WorkManager para inventário e processamento em lote. |
| `domain/domain-recognition` | Contratos e modelos do motor de reconhecimento híbrido. |
| `data/data-recognition` | Orquestração da engine e infraestrutura de reconhecimento. |
| `vision/vision-opencv` | Pré-processamento visual com OpenCV (recorte/enquadramento). |
| `vision/vision-ocr` | OCR estruturado com ML Kit e normalização de campos. |
| `vision/vision-embedding` | Embedding visual (atualmente implementação stub determinística). |
| `vision/vision-fallback` | Fallback de visão generativa controlado por política LGPD. |
| `feature/feature-capture` | UI de captura: câmera, galeria, pasta SAF e interação de lote. |

## Stack técnica

- Kotlin
- Jetpack Compose
- Gradle Kotlin DSL (KTS) com Version Catalog
- Hilt
- KSP
- Room
- ML Kit
- TCGdex
- DataStore

## Privacidade e LGPD

- O fallback de visão generativa é **opt-in explícito** e vem **desligado por padrão**.
- Existe **consentimento separado** para habilitar recursos com potencial envio externo.
- Antes de qualquer integração externa, há **sanitização de dados** para reduzir exposição de informação sensível.
- O fluxo padrão prioriza **processamento local on-device**.

## Como compilar e testar

```bash
./gradlew :app:assembleDebug
./gradlew test
```

Resultado atual validado no projeto:
- **83 testes**
- **0 falhas**
- **APK debug: ~246 MB (235,12 MiB)**

## Limitações conhecidas

1. O embedding do MediaPipe ainda está como **stub determinístico SHA-256** (não é embedding visual real).
2. A chamada real ao **Gemini Vision** ainda não está implementada.
3. A correção completa de perspectiva no OpenCV ainda não está pronta (hoje há apenas **crop central**).
4. A validação de câmera em hardware físico ainda está pendente.

## Roadmap

- Implementar embedding visual real com MediaPipe (substituir o stub determinístico atual).
- Integrar chamada real ao Gemini Vision no fallback, com observabilidade e controles de custo.
- Completar correção de perspectiva com OpenCV (detecção de quadrilátero + warp completo).
- Validar câmera e fluxo de captura em hardware físico (latência, foco e estabilidade em lote).
- Ampliar testes instrumentados em dispositivo para navegação, edição manual e revisão rápida ponta a ponta.

## Licença

**A definir.**
