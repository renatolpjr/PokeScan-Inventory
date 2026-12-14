# Avaliação no emulador — Fase 3 (baseline, antes das melhorias)

Data: 10/12/2026. App: `main` (80ec809), build debug x86_64, emulador `sdk_gphone64_x86_64` (Android 17) limpo,
catálogos PT/EN/JA/ZH sincronizados pelo próprio app. Nenhum mock: cada foto passou pelo fluxo real
(pasta escolhida no seletor do sistema → fila do `BatchScanWorker` → recorte OpenCV → OCR ML Kit → catálogo → score).

**Regra do gabarito:** o app nunca lê o nome do arquivo para identificar a carta (o nome só aparece no
log de diagnóstico e serve ao script de avaliação para achar o gabarito). Conferido no código: nomes de
arquivo só são usados para a extensão e para renomear a foto pelo SKU *depois* do reconhecimento.

## Conjunto de imagens (305)

| Origem | Fotos | Como foi obtido |
|---|---|---|
| Galeria do usuário (JA) | 173 | Fotos reais 4000×3000 em `Download/Fotos cartas jp` (carta com sleeve, deitada, fundo branco) |
| Dataset A (API) EN/PT/JA | 72 | API TCGdex, 8 coleções sorteadas por idioma, 1ª / do meio / última carta (`fetch_dataset.py`) |
| Dataset B (git) EN/PT/JA/ZH | 60 | Clone de `tcgdex/cards-database`, 5 coleções por idioma, 1 carta sorteada por terço, CDN `high.png` → `high.webp`, 300 ms entre downloads, 404 resorteia no mesmo terço (`build_dataset_git.py`) |

Os datasets A e B são imagens de catálogo (scans limpos), não fotos: medem identificação/OCR, não recorte.
Gabarito: `tools/device-eval/data/test_ground_truth.csv` (arquivo → SKU, SHA-256). Correção conferida na foto:
`E5-088-JA` tem impresso **M5 088/081** (`gabarito_correcoes.csv`).

## Resultado

"Carta certa" = coleção + número corretos (o idioma pode estar errado). "SKU exato" = também o idioma.
Tempo = soma das etapas do motor no emulador x86 (sem aceleração de ML Kit; no S24 é bem menor).

| Grupo | Fotos | Carta certa (coleção+nº) | SKU exato (com idioma) | Correta E aprovada auto | Aprovadas erradas | Não identificadas | Tempo médio/foto (motor) |
|---|---|---|---|---|---|---|---|
| GERAL | 305 | 225 (73.8%) | 214 (70.2%) | 164 (53.8%) | 4 | 27 | 5.4 s |
| Dataset A (API) EN | 24 | 6 (25.0%) | 1 (4.2%) | 1 (4.2%) | 2 | 9 | 6.3 s |
| Dataset A (API) JA | 24 | 21 (87.5%) | 21 (87.5%) | 20 (83.3%) | 0 | 2 | 6.3 s |
| Dataset A (API) PT | 24 | 19 (79.2%) | 19 (79.2%) | 14 (58.3%) | 0 | 3 | 5.9 s |
| Dataset B (git) EN | 15 | 6 (40.0%) | 0 (0.0%) | 0 (0.0%) | 0 | 4 | 6.8 s |
| Dataset B (git) JA | 15 | 11 (73.3%) | 11 (73.3%) | 9 (60.0%) | 1 | 0 | 5.3 s |
| Dataset B (git) PT | 15 | 11 (73.3%) | 11 (73.3%) | 10 (66.7%) | 0 | 0 | 4.8 s |
| Dataset B (git) ZH | 15 | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 1 | 1 | 3.9 s |
| Galeria do usuário (JA) | 173 | 151 (87.3%) | 151 (87.3%) | 110 (63.6%) | 0 | 8 | 5.2 s |


Outros números: 52 fotos com a carta certa ficaram em **revisão** (confiança abaixo do limite); 4 aprovações automáticas
com a carta errada (1 ZH, 1 JA `SM11B-005` lido `11/—`, 2 EN antigas sem rodapé).
Tempo médio 5,4 s (mediana 4,7 s): OCR 3,3 s, releitura do rodapé 1,5 s (quando roda), recorte 0,45 s, desempate visual 0,75 s.

## Diagnóstico técnico

| Onde falhou | Galeria (173) | Datasets (132) | Observação |
|---|---|---|---|
| Recorte da carta | — | — | O quadrilátero (Canny + approxPolyDP) só foi achado em **5 de 305** fotos (1,6%). 84% usaram o retângulo mínimo e 14% o crop central; o erro no crop central é 35% contra 25% no retângulo mínimo |
| OCR leu o número errado | 8 | 2 | Rodapé pequeno: `074/063` → `7/063`, `115` → `5`, `196` → `96`, `114` → `119` |
| OCR leu a sigla errada | 7 | 6 | `M1L/M1S` lidos `OMI`/`DMI`/`O1S` → coleção com o mesmo total (SV9a 063); `SM5M` → `SMS` (SM5S) |
| Rodapé não lido | 7 | 17 | Linha do rodapé não sai do OCR da carta inteira; cartas EN antigas (Neo, Gym, Base) não têm `NNN/NNN` legível em escala reduzida |
| Idioma/catálogo errado | 0 | 18 | Carta EN sem código de idioma no rodapé cai no catálogo **PT** (mesmo id na TCGdex): carta certa, SKU com `PT` |
| Catálogo | 0 | 15 | As 5 coleções ZH (SDL, SDM, SDP, SV7, SV9a de Taiwan) não existem no catálogo chinês padrão (PokéWallet, coleções `CS…` da China) |

Leitura: na galeria do usuário o erro é quase todo **OCR do rodapé pequeno** (número/sigla) — exatamente o alvo da Fase 4
(recorte melhor, nitidez, ampliação e OCR por ROI). Nos datasets pesam também duas causas que **não são de imagem**
(idioma EN×PT e catálogo ZH); ficam fora da Fase 4 para o antes/depois medir só o pipeline de visão, e estão listadas como próximos passos.

## Tabela de erros (SKU retornado ≠ esperado)

| Imagem | SKU esperado | SKU retornado | Confiança | Status | Causa provável |
|---|---|---|---|---|---|
| user_jp/M1L-071-JA-NRM-NM.jpg | M1L-071-JA-NRM-NM | SV9A-011-JA-NRM-NM | 57% | NEEDS_REVIEW | coleção/sigla errada (sigla lida OMI, SV9A-011) |
| user_jp/M1L-073-JA-NRM-NM.jpg | M1L-073-JA-NRM-NM | M1L-078-JA-NRM-NM | 54% | NEEDS_REVIEW | OCR leu número errado (lido 078/063) |
| user_jp/M1L-074-JA-NRM-NM.jpg | M1L-074-JA-NRM-NM | SV9A-014-JA-NRM-NM | 54% | NEEDS_REVIEW | coleção/sigla errada (sigla lida OMI, SV9A-014) |
| user_jp/M1S-064-JA-NRM-NM.jpg | M1S-064-JA-NRM-NM | SV9A-006-JA-NRM-NM | 58% | NEEDS_REVIEW | OCR leu número errado (lido 06/063) |
| user_jp/M1S-067-JA-NRM-NM.jpg | M1S-067-JA-NRM-NM | — | 0% | UNIDENTIFIED | sem candidata no catálogo (lido 067/069, sigla O1S) |
| user_jp/M1S-068-JA-NRM-NM.jpg | M1S-068-JA-NRM-NM | SV9A-069-JA-NRM-NM | 59% | NEEDS_REVIEW | coleção/sigla errada (sigla lida DMI, SV9A-069) |
| user_jp/M1S-072-JA-NRM-NM.jpg | M1S-072-JA-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) [crop central] |
| user_jp/M1S-073-JA-NRM-NM.jpg | M1S-073-JA-NRM-NM | SV9A-073-JA-NRM-NM | 61% | NEEDS_REVIEW | coleção/sigla errada (sigla lida OMI, SV9A-073) |
| user_jp/M1S-074-JA-NRM-NM.jpg | M1S-074-JA-NRM-NM | SV9A-017-JA-NRM-NM | 64% | NEEDS_REVIEW | OCR leu número errado (lido 7/063) |
| user_jp/M4-091-JA-NRM-NM.jpg | M4-091-JA-NRM-NM | SV9A-009-JA-NRM-NM | 60% | NEEDS_REVIEW | OCR leu número errado (lido 09/083) |
| user_jp/S12A-188-JA-NRM-NM.jpg | S12A-188-JA-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| user_jp/S12A-196-JA-NRM-NM.jpg | S12A-196-JA-NRM-NM | S12A-095-JA-NRM-NM | 65% | NEEDS_REVIEW | OCR leu número errado (lido 96/172) |
| user_jp/SV2P-081-JA-NRM-NM.jpg | SV2P-081-JA-NRM-NM | S6K-081-JA-NRM-NM | 66% | NEEDS_REVIEW | coleção/sigla errada (sigla lida null, S6K-081) |
| user_jp/SV4M-071-JA-NRM-NM.jpg | SV4M-071-JA-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| user_jp/SV5M-081-JA-NRM-NM.jpg | SV5M-081-JA-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| user_jp/SV7-104-JA-NRM-NM.jpg | SV7-104-JA-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) [crop central] |
| user_jp/SV7-108-JA-NRM-NM.jpg | SV7-108-JA-NRM-NM | SV7-103-JA-NRM-NM | 80% | NEEDS_REVIEW | coleção/sigla errada (sigla lida SV7, SV7-103) |
| user_jp/SV8-107-JA-NRM-NM.jpg | SV8-107-JA-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| user_jp/SV8-114-JA-NRM-NM.jpg | SV8-114-JA-NRM-NM | SV8-119-JA-NRM-NM | 54% | NEEDS_REVIEW | OCR leu número errado (lido 119/106) |
| user_jp/SV8-115-JA-NRM-NM.jpg | SV8-115-JA-NRM-NM | SV8-005-JA-NRM-NM | 60% | NEEDS_REVIEW | OCR leu número errado (lido 5/106) |
| user_jp/SV9-101-JA-NRM-NM.jpg | SV9-101-JA-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| user_jp/SV9-103-JA-NRM-NM.jpg | SV9-103-JA-NRM-NM | S8-003-JA-NRM-NM | 66% | NEEDS_REVIEW | OCR leu número errado (lido 03/100) |
| ds_en/BASE5-1-EN-NRM-NM.jpg | BASE5-1-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| ds_en/BASE5-42-EN-NRM-NM.jpg | BASE5-42-EN-NRM-NM | SV04-042-PT-NRM-NM | 60% | NEEDS_REVIEW | idioma/catálogo errado (catálogo pt) |
| ds_en/BASE5-83-EN-NRM-NM.jpg | BASE5-83-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| ds_en/EX12-1-EN-NRM-NM.jpg | EX12-1-EN-NRM-NM | SWSH2-11-PT-NRM-NM | 60% | NEEDS_REVIEW | idioma/catálogo errado (catálogo pt) |
| ds_en/EX12-47-EN-NRM-NM.jpg | EX12-47-EN-NRM-NM | SWSH2-41-PT-NRM-NM | 60% | NEEDS_REVIEW | idioma/catálogo errado (catálogo pt) |
| ds_en/EX12-93-EN-NRM-NM.jpg | EX12-93-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| ds_en/GYM1-1-EN-NRM-NM.jpg | GYM1-1-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) [crop central] |
| ds_en/GYM1-132-EN-NRM-NM.jpg | GYM1-132-EN-NRM-NM | ME01-032-PT-NRM-NM | 58% | NEEDS_REVIEW | idioma/catálogo errado (catálogo pt) |
| ds_en/GYM1-67-EN-NRM-NM.jpg | GYM1-67-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| ds_en/ME03-001-EN-NRM-NM.jpg | ME03-001-EN-NRM-NM | ME03-001-PT-NRM-NM | 96% | AUTO_APPROVED | carta certa, idioma errado (catálogo pt) |
| ds_en/ME03-063-EN-NRM-NM.jpg | ME03-063-EN-NRM-NM | PW-2790145C51C94D596FA37EDCC9E | 57% | NEEDS_REVIEW | idioma/catálogo errado (catálogo zh-tw) |
| ds_en/NEO1-1-EN-NRM-NM.jpg | NEO1-1-EN-NRM-NM | ME04-090-PT-NRM-NM | 65% | AUTO_APPROVED | idioma/catálogo errado (catálogo pt) |
| ds_en/NEO1-111-EN-NRM-NM.jpg | NEO1-111-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| ds_en/NEO1-56-EN-NRM-NM.jpg | NEO1-56-EN-NRM-NM | SM4-56-PT-NRM-NM | 59% | NEEDS_REVIEW | idioma/catálogo errado (catálogo pt) |
| ds_en/NEO3-1-EN-NRM-NM.jpg | NEO3-1-EN-NRM-NM | ME04-090-PT-NRM-NM | 62% | AUTO_APPROVED | idioma/catálogo errado (catálogo pt) |
| ds_en/NEO3-34-EN-NRM-NM.jpg | NEO3-34-EN-NRM-NM | — | 0% | UNIDENTIFIED | sem candidata no catálogo (lido 34/64, sigla EAK) |
| ds_en/NEO3-66-EN-NRM-NM.jpg | NEO3-66-EN-NRM-NM | ME05-066-PT-NRM-NM | 60% | NEEDS_REVIEW | idioma/catálogo errado (catálogo pt) |
| ds_en/SWSH12.5-001-EN-NRM-NM.jpg | SWSH12.5-001-EN-NRM-NM | SWSH12.5-001-PT-NRM-NM | 79% | AUTO_APPROVED | carta certa, idioma errado (catálogo pt) |
| ds_en/SWSH12.5-081-EN-NRM-NM.jpg | SWSH12.5-081-EN-NRM-NM | SWSH12.5-081-PT-NRM-NM | 78% | AUTO_APPROVED | carta certa, idioma errado (catálogo pt) |
| ds_en/SWSH12.5-160-EN-NRM-NM.jpg | SWSH12.5-160-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| ds_en/XY0-1-EN-NRM-NM.jpg | XY0-1-EN-NRM-NM | XY0-1-PT-NRM-NM | 88% | AUTO_APPROVED | carta certa, idioma errado (catálogo pt) |
| ds_en/XY0-20-EN-NRM-NM.jpg | XY0-20-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| ds_en/XY0-39-EN-NRM-NM.jpg | XY0-39-EN-NRM-NM | XY0-39-PT-NRM-NM | 85% | AUTO_APPROVED | carta certa, idioma errado (catálogo pt) |
| ds_ja/S9A-047-JA-NRM-NM.jpg | S9A-047-JA-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) [crop central] |
| ds_ja/SV1S-055-JA-NRM-NM.jpg | SV1S-055-JA-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| ds_ja/SV4M-095-JA-NRM-NM.jpg | SV4M-095-JA-NRM-NM | NEO1-094-JA-NRM-NM | 49% | NEEDS_REVIEW | OCR leu número errado (lido null/null) |
| ds_pt/SM10-234-PT-NRM-NM.jpg | SM10-234-PT-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| ds_pt/SM12-1-PT-NRM-NM.jpg | SM12-1-PT-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| ds_pt/SM12-136-PT-NRM-NM.jpg | SM12-136-PT-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| ds_pt/SV06-226-PT-NRM-NM.jpg | SV06-226-PT-NRM-NM | PW-B65351E9C084AC79D133409883D | 51% | NEEDS_REVIEW | idioma/catálogo errado (catálogo zh-tw) |
| ds_pt/SV10.5W-087-PT-NRM-NM.jpg | SV10.5W-087-PT-NRM-NM | PW-6DE3A7C3D45D9BBA9817E3AF2FB | 56% | NEEDS_REVIEW | idioma/catálogo errado (catálogo zh-tw) |
| git_en/G1-33-EN-NRM-NM.png | G1-33-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| git_en/G1-54-EN-NRM-NM.png | G1-54-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| git_en/G1-RC29-EN-NRM-NM.png | G1-RC29-EN-NRM-NM | BW1-115-PT-NRM-NM | 52% | NEEDS_REVIEW | idioma/catálogo errado (catálogo pt) |
| git_en/POP4-1-EN-NRM-NM.png | POP4-1-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| git_en/POP4-17-EN-NRM-NM.png | POP4-17-EN-NRM-NM | SM3.5-17-PT-NRM-NM | 60% | NEEDS_REVIEW | idioma/catálogo errado (catálogo pt) |
| git_en/POP4-9-EN-NRM-NM.png | POP4-9-EN-NRM-NM | SM3.5-19-PT-NRM-NM | 60% | NEEDS_REVIEW | idioma/catálogo errado (catálogo pt) |
| git_en/SM12-155-EN-NRM-NM.png | SM12-155-EN-NRM-NM | SM12-155-PT-NRM-NM | 85% | AUTO_APPROVED | carta certa, idioma errado (catálogo pt) |
| git_en/SM12-223-EN-NRM-NM.png | SM12-223-EN-NRM-NM | — | 0% | UNIDENTIFIED | rodapé não lido (recorte/OCR) |
| git_en/SM12-83-EN-NRM-NM.png | SM12-83-EN-NRM-NM | SM12-83-PT-NRM-NM | 86% | AUTO_APPROVED | carta certa, idioma errado (catálogo pt) |
| git_en/SM5-121-EN-NRM-NM.png | SM5-121-EN-NRM-NM | SM5-121-PT-NRM-NM | 71% | NEEDS_REVIEW | carta certa, idioma errado (catálogo pt) |
| git_en/SM5-5-EN-NRM-NM.png | SM5-5-EN-NRM-NM | SM5-5-PT-NRM-NM | 85% | AUTO_APPROVED | carta certa, idioma errado (catálogo pt) |
| git_en/SM5-90-EN-NRM-NM.png | SM5-90-EN-NRM-NM | PW-C8F44574EF4FE51B7DAFAF7F64A | 57% | NEEDS_REVIEW | idioma/catálogo errado (catálogo zh-tw) |
| git_en/SM9-15-EN-NRM-NM.png | SM9-15-EN-NRM-NM | SM9-15-PT-NRM-NM | 86% | AUTO_APPROVED | carta certa, idioma errado (catálogo pt) |
| git_en/SM9-155-EN-NRM-NM.png | SM9-155-EN-NRM-NM | SM9-155-PT-NRM-NM | 72% | NEEDS_REVIEW | carta certa, idioma errado (catálogo pt) |
| git_en/SM9-99-EN-NRM-NM.png | SM9-99-EN-NRM-NM | SV6-099-JA-NRM-NM | 60% | NEEDS_REVIEW | idioma/catálogo errado (catálogo ja) |
| git_ja/SM11B-005-JA-NRM-NM.png | SM11B-005-JA-NRM-NM | SM8B-011-JA-NRM-NM | 70% | AUTO_APPROVED | OCR leu número errado (lido 11/null) |
| git_ja/SM4A-020-JA-NRM-NM.png | SM4A-020-JA-NRM-NM | SM5P-020-JA-NRM-NM | 57% | NEEDS_REVIEW | coleção/sigla errada (sigla lida null, SM5P-020) |
| git_ja/SM5M-034-JA-NRM-NM.png | SM5M-034-JA-NRM-NM | SM5S-034-JA-NRM-NM | 45% | NEEDS_REVIEW | coleção/sigla errada (sigla lida SMS, SM5S-034) |
| git_ja/SM5M-059-JA-NRM-NM.png | SM5M-059-JA-NRM-NM | SM5S-059-JA-NRM-NM | 45% | NEEDS_REVIEW | coleção/sigla errada (sigla lida SMS, SM5S-059) |
| git_pt/SM3.5-15-PT-NRM-NM.png | SM3.5-15-PT-NRM-NM | PW-135373A3A5F8D0140A95C6086FB | 57% | NEEDS_REVIEW | idioma/catálogo errado (catálogo zh-tw) |
| git_pt/TK-XY-SY-16-PT-NRM-NM.png | TK-XY-SY-16-PT-NRM-NM | M3-016-JA-NRM-NM | 56% | NEEDS_REVIEW | idioma/catálogo errado (catálogo ja) |
| git_pt/TK-XY-SY-24-PT-NRM-NM.png | TK-XY-SY-24-PT-NRM-NM | 30TH-C-024-PT-NRM-NM | 57% | NEEDS_REVIEW | coleção/sigla errada (sigla lida null, 30TH-C-024) |
| git_pt/TK-XY-SY-8-PT-NRM-NM.png | TK-XY-SY-8-PT-NRM-NM | 30TH-C-008-PT-NRM-NM | 57% | NEEDS_REVIEW | coleção/sigla errada (sigla lida null, 30TH-C-008) |
| git_zh-tw/SDL-006-ZH-NRM-NM.png | SDL-006-ZH-NRM-NM | PW-78BCB07548738D5C951F8872880 | 45% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida OLE, PW-78BCB07548738D5C951F8872880575C23DFB53045642211E12610B0B30A1BEEB) |
| git_zh-tw/SDL-012-ZH-NRM-NM.png | SDL-012-ZH-NRM-NM | PW-B9D843223ED69FF6245BB62E415 | 54% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida DLE, PW-B9D843223ED69FF6245BB62E415FB9D08EDB1EEA19E43767546E18BA7D70AA6E) |
| git_zh-tw/SDL-018-ZH-NRM-NM.png | SDL-018-ZH-NRM-NM | PW-65AC7C88FF2E8882184C3C58589 | 100% | AUTO_APPROVED | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida SDL, PW-65AC7C88FF2E8882184C3C5858994D0E681356031C71C12ABC5E73C7F8250317) |
| git_zh-tw/SDM-007-ZH-NRM-NM.png | SDM-007-ZH-NRM-NM | PW-4CB174678F9E983F860D10745C9 | 45% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida ONF, PW-4CB174678F9E983F860D10745C9F7F2D3C8171E5C1F0C6710C3BDD038F105C68) |
| git_zh-tw/SDM-013-ZH-NRM-NM.png | SDM-013-ZH-NRM-NM | PW-2769CB9FEF2AEDD2F95B6EDB816 | 54% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida OMF, PW-2769CB9FEF2AEDD2F95B6EDB81661F5A34F672A0FD4CD56E8C0695B9F6866098) |
| git_zh-tw/SDM-017-ZH-NRM-NM.png | SDM-017-ZH-NRM-NM | PW-14D918A2CCEFDA67295B0990BE0 | 54% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); OCR leu número errado (lido 01/022) |
| git_zh-tw/SDP-002-ZH-NRM-NM.png | SDP-002-ZH-NRM-NM | PW-4F78B36D5BDF85E5197E867F0FC | 45% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida DPF0, PW-4F78B36D5BDF85E5197E867F0FC5AF506386FB434A88EB33520AE715054AB6CE) |
| git_zh-tw/SDP-014-ZH-NRM-NM.png | SDP-014-ZH-NRM-NM | PW-B9F8702BAE1917901918604FF2B | 54% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida OPE, PW-B9F8702BAE1917901918604FF2BBCF74161FCAA92506500C1D453F8CCD214D04) |
| git_zh-tw/SDP-018-ZH-NRM-NM.png | SDP-018-ZH-NRM-NM | PW-DED0FDC6FC885E9926893C26D7C | 54% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida DPE, PW-DED0FDC6FC885E9926893C26D7C4F54E48178E30C4446368EE3BF48B612DED53) |
| git_zh-tw/SV7-035-ZH-NRM-NM.png | SV7-035-ZH-NRM-NM | PW-1B18359A889930DD26D45BD56B0 | 57% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida null, PW-1B18359A889930DD26D45BD56B09A4F71B2A560051369B6EF37C17B4EC5F8136) |
| git_zh-tw/SV7-071-ZH-NRM-NM.png | SV7-071-ZH-NRM-NM | PW-C3195F66EC5DEF4EE9A2F55FB8B | 57% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida null, PW-C3195F66EC5DEF4EE9A2F55FB8B0077A61684CCE1F6C297D76585D3C548E0B82) |
| git_zh-tw/SV7-104-ZH-NRM-NM.png | SV7-104-ZH-NRM-NM | — | 0% | UNIDENTIFIED | coleção de Taiwan ausente no catálogo chinês (PokéWallet); rodapé não lido (recorte/OCR) |
| git_zh-tw/SV9A-023-ZH-NRM-NM.png | SV9A-023-ZH-NRM-NM | PW-D0262B93B3089C0939DE4B4B212 | 57% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida null, PW-D0262B93B3089C0939DE4B4B212323CF1ED6F753965DAF28A80F69ED1A7F5EF1) |
| git_zh-tw/SV9A-040-ZH-NRM-NM.png | SV9A-040-ZH-NRM-NM | PW-C818C2455858D685E2F8FFAFC54 | 57% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida null, PW-C818C2455858D685E2F8FFAFC54562ED3D121D6B567DFB8EA7A55667B41C538E) |
| git_zh-tw/SV9A-092-ZH-NRM-NM.png | SV9A-092-ZH-NRM-NM | PW-1245A87F71188902FD726CCC19D | 57% | NEEDS_REVIEW | coleção de Taiwan ausente no catálogo chinês (PokéWallet); coleção/sigla errada (sigla lida null, PW-1245A87F71188902FD726CCC19DF09BCC76A0868D3DA27151C4C63353B1A5262) |

## Reproduzir

```powershell
cd tools\device-eval
python ground_truth.py
python evaluate.py data\baseline_logcat.txt,data\baseline2_logcat.txt baseline
```
(fotos, logs e banco ficam em `tools/device-eval/data/`, fora do Git)
