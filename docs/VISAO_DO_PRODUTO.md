# PokéScan Inventory: visão do produto

## A ideia em uma frase

Transformar uma pilha de cartas de Pokémon TCG em um inventário digital pronto para importação. O usuário fotografa as cartas, o app identifica cada uma com a ajuda do catálogo oficial da TCGdex e gera um CSV que entra direto no sistema de vendas por UPSERT, sem digitação manual.

## O problema

Cadastrar cartas avulsas uma a uma é lento e sujeito a erro. Cada carta tem coleção, número, idioma, versão (normal, holo, reverse foil, full art, promo) e condição, e essas combinações definem itens diferentes de estoque. Siglas impressas no rodapé, como `SVI`, `PAL` e `OBF`, não batem com os identificadores oficiais da TCGdex (`sv01`, `sv02`, `sv03`), e artes alternativas ou promos confundem quem tenta identificar só pelo nome.

## Como o app resolve

**1. Captura rápida, de três formas.** Pela câmera, em disparo contínuo com uma moldura no formato da carta (63×88 mm) que fotografa sozinha quando a imagem estabiliza; pela galeria, com seleção múltipla; ou importando uma pasta inteira de fotos de uma vez.

**2. Processamento em lote, em segundo plano.** As fotos entram numa fila persistente que continua rodando com o app fechado, pode ser pausada e retomada e tolera falhas item a item.

**3. Reconhecimento híbrido no próprio aparelho.** Cada foto passa por um pipeline em camadas:
- **Recorte (OpenCV):** a carta é recortada e tem a perspectiva corrigida.
- **OCR (ML Kit):** o OCR lê número, sigla, nome e HP.
- **Tradução de sigla:** um tradutor local converte a sigla impressa no ID oficial da TCGdex.
- **Comparação visual (MediaPipe):** quando há empate entre candidatos, a arte da foto é comparada com as imagens oficiais.
- **Fallback opcional:** só as cartas com confiança abaixo de 85% podem ser enviadas a uma IA multimodal, se o usuário configurar uma chave de API.

O resultado traz uma nota de confiança (0–100) e até 3 candidatos.

**4. Revisão rápida só do que importa.** Cartas com alta confiança são aprovadas automaticamente. As duvidosas aparecem lado a lado (foto real × imagem oficial), com chips para ajustar condição e versão e escolher entre os candidatos.

**5. Inventário sem duplicatas.** Cada combinação de carta, idioma, versão e condição gera um SKU determinístico (ex.: `SV01-125-PT-REV-NM`). Se a mesma carta aparecer de novo no lote, o estoque é somado em vez de criar uma linha repetida.

**6. Exportação pronta para o sistema de vendas.** O CSV segue o padrão RFC 4180 e tem os 36 cabeçalhos aceitos pelo importador, com UPSERT por `sku` e `tcgdex_id` sempre preenchidos. No modo enxuto (padrão), o backend completa os metadados via `tcgdex_id`. O modo completo inclui nome, expansão, número e raridade. Preços podem ser exportados no padrão BR (`12,50`) ou US (`12.50`).

## Princípios

- **Offline primeiro:** o reconhecimento roda no aparelho, com cache local do catálogo. A rede serve para sincronizar o catálogo e, opcionalmente, para o fallback.
- **Precisão acima de velocidade cega:** OCR e comparação visual se complementam, e o que não atinge a confiança mínima vai para revisão humana em vez de entrar errado no estoque.
- **Privacidade:** a chave de API opcional fica criptografada no Android Keystore, e o fallback envia apenas a arte recortada.
- **Multi-idioma:** o catálogo funciona em `pt-br` (padrão), `en` e `ja`.

## Estado atual

O roadmap e o status de cada fase estão no [README](../README.md).
