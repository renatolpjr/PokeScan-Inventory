# Avaliação no emulador — Fases 4 e 5 (melhorias de visão e re-teste)

Mesmo conjunto da Fase 3 (`FASE3_BASELINE.md`): 305 imagens, mesmo fluxo real (pasta no seletor do sistema →
`BatchScanWorker` → recorte → OCR → catálogo), app reinstalado limpo e catálogos ressincronizados antes de cada rodada.
O nome do arquivo nunca entra na identificação.

## O que mudou no pipeline (Fase 4)

| Item pedido | Implementação | Ficou? |
|---|---|---|
| Recorte: cinza → Canny → contornos → maior retângulo → `warpPerspective` | O app já tinha cinza/Canny/approxPolyDP/warp. Novo **detector robusto** (`OpenCvNativePipeline.selectRobustQuadrilateral`): Canny com limiares pela mediana, dilatado e fechado + máscara de Otsu, contornos externos, casco convexo, approxPolyDP com tolerância crescente até 4 cantos, filtro de proporção 63:88, área e preenchimento (`CardPerspectiveMath.cardQuadScore`). No protótipo achou a carta em 173/173 fotos (o antigo: 5/173) | Sim, como **alternativa ao crop central**: o retângulo externo (com a margem da capinha) continua primeiro, porque preserva a linha do rodapé |
| Nitidez na carta recortada | `OcrImageFilters.sharpen` (máscara de desfoque) | Só nas ROIs. Na carta inteira o OCR leu 6% menos texto e marcou escrita japonesa em mais cartas EN/PT (tentativa 1) |
| Upscale do texto pequeno antes do OCR | Rodapé: região da foto original ampliada para ~40 px por linha (já existia) + nitidez como 1ª passada (`nitida`). Nome: faixa do topo ampliada 2,5× bicúbica + nitidez | Sim |
| ROIs fixas (nome, numeração/coleção) | `RoiNameReader` (faixa 1,5–12% do topo da carta endireitada) e `RoiFooterRefiner` (linha da numeração ou faixa de baixo) | Sim |
| OCR por ROI (Tesseract ou atual) | **Tesseract 5 avaliado** nas mesmas ROIs do rodapé das 173 fotos (cinza, invertida, Otsu, Otsu invertida; `proto/roi_proto.py`): leu o número certo em **43/173 (25%)** no melhor caso, ~1 s por foto. O ML Kit atual acerta a carta em 87%. Ficou o ML Kit por ROI | ML Kit |
| Quando reler o rodapé | Tentativa 1: sempre. Final: quando o rodapé não foi lido **ou** veio com sigla fora do catálogo ("OMI" no lugar de M1L). Nesse caso, uma passada só, e só vale se confirmar | Final |

## Antes × depois (Fase 5)

"Carta certa" = coleção + número. Tempo = soma das etapas do motor no emulador x86 (sem aceleração; no aparelho é menor).

| Grupo | Fotos | Carta certa antes → depois | SKU exato antes → depois | Aprovada auto correta antes → depois | Aprovadas erradas antes → depois | Tempo médio antes → depois |
|---|---|---|---|---|---|---|
| **GERAL** | 305 | 73,8% → **76,4%** | 70,2% → 72,8% | 53,8% → 57,0% | 4 → 4 | 5,4 s → 7,6 s |
| Galeria do usuário (JA, fotos reais) | 173 | 87,3% → **91,3%** | 87,3% → 91,3% | 63,6% → 68,8% | 0 → 0 | 5,2 s → **4,2 s** |
| Dataset JA | 39 | 82,1% → 82,1% | 82,1% → 82,1% | 74,4% → 74,4% | 1 → 1 | 5,9 s → 10,1 s |
| Dataset PT | 39 | 76,9% → **79,5%** | 76,9% → 79,5% | 61,5% → 64,1% | 0 → 0 | 5,5 s → 11,9 s |
| Dataset EN | 39 | 30,8% → 30,8% | 2,6% → 2,6% | 2,6% → 2,6% | 2 → 2 | 6,5 s → 13,6 s |
| Dataset ZH | 15 | 0% → 0% | 0% → 0% | 0% → 0% | 1 → 1 | 3,9 s → 14,4 s |

- 10 imagens passaram a ser identificadas e 2 pioraram (`ds_ja/SV6-133`, `ds_pt/SM10-118`).
- **Tentativa 1 (descartada):** carta certa 69,5%, aprovada auto correta 43,3%, 9 aprovadas erradas, 10,4 s. As causas
  (recorte colado à borda cortando o rodapé, releitura sempre trocando leituras certas, nitidez na carta inteira) levaram à versão final.
- **Tempo:** nas fotos reais caiu (OCR 3,2 → 2,3 s, recorte 0,7 → 0,5 s). Nas imagens de catálogo subiu: a releitura do
  rodapé roda em quase todas (cartas antigas sem sigla) e custou 1,1 → 4,5 s; o OCR da carta inteira, cujo código não mudou,
  também subiu (3,4 → 5,8 s), sinal de carga variável no emulador nessa parte da rodada. Vale medir no S24.
- O catálogo chinês (PokéWallet) voltou com 6 060 cartas em vez de 7 251 (cota da API por hora); não afeta o resultado:
  as coleções ZH testadas não existem nele.

## Problemas que restam

**Galeria do usuário:** OCR: sigla da coleção errada 5; OCR: número errado 5; OCR: rodapé não lido 5

**Datasets:** OCR: rodapé não lido 19; Idioma: carta EN sem código de idioma cai no catálogo PT/JA 15; Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet) 15; OCR: sigla da coleção errada 6; OCR: número errado 2

| Imagem | SKU esperado | SKU retornado | Confiança | Status | Causa provável |
|---|---|---|---|---|---|
| user_jp/M1L-071-JA-NRM-NM.jpg | M1L-071-JA-NRM-NM | SV9A-011-JA-NRM-NM | 57% | NEEDS_REVIEW | OCR: sigla da coleção errada: coleção/sigla errada (sigla lida OMI, SV9A-011) |
| user_jp/M1L-073-JA-NRM-NM.jpg | M1L-073-JA-NRM-NM | M1L-078-JA-NRM-NM | 54% | NEEDS_REVIEW | OCR: número errado: OCR leu número errado (lido 078/063) |
| user_jp/M1L-074-JA-NRM-NM.jpg | M1L-074-JA-NRM-NM | SV9A-014-JA-NRM-NM | 54% | NEEDS_REVIEW | OCR: sigla da coleção errada: coleção/sigla errada (sigla lida OMI, SV9A-014) |
| user_jp/M1S-064-JA-NRM-NM.jpg | M1S-064-JA-NRM-NM | SV9A-006-JA-NRM-NM | 58% | NEEDS_REVIEW | OCR: número errado: OCR leu número errado (lido 06/063) |
| user_jp/M1S-067-JA-NRM-NM.jpg | M1S-067-JA-NRM-NM | — | 0% | UNIDENTIFIED | OCR: sigla da coleção errada: sem candidata no catálogo (lido 067/069, sigla O1S) |
| user_jp/M1S-068-JA-NRM-NM.jpg | M1S-068-JA-NRM-NM | SV9A-069-JA-NRM-NM | 59% | NEEDS_REVIEW | OCR: sigla da coleção errada: coleção/sigla errada (sigla lida DMI, SV9A-069) |
| user_jp/M1S-073-JA-NRM-NM.jpg | M1S-073-JA-NRM-NM | M1S-078-JA-NRM-NM | 54% | NEEDS_REVIEW | OCR: número errado: OCR leu número errado (lido 078/063) |
| user_jp/M1S-074-JA-NRM-NM.jpg | M1S-074-JA-NRM-NM | SV9A-017-JA-NRM-NM | 64% | NEEDS_REVIEW | OCR: número errado: OCR leu número errado (lido 7/063) |
| user_jp/M4-091-JA-NRM-NM.jpg | M4-091-JA-NRM-NM | SV9A-009-JA-NRM-NM | 60% | NEEDS_REVIEW | OCR: número errado: OCR leu número errado (lido 09/083) |
| user_jp/S12A-188-JA-NRM-NM.jpg | S12A-188-JA-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| user_jp/SV4M-071-JA-NRM-NM.jpg | SV4M-071-JA-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| user_jp/SV7-108-JA-NRM-NM.jpg | SV7-108-JA-NRM-NM | SV7-103-JA-NRM-NM | 80% | NEEDS_REVIEW | OCR: sigla da coleção errada: coleção/sigla errada (sigla lida SV7, SV7-103) |
| user_jp/SV8-107-JA-NRM-NM.jpg | SV8-107-JA-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| user_jp/SV9-101-JA-NRM-NM.jpg | SV9-101-JA-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| user_jp/SV9-103-JA-NRM-NM.jpg | SV9-103-JA-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_en/BASE5-1-EN-NRM-NM.jpg | BASE5-1-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_en/BASE5-42-EN-NRM-NM.jpg | BASE5-42-EN-NRM-NM | SV04-042-PT-NRM-NM | 60% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo pt) |
| ds_en/BASE5-83-EN-NRM-NM.jpg | BASE5-83-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_en/EX12-1-EN-NRM-NM.jpg | EX12-1-EN-NRM-NM | SWSH2-11-PT-NRM-NM | 60% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo pt) |
| ds_en/EX12-47-EN-NRM-NM.jpg | EX12-47-EN-NRM-NM | SWSH2-41-PT-NRM-NM | 60% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo pt) |
| ds_en/EX12-93-EN-NRM-NM.jpg | EX12-93-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_en/GYM1-1-EN-NRM-NM.jpg | GYM1-1-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) [crop central] |
| ds_en/GYM1-132-EN-NRM-NM.jpg | GYM1-132-EN-NRM-NM | ME01-032-PT-NRM-NM | 58% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo pt) |
| ds_en/GYM1-67-EN-NRM-NM.jpg | GYM1-67-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_en/ME03-001-EN-NRM-NM.jpg | ME03-001-EN-NRM-NM | ME03-001-PT-NRM-NM | 96% | AUTO_APPROVED | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: carta certa, idioma errado (catálogo pt) |
| ds_en/ME03-063-EN-NRM-NM.jpg | ME03-063-EN-NRM-NM | PW-F16460A186E43259AB951907F9A | 45% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo zh-tw) |
| ds_en/NEO1-1-EN-NRM-NM.jpg | NEO1-1-EN-NRM-NM | ME04-090-PT-NRM-NM | 65% | AUTO_APPROVED | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo pt) |
| ds_en/NEO1-111-EN-NRM-NM.jpg | NEO1-111-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_en/NEO1-56-EN-NRM-NM.jpg | NEO1-56-EN-NRM-NM | SM4-56-PT-NRM-NM | 59% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo pt) |
| ds_en/NEO3-1-EN-NRM-NM.jpg | NEO3-1-EN-NRM-NM | ME04-090-PT-NRM-NM | 62% | AUTO_APPROVED | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo pt) |
| ds_en/NEO3-34-EN-NRM-NM.jpg | NEO3-34-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: sigla da coleção errada: sem candidata no catálogo (lido 34/64, sigla EAK) |
| ds_en/NEO3-66-EN-NRM-NM.jpg | NEO3-66-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_en/SWSH12.5-001-EN-NRM-NM.jpg | SWSH12.5-001-EN-NRM-NM | SWSH12.5-001-PT-NRM-NM | 79% | AUTO_APPROVED | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: carta certa, idioma errado (catálogo pt) |
| ds_en/SWSH12.5-081-EN-NRM-NM.jpg | SWSH12.5-081-EN-NRM-NM | SWSH12.5-081-PT-NRM-NM | 78% | AUTO_APPROVED | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: carta certa, idioma errado (catálogo pt) |
| ds_en/SWSH12.5-160-EN-NRM-NM.jpg | SWSH12.5-160-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_en/XY0-1-EN-NRM-NM.jpg | XY0-1-EN-NRM-NM | XY0-1-PT-NRM-NM | 66% | AUTO_APPROVED | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: carta certa, idioma errado (catálogo pt) |
| ds_en/XY0-20-EN-NRM-NM.jpg | XY0-20-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_en/XY0-39-EN-NRM-NM.jpg | XY0-39-EN-NRM-NM | XY0-39-PT-NRM-NM | 85% | AUTO_APPROVED | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: carta certa, idioma errado (catálogo pt) |
| ds_ja/S9A-047-JA-NRM-NM.jpg | S9A-047-JA-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_ja/SV1S-055-JA-NRM-NM.jpg | SV1S-055-JA-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_ja/SV4M-095-JA-NRM-NM.jpg | SV4M-095-JA-NRM-NM | NEO1-094-JA-NRM-NM | 49% | NEEDS_REVIEW | OCR: número errado: OCR leu número errado (lido null/null) |
| ds_ja/SV6-133-JA-NRM-NM.jpg | SV6-133-JA-NRM-NM | — | 0% | UNIDENTIFIED | OCR: sigla da coleção errada: sem candidata no catálogo (lido 433/101, sigla HSV6) |
| ds_pt/SM10-118-PT-NRM-NM.jpg | SM10-118-PT-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_pt/SM10-234-PT-NRM-NM.jpg | SM10-234-PT-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_pt/SM12-1-PT-NRM-NM.jpg | SM12-1-PT-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_pt/SM12-136-PT-NRM-NM.jpg | SM12-136-PT-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| ds_pt/SV10.5W-087-PT-NRM-NM.jpg | SV10.5W-087-PT-NRM-NM | PW-B4D641BC176454E9AB15CE244E8 | 45% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo zh-tw) |
| git_en/G1-33-EN-NRM-NM.png | G1-33-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| git_en/G1-54-EN-NRM-NM.png | G1-54-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| git_en/G1-RC29-EN-NRM-NM.png | G1-RC29-EN-NRM-NM | BW1-115-PT-NRM-NM | 52% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo pt) |
| git_en/POP4-1-EN-NRM-NM.png | POP4-1-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| git_en/POP4-17-EN-NRM-NM.png | POP4-17-EN-NRM-NM | SM3.5-17-PT-NRM-NM | 60% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo pt) |
| git_en/POP4-9-EN-NRM-NM.png | POP4-9-EN-NRM-NM | SM3.5-19-PT-NRM-NM | 60% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo pt) |
| git_en/SM12-155-EN-NRM-NM.png | SM12-155-EN-NRM-NM | SM12-155-PT-NRM-NM | 85% | AUTO_APPROVED | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: carta certa, idioma errado (catálogo pt) |
| git_en/SM12-223-EN-NRM-NM.png | SM12-223-EN-NRM-NM | — | 0% | UNIDENTIFIED | OCR: rodapé não lido: rodapé não lido (recorte/OCR) |
| git_en/SM12-83-EN-NRM-NM.png | SM12-83-EN-NRM-NM | SM12-83-PT-NRM-NM | 85% | AUTO_APPROVED | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: carta certa, idioma errado (catálogo pt) |
| git_en/SM5-121-EN-NRM-NM.png | SM5-121-EN-NRM-NM | SM5-121-PT-NRM-NM | 71% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: carta certa, idioma errado (catálogo pt) |
| git_en/SM5-5-EN-NRM-NM.png | SM5-5-EN-NRM-NM | SM5-5-PT-NRM-NM | 85% | AUTO_APPROVED | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: carta certa, idioma errado (catálogo pt) |
| git_en/SM5-90-EN-NRM-NM.png | SM5-90-EN-NRM-NM | PW-C8F44574EF4FE51B7DAFAF7F64A | 57% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo zh-tw) |
| git_en/SM9-15-EN-NRM-NM.png | SM9-15-EN-NRM-NM | SM9-15-PT-NRM-NM | 84% | AUTO_APPROVED | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: carta certa, idioma errado (catálogo pt) |
| git_en/SM9-155-EN-NRM-NM.png | SM9-155-EN-NRM-NM | SM9-155-PT-NRM-NM | 72% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: carta certa, idioma errado (catálogo pt) |
| git_en/SM9-99-EN-NRM-NM.png | SM9-99-EN-NRM-NM | SV6-099-JA-NRM-NM | 60% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo ja) |
| git_ja/SM11B-005-JA-NRM-NM.png | SM11B-005-JA-NRM-NM | SM8B-011-JA-NRM-NM | 70% | AUTO_APPROVED | OCR: número errado: OCR leu número errado (lido 11/null) |
| git_ja/SM4A-020-JA-NRM-NM.png | SM4A-020-JA-NRM-NM | SM5P-020-JA-NRM-NM | 57% | NEEDS_REVIEW | OCR: sigla da coleção errada: coleção/sigla errada (sigla lida null, SM5P-020) |
| git_ja/SM5M-034-JA-NRM-NM.png | SM5M-034-JA-NRM-NM | SM5S-034-JA-NRM-NM | 45% | NEEDS_REVIEW | OCR: sigla da coleção errada: coleção/sigla errada (sigla lida SMS, SM5S-034) |
| git_pt/TK-XY-SY-16-PT-NRM-NM.png | TK-XY-SY-16-PT-NRM-NM | M3-016-JA-NRM-NM | 56% | NEEDS_REVIEW | Idioma: carta EN sem código de idioma cai no catálogo PT/JA: idioma/catálogo errado (catálogo ja) |
| git_pt/TK-XY-SY-24-PT-NRM-NM.png | TK-XY-SY-24-PT-NRM-NM | 30TH-C-024-PT-NRM-NM | 57% | NEEDS_REVIEW | OCR: sigla da coleção errada: coleção/sigla errada (sigla lida null, 30TH-C-024) |
| git_pt/TK-XY-SY-8-PT-NRM-NM.png | TK-XY-SY-8-PT-NRM-NM | 30TH-C-008-PT-NRM-NM | 57% | NEEDS_REVIEW | OCR: sigla da coleção errada: coleção/sigla errada (sigla lida null, 30TH-C-008) |
| git_zh-tw/SDL-006-ZH-NRM-NM.png | SDL-006-ZH-NRM-NM | PW-78BCB07548738D5C951F8872880 | 45% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida DLE, PW-78BCB07548738D5C951F8872880575C23DFB53045642211E12610B0B30A1BEEB) |
| git_zh-tw/SDL-012-ZH-NRM-NM.png | SDL-012-ZH-NRM-NM | PW-B9D843223ED69FF6245BB62E415 | 54% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida DLE, PW-B9D843223ED69FF6245BB62E415FB9D08EDB1EEA19E43767546E18BA7D70AA6E) |
| git_zh-tw/SDL-018-ZH-NRM-NM.png | SDL-018-ZH-NRM-NM | PW-BE3C397B1F01DFD0C670C62A418 | 54% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida OLE, PW-BE3C397B1F01DFD0C670C62A4187760BA0C53B8054D4EA59DBF330FA8703D3F7) |
| git_zh-tw/SDM-007-ZH-NRM-NM.png | SDM-007-ZH-NRM-NM | PW-4CB174678F9E983F860D10745C9 | 45% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida DME, PW-4CB174678F9E983F860D10745C9F7F2D3C8171E5C1F0C6710C3BDD038F105C68) |
| git_zh-tw/SDM-013-ZH-NRM-NM.png | SDM-013-ZH-NRM-NM | PW-2769CB9FEF2AEDD2F95B6EDB816 | 54% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida OME, PW-2769CB9FEF2AEDD2F95B6EDB81661F5A34F672A0FD4CD56E8C0695B9F6866098) |
| git_zh-tw/SDM-017-ZH-NRM-NM.png | SDM-017-ZH-NRM-NM | PW-56A68FE89E056210901514C4B33 | 54% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida DME, PW-56A68FE89E056210901514C4B3361284BAC71D5DCC2DF67D149441E560249376) |
| git_zh-tw/SDP-002-ZH-NRM-NM.png | SDP-002-ZH-NRM-NM | PW-75F32A74A4AA1FFC41CE60D847D | 100% | AUTO_APPROVED | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida SDP, PW-75F32A74A4AA1FFC41CE60D847D65FC379BEA9B780D999C31053734BE472A239) |
| git_zh-tw/SDP-014-ZH-NRM-NM.png | SDP-014-ZH-NRM-NM | PW-B9F8702BAE1917901918604FF2B | 54% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida OPE, PW-B9F8702BAE1917901918604FF2BBCF74161FCAA92506500C1D453F8CCD214D04) |
| git_zh-tw/SDP-018-ZH-NRM-NM.png | SDP-018-ZH-NRM-NM | PW-DED0FDC6FC885E9926893C26D7C | 54% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida DPE, PW-DED0FDC6FC885E9926893C26D7C4F54E48178E30C4446368EE3BF48B612DED53) |
| git_zh-tw/SV7-035-ZH-NRM-NM.png | SV7-035-ZH-NRM-NM | PW-1B18359A889930DD26D45BD56B0 | 57% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida null, PW-1B18359A889930DD26D45BD56B09A4F71B2A560051369B6EF37C17B4EC5F8136) |
| git_zh-tw/SV7-071-ZH-NRM-NM.png | SV7-071-ZH-NRM-NM | PW-C3195F66EC5DEF4EE9A2F55FB8B | 57% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida null, PW-C3195F66EC5DEF4EE9A2F55FB8B0077A61684CCE1F6C297D76585D3C548E0B82) |
| git_zh-tw/SV7-104-ZH-NRM-NM.png | SV7-104-ZH-NRM-NM | — | 0% | UNIDENTIFIED | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): rodapé não lido (recorte/OCR) |
| git_zh-tw/SV9A-023-ZH-NRM-NM.png | SV9A-023-ZH-NRM-NM | PW-D0262B93B3089C0939DE4B4B212 | 57% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida null, PW-D0262B93B3089C0939DE4B4B212323CF1ED6F753965DAF28A80F69ED1A7F5EF1) |
| git_zh-tw/SV9A-040-ZH-NRM-NM.png | SV9A-040-ZH-NRM-NM | PW-C818C2455858D685E2F8FFAFC54 | 57% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida null, PW-C818C2455858D685E2F8FFAFC54562ED3D121D6B567DFB8EA7A55667B41C538E) |
| git_zh-tw/SV9A-092-ZH-NRM-NM.png | SV9A-092-ZH-NRM-NM | PW-1245A87F71188902FD726CCC19D | 57% | NEEDS_REVIEW | Catálogo: coleção de Taiwan ausente no catálogo chinês (PokéWallet): coleção/sigla errada (sigla lida null, PW-1245A87F71188902FD726CCC19DF09BCC76A0868D3DA27151C4C63353B1A5262) |


### Próximos passos (fora do escopo de visão desta rodada)
1. **Idioma EN × PT** (15 erros + 11 "carta certa, idioma errado"): carta sem código de idioma no rodapé cai no catálogo
   padrão PT. Detectar inglês pelo texto (Weakness/Resistance/Retreat × Fraqueza/Resistência/Recuo).
2. **Catálogo ZH**: as coleções de Taiwan (SV7, SV9a, SDL...) da TCGdex não estão no catálogo chinês da PokéWallet.
   Oferecer a TCGdex `zh-tw` como fonte, ou as duas.
3. **Rodapé de cartas antigas** (Neo, Gym, Base, POP): sem `NNN/NNN` legível; depende de nome + desempate visual.
4. **Sigla japonesa pequena** (M1L/M1S lidas `OMI`, `DMI`): agora relidas, mas 5 ainda erram.
5. Medir o tempo no S24 (o emulador x86 não tem aceleração do ML Kit).

## Reproduzir
```powershell
cd tools\device-eval
python ground_truth.py
python evaluate.py data\after2_logcat.txt depois2
python proto\crop_proto.py "data\user_jp\*.jpg"
python proto\roi_proto.py "data\user_jp\*.jpg"
```
