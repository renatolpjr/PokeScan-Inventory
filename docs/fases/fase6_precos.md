# Fase 6 — Preços pelo MYP Cards

## O que entrega
- Para cada carta identificada (tcgdexId + idioma), o app busca no MYP Cards e salva
  **mínimo, médio e máximo** em reais (`market_prices`).
- Detalhe da carta: quadro "Preço de mercado (NM)" com os três valores, data, botão
  "Atualizar preço" e o link de atribuição ao MYP Cards (exigido pela API).
- Configurações → "Preços (MYP Cards)": atualizar o inventário inteiro, token opcional
  (10 → 60 consultas/min) e qual preço vai para a coluna `price` do CSV quando o item não
  tem preço manual (padrão: médio).
- Depois de cada lote reconhecido, um worker busca os preços das cartas novas; preços valem
  7 dias, "não encontrada" é tentada de novo depois de 7 dias.

## Como a carta é encontrada (aprendizado)
`MypPriceResolver`, em ordem:
1. produto já encontrado antes (`/produto/{id}`, 1 chamada);
2. formato aprendido da coleção (`myp_set_formats`), 1 chamada;
3. busca por nome (`/pokemon/carta/{nome}`, nome em inglês e depois português), que devolve
   o código exato — o formato da coleção é aprendido daí;
4. variações de zeros: `041/86`, `041/086`, `41/86`, `41/086`, `041` (sem total).

Todo acerto grava prefixo, largura do número, sufixo do total e se o número tem letras
minúsculas. Um acerto posterior não apaga o que já se sabia (ex.: `102` não apaga a largura 3).

## Validação (04/12/2026)
- 221 coleções da TCGdex (en, sem TCG Pocket); 201 têm cartas listadas.
- 1 carta de cada coleção buscada por nome e, sem resultado, por código direto:
  **183 coleções confirmadas** → `data-inventory/src/main/assets/mypcards_sets.json`
  (gerado por `tools/mypcards/build_seed.py` a partir de `seed_rows.txt`).
- Formatos encontrados: `041/86` (143 coleções), `041/086` (19), sem total (9),
  número com letras minúsculas (promos/galerias como `tg11/172`).
- 38 coleções têm sigla diferente da TCGdex (ex.: Team Rocket RO→TR, Scarlet & Violet SVI→SV1,
  Paldea Evolved PAL→SV2, Celebrations CEL→CLB; Galerias de Treinador usam a coleção principal).
- Contraprova com 2 outras cartas (uma do começo e a última) em 40 coleções semeadas:
  66 de 76 acertaram de primeira só com o formato semeado; as que falharam são cartas especiais
  (galeria/secretas, promos com numeração própria) e caem na busca por nome e nas variações.
- Sem correspondência no MYP: kits de treinador antigos (TK1–TK4), McDonald's 2014/15/17/18,
  SM Black Star Promos, Rising Rivals (nomes "E4"), 30th Classic Collection, Celebrations
  Classic Collection.

## Limitações
- A API não traz o maior preço à venda: o "máximo" é o maior "menor preço" entre as impressões
  (Normal, Foil, Full-Art...) do idioma, nunca abaixo do médio.
- Mínimo e médio do MYP somam PT + EN. Japonês/chinês usam só as ofertas do idioma.
- Sem token: 10 consultas/min por rota. Um inventário de 300 cartas novas leva ~30 min na
  primeira vez (as coleções já aprendidas custam 1 chamada por carta).
