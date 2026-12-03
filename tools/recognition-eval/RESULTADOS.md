# Resultados da validação do reconhecimento

Gerado em 03/12/2026 por `report.py`. Cada carta é uma **foto simulada** (perspectiva, rotação, fundo, luz, desfoque, JPEG) da imagem oficial da TCGdex.

- **app_atual**: o pipeline como está no app.
- **proposta**: siglas oficiais de todas as coleções, "PS" e nomes CJK no OCR, nome sem estágio, busca por nome+número e número/total.
- **Acerto** = id reconhecido igual ao da carta (nome, número e coleção conferem). **Auto-aprovadas erradas** = cartas que o app aceitaria sem revisão com o id errado.

## Resumo por idioma

| Idioma | Coleções | Cartas | Acerto atual | Acerto proposta | Top-3 proposta | Auto-aprovadas (proposta) | Auto-aprovadas erradas |
|---|---|---|---|---|---|---|---|
| Português (TCG físico) | 80 | 240 | 0.0% | **90.8%** | 92.5% | 35 | 0 |
| Inglês | 165 | 495 | 9.5% | **74.1%** | 76.6% | 80 | 0 |
| Japonês | 34 | 102 | 0.0% | **55.9%** | 57.8% | 24 | 0 |
| Chinês tradicional | 75 | 225 | 0.0% | **51.1%** | 53.8% | 9 | 0 |
| Português — TCG Pocket (digital) | 7 | 21 | 0.0% | **47.6%** | 47.6% | 0 | 0 |

## Português (TCG físico) (`pt`)

| Métrica | app_atual | proposta |
|---|---|---|
| Carta correta (id) | 0.0% | 90.8% |
| Nome correto | 0.0% | 91.7% |
| Número correto | 0.0% | 91.7% |
| Coleção correta | 0.0% | 90.8% |
| Carta certa no top-3 | 0.0% | 92.5% |
| OCR: sigla → coleção | 0.4% | 0.8% |
| OCR: número | 86.2% | 94.6% |
| OCR: nome | 0.0% | 27.9% |
| OCR: PS/HP | 19.2% | 51.7% |
| Auto-aprovadas | 0 | 35 |
| Auto-aprovadas erradas | 0 | 0 |
| Não identificadas | 240 | 18 |
| Coleções com 3/3 | 0 | 63 |
| Coleções com 0/3 | 80 | 1 |

Pré-processamento: {'CENTER_CROP': 123, 'OPENCV_WARP': 117}. Origem dos candidatos (proposta): {'NONE': 18, 'NAME_AND_NUMBER': 40, 'NUMBER_AND_TOTAL': 178, 'NAME': 2, 'SET_AND_NUMBER': 2}.

<details><summary>Acerto por coleção (proposta)</summary>

| Coleção | Acertos | Cartas erradas → reconhecido como |
|---|---|---|
| `30th` | 3/3 |  |
| `bw1` | 1/3 | bw1-1→—, bw1-58→— |
| `bw10` | 2/3 | bw10-53→— |
| `bw2` | 3/3 |  |
| `bw3` | 3/3 |  |
| `bw4` | 3/3 |  |
| `bw5` | 3/3 |  |
| `bw6` | 3/3 |  |
| `bw7` | 3/3 |  |
| `bw8` | 3/3 |  |
| `bw9` | 3/3 |  |
| `cel25` | 2/3 | cel25-24→— |
| `det1` | 3/3 |  |
| `me01` | 3/3 |  |
| `me02` | 3/3 |  |
| `me02.5` | 3/3 |  |
| `me03` | 3/3 |  |
| `me04` | 3/3 |  |
| `me05` | 3/3 |  |
| `me06` | 3/3 |  |
| `sm1` | 3/3 |  |
| `sm10` | 3/3 |  |
| `sm11` | 3/3 |  |
| `sm12` | 3/3 |  |
| `sm2` | 3/3 |  |
| `sm3` | 3/3 |  |
| `sm3.5` | 3/3 |  |
| `sm4` | 3/3 |  |
| `sm5` | 3/3 |  |
| `sm6` | 3/3 |  |
| `sm7` | 3/3 |  |
| `sm8` | 2/3 | sm8-1→xy11-1 |
| `sm9` | 2/3 | sm9-196→— |
| `sv01` | 3/3 |  |
| `sv02` | 3/3 |  |
| `sv03` | 3/3 |  |
| `sv03.5` | 3/3 |  |
| `sv04` | 3/3 |  |
| `sv04.5` | 3/3 |  |
| `sv05` | 3/3 |  |
| `sv06` | 3/3 |  |
| `sv06.5` | 3/3 |  |
| `sv07` | 3/3 |  |
| `sv08` | 3/3 |  |
| `sv08.5` | 3/3 |  |
| `sv09` | 3/3 |  |
| `sv10` | 3/3 |  |
| `sv10.5b` | 3/3 |  |
| `sv10.5w` | 3/3 |  |
| `svp` | 0/3 | svp-001→—, svp-086→—, svp-177→— |
| `swsh1` | 3/3 |  |
| `swsh10` | 3/3 |  |
| `swsh10.5` | 3/3 |  |
| `swsh11` | 2/3 | swsh11-001→— |
| `swsh12` | 3/3 |  |
| `swsh12.5` | 3/3 |  |
| `swsh2` | 3/3 |  |
| `swsh3` | 2/3 | swsh3-1→swsh10-001 |
| `swsh3.5` | 3/3 |  |
| `swsh4` | 2/3 | swsh4-1→— |
| `swsh4.5` | 3/3 |  |
| `swsh5` | 3/3 |  |
| `swsh6` | 1/3 | swsh6-1→me04-001, swsh6-117→sv01-117 |
| `swsh7` | 3/3 |  |
| `swsh8` | 3/3 |  |
| `swsh9` | 3/3 |  |
| `swshp` | 1/3 | swshp-SWSH001→—, swshp-SWSH016→— |
| `xy0` | 2/3 | xy0-39→— |
| `xy1` | 3/3 |  |
| `xy10` | 3/3 |  |
| `xy11` | 3/3 |  |
| `xy12` | 2/3 | xy12-96→— |
| `xy2` | 3/3 |  |
| `xy3` | 2/3 | xy3-56→— |
| `xy4` | 2/3 | xy4-62→— |
| `xy5` | 3/3 |  |
| `xy6` | 3/3 |  |
| `xy7` | 2/3 | xy7-51→— |
| `xy8` | 2/3 | xy8-83→— |
| `xy9` | 3/3 |  |

</details>

## Inglês (`en`)

| Métrica | app_atual | proposta |
|---|---|---|
| Carta correta (id) | 9.5% | 74.1% |
| Nome correto | 10.5% | 78.4% |
| Número correto | 10.1% | 75.8% |
| Coleção correta | 9.5% | 74.1% |
| Carta certa no top-3 | 9.9% | 76.6% |
| OCR: sigla → coleção | 0.2% | 0.0% |
| OCR: número | 69.7% | 73.7% |
| OCR: nome | 23.4% | 48.9% |
| OCR: PS/HP | 41.8% | 77.4% |
| Auto-aprovadas | 12 | 80 |
| Auto-aprovadas erradas | 0 | 0 |
| Não identificadas | 437 | 92 |
| Coleções com 3/3 | 5 | 88 |
| Coleções com 0/3 | 137 | 17 |

Pré-processamento: {'OPENCV_WARP': 299, 'CENTER_CROP': 196}. Origem dos candidatos (proposta): {'NUMBER_AND_TOTAL': 223, 'NAME_AND_NUMBER': 125, 'NONE': 92, 'NAME': 48, 'SET': 6, 'SET_AND_NUMBER': 1}.

<details><summary>Acerto por coleção (proposta)</summary>

| Coleção | Acertos | Cartas erradas → reconhecido como |
|---|---|---|
| `30th` | 3/3 |  |
| `A1` | 0/3 | A1-001→base1-44, A1-143→ex12-57, A1-286→— |
| `A1a` | 0/3 | A1a-001→dp6-93, A1a-043→dp2-84, A1a-086→sv03.5-003 |
| `A2` | 0/3 | A2-001→ex5-68, A2-104→—, A2-207→— |
| `A2a` | 0/3 | A2a-001→—, A2a-049→dp2-50, A2a-096→— |
| `A2b` | 0/3 | A2b-001→dp4-93, A2b-056→svp-008, A2b-111→— |
| `A3` | 0/3 | A3-001→base4-74, A3-120→—, A3-239→— |
| `A3a` | 2/3 | A3a-103→— |
| `A3b` | 0/3 | A3b-001→—, A3b-054→—, A3b-107→— |
| `A4` | 0/3 | A4-001→ecard1-122, A4-121→—, A4-241→— |
| `A4a` | 0/3 | A4a-001→base1-61, A4a-053→—, A4a-105→— |
| `B1` | 0/3 | B1-001→base1-30, B1-166→swsh12-121, B1-331→— |
| `B1a` | 0/3 | B1a-001→ex4-39, B1a-051→—, B1a-103→— |
| `B2` | 1/3 | B2-001→—, B2-234→— |
| `P-A` | 2/3 | P-A-001→— |
| `base1` | 3/3 |  |
| `base2` | 2/3 | base2-33→— |
| `base3` | 3/3 |  |
| `base4` | 3/3 |  |
| `base5` | 3/3 |  |
| `basep` | 1/3 | basep-1→—, basep-27→— |
| `bw1` | 1/3 | bw1-1→—, bw1-58→— |
| `bw10` | 3/3 |  |
| `bw11` | 3/3 |  |
| `bw2` | 3/3 |  |
| `bw3` | 3/3 |  |
| `bw4` | 3/3 |  |
| `bw5` | 3/3 |  |
| `bw6` | 3/3 |  |
| `bw7` | 3/3 |  |
| `bw8` | 3/3 |  |
| `bw9` | 3/3 |  |
| `bwp` | 3/3 |  |
| `cel25` | 2/3 | cel25-24→— |
| `col1` | 2/3 | col1-SL9→ecard3-28 |
| `dc1` | 3/3 |  |
| `det1` | 3/3 |  |
| `dp1` | 1/3 | dp1-1→—, dp1-130→— |
| `dp2` | 1/3 | dp2-1→—, dp2-63→— |
| `dp3` | 2/3 | dp3-132→sm11-132 |
| `dp4` | 3/3 |  |
| `dp5` | 1/3 | dp5-1→—, dp5-100→ex2-100 |
| `dp6` | 3/3 |  |
| `dp7` | 2/3 | dp7-SH3→— |
| `dpp` | 0/3 | dpp-DP01→—, dpp-DP29→—, dpp-DP56→— |
| `dv1` | 3/3 |  |
| `ecard1` | 2/3 | ecard1-1→— |
| `ecard2` | 3/3 |  |
| `ecard3` | 1/3 | ecard3-1→—, ecard3-150→— |
| `ex1` | 3/3 |  |
| `ex10` | 3/3 |  |
| `ex11` | 2/3 | ex11-114→neo1-2 |
| `ex12` | 3/3 |  |
| `ex13` | 2/3 | ex13-111→sv03.5-067 |
| `ex14` | 2/3 | ex14-100→ex2-100 |
| `ex15` | 1/3 | ex15-1→—, ex15-101→sv03.5-101 |
| `ex16` | 3/3 |  |
| `ex2` | 3/3 |  |
| `ex3` | 3/3 |  |
| `ex4` | 3/3 |  |
| `ex5` | 3/3 |  |
| `ex6` | 3/3 |  |
| `ex7` | 3/3 |  |
| `ex8` | 3/3 |  |
| `ex9` | 2/3 | ex9-1→— |
| `fut2020` | 3/3 |  |
| `g1` | 2/3 | g1-RC9→— |
| `gym1` | 3/3 |  |
| `gym2` | 2/3 | gym2-1→— |
| `hgss1` | 2/3 | hgss1-ONE→— |
| `hgss2` | 2/3 | hgss2-TWO→— |
| `hgss3` | 2/3 | hgss3-THREE→— |
| `hgss4` | 2/3 | hgss4-FOUR→P-A-021 |
| `hgssp` | 2/3 | hgssp-HGSS09→— |
| `lc` | 3/3 |  |
| `me01` | 3/3 |  |
| `me02` | 3/3 |  |
| `me02.5` | 3/3 |  |
| `me03` | 3/3 |  |
| `me04` | 2/3 | me04-061→sv10.5b-061 |
| `me05` | 3/3 |  |
| `me06` | 3/3 |  |
| `neo1` | 1/3 | neo1-1→—, neo1-111→— |
| `neo2` | 2/3 | neo2-1→— |
| `neo3` | 3/3 |  |
| `neo4` | 2/3 | neo4-1→— |
| `np` | 1/3 | np-21→ex8-9, np-40→sv03.5-150 |
| `pl1` | 2/3 | pl1-SH6→— |
| `pl2` | 0/3 | pl2-1→—, pl2-60→—, pl2-RT6→— |
| `pl3` | 2/3 | pl3-SH9→— |
| `pl4` | 2/3 | pl4-SH12→— |
| `pop1` | 2/3 | pop1-1→ex9-1 |
| `pop2` | 2/3 | pop2-9→— |
| `pop3` | 2/3 | pop3-1→— |
| `pop4` | 2/3 | pop4-9→— |
| `pop5` | 3/3 |  |
| `pop6` | 0/3 | pop6-1→—, pop6-8→—, pop6-16→— |
| `pop7` | 2/3 | pop7-17→— |
| `pop8` | 1/3 | pop8-1→—, pop8-17→— |
| `pop9` | 1/3 | pop9-1→—, pop9-17→— |
| `ru1` | 2/3 | ru1-1→— |
| `si1` | 2/3 | si1-1→— |
| `sm1` | 2/3 | sm1-172→— |
| `sm10` | 3/3 |  |
| `sm11` | 2/3 | sm11-258→— |
| `sm115` | 3/3 |  |
| `sm12` | 3/3 |  |
| `sm2` | 3/3 |  |
| `sm3` | 3/3 |  |
| `sm4` | 3/3 |  |
| `sm5` | 3/3 |  |
| `sm6` | 3/3 |  |
| `sm7` | 3/3 |  |
| `sm8` | 3/3 |  |
| `sm9` | 3/3 |  |
| `sma` | 0/3 | sma-SV1→basep-45, sma-SV51→—, sma-SV94→— |
| `smp` | 1/3 | smp-SM01→—, smp-SM203→— |
| `sv01` | 3/3 |  |
| `sv02` | 3/3 |  |
| `sv03` | 3/3 |  |
| `sv03.5` | 3/3 |  |
| `sv04` | 3/3 |  |
| `sv04.5` | 3/3 |  |
| `sv05` | 2/3 | sv05-218→— |
| `sv06` | 3/3 |  |
| `sv06.5` | 3/3 |  |
| `sv07` | 3/3 |  |
| `sv08` | 3/3 |  |
| `sv08.5` | 3/3 |  |
| `sv09` | 3/3 |  |
| `sv10` | 3/3 |  |
| `sv10.5b` | 3/3 |  |
| `sv10.5w` | 3/3 |  |
| `svp` | 0/3 | svp-001→—, svp-098→—, svp-207→— |
| `swsh1` | 3/3 |  |
| `swsh10` | 3/3 |  |
| `swsh10.5` | 3/3 |  |
| `swsh11` | 3/3 |  |
| `swsh12` | 3/3 |  |
| `swsh12.5` | 3/3 |  |
| `swsh2` | 2/3 | swsh2-1→sv09-001 |
| `swsh3` | 2/3 | swsh3-1→swsh10-001 |
| `swsh3.5` | 3/3 |  |
| `swsh4` | 3/3 |  |
| `swsh4.5` | 1/3 | swsh4.5-37→A2b-037, swsh4.5-73→A2b-073 |
| `swsh5` | 2/3 | swsh5-1→— |
| `swsh6` | 1/3 | swsh6-1→me04-001, swsh6-117→hgss4-49 |
| `swsh7` | 3/3 |  |
| `swsh8` | 3/3 |  |
| `swsh9` | 3/3 |  |
| `swshp` | 0/3 | swshp-SWSH001→—, swshp-SWSH145→—, swshp-SWSH298→— |
| `xy0` | 2/3 | xy0-39→— |
| `xy1` | 3/3 |  |
| `xy10` | 3/3 |  |
| `xy11` | 3/3 |  |
| `xy12` | 1/3 | xy12-1→sm9-1, xy12-113→— |
| `xy2` | 2/3 | xy2-1→tk-sm-l-1 |
| `xy3` | 2/3 | xy3-56→— |
| `xy4` | 2/3 | xy4-62→— |
| `xy5` | 2/3 | xy5-1→— |
| `xy6` | 3/3 |  |
| `xy7` | 3/3 |  |
| `xy8` | 3/3 |  |
| `xy9` | 3/3 |  |
| `xyp` | 1/3 | xyp-XY186→—, xyp-XY99→— |

</details>

## Japonês (`ja`)

| Métrica | app_atual | proposta |
|---|---|---|
| Carta correta (id) | 0.0% | 55.9% |
| Nome correto | 0.0% | 57.8% |
| Número correto | 0.0% | 55.9% |
| Coleção correta | 0.0% | 59.8% |
| Carta certa no top-3 | 0.0% | 57.8% |
| OCR: sigla → coleção | 0.0% | 49.0% |
| OCR: número | 49.0% | 63.7% |
| OCR: nome | 0.0% | 1.0% |
| OCR: PS/HP | 49.0% | 65.7% |
| Auto-aprovadas | 0 | 24 |
| Auto-aprovadas erradas | 0 | 0 |
| Não identificadas | 102 | 41 |
| Coleções com 3/3 | 0 | 12 |
| Coleções com 0/3 | 34 | 8 |

Pré-processamento: {'OPENCV_WARP': 54, 'CENTER_CROP': 48}. Origem dos candidatos (proposta): {'SET_AND_NUMBER': 34, 'NONE': 41, 'SET': 16, 'NUMBER_AND_TOTAL': 11}.

<details><summary>Acerto por coleção (proposta)</summary>

| Coleção | Acertos | Cartas erradas → reconhecido como |
|---|---|---|
| `S10D` | 2/3 | S10D-045→— |
| `S10P` | 1/3 | S10P-001→S10P-069, S10P-045→— |
| `S10a` | 0/3 | S10a-001→—, S10a-050→—, S10a-099→— |
| `S11` | 2/3 | S11-064→— |
| `S11a` | 0/3 | S11a-001→—, S11a-047→—, S11a-094→— |
| `S12` | 0/3 | S12-001→—, S12-063→—, S12-125→— |
| `S12a` | 1/3 | S12a-127→—, S12a-262→— |
| `S9` | 1/3 | S9-064→—, S9-127→— |
| `S9a` | 0/3 | S9a-001→—, S9a-047→—, S9a-093→— |
| `SV10` | 3/3 |  |
| `SV1S` | 3/3 |  |
| `SV1V` | 2/3 | SV1V-055→— |
| `SV1a` | 1/3 | SV1a-001→—, SV1a-103→— |
| `SV2D` | 3/3 |  |
| `SV2P` | 3/3 |  |
| `SV2a` | 0/3 | SV2a-001→—, SV2a-105→—, SV2a-210→— |
| `SV3` | 1/3 | SV3-071→—, SV3-141→— |
| `SV3a` | 1/3 | SV3a-001→—, SV3a-092→SV3a-024 |
| `SV4K` | 3/3 |  |
| `SV4M` | 2/3 | SV4M-095→SV4M-017 |
| `SV4a` | 2/3 | SV4a-360→— |
| `SV5K` | 2/3 | SV5K-100→SV5K-089 |
| `SV5a` | 0/3 | SV5a-001→—, SV5a-049→—, SV5a-096→— |
| `SV6` | 3/3 |  |
| `SV6a` | 0/3 | SV6a-001→—, SV6a-047→—, SV6a-094→— |
| `SV7` | 3/3 |  |
| `SV7a` | 1/3 | SV7a-047→—, SV7a-094→— |
| `SV8` | 3/3 |  |
| `SV8a` | 2/3 | SV8a-237→— |
| `SV9` | 3/3 |  |
| `SV9a` | 0/3 | SV9a-001→—, SV9a-047→—, SV9a-092→— |
| `SVK` | 3/3 |  |
| `SVLN` | 3/3 |  |
| `SVLS` | 3/3 |  |

</details>

## Chinês tradicional (`zh-tw`)

| Métrica | app_atual | proposta |
|---|---|---|
| Carta correta (id) | 0.0% | 51.1% |
| Nome correto | 0.0% | 52.9% |
| Número correto | 0.0% | 53.8% |
| Coleção correta | 0.0% | 51.1% |
| Carta certa no top-3 | 0.0% | 53.8% |
| OCR: sigla → coleção | 0.0% | 0.0% |
| OCR: número | 59.1% | 84.9% |
| OCR: nome | 0.0% | 4.9% |
| OCR: PS/HP | 28.4% | 48.0% |
| Auto-aprovadas | 0 | 9 |
| Auto-aprovadas erradas | 0 | 0 |
| Não identificadas | 225 | 103 |
| Coleções com 3/3 | 0 | 20 |
| Coleções com 0/3 | 75 | 18 |

Pré-processamento: {'CENTER_CROP': 138, 'OPENCV_WARP': 87}. Origem dos candidatos (proposta): {'NONE': 103, 'NUMBER_AND_TOTAL': 109, 'NAME_AND_NUMBER': 10, 'NAME': 3}.

<details><summary>Acerto por coleção (proposta)</summary>

| Coleção | Acertos | Cartas erradas → reconhecido como |
|---|---|---|
| `S10D` | 1/3 | S10D-011→—, S10D-020→— |
| `S10P` | 1/3 | S10P-001→—, S10P-011→— |
| `S10a` | 2/3 | S10a-020→— |
| `S10b` | 1/3 | S10b-001→—, S10b-011→— |
| `S11` | 1/3 | S11-001→—, S11-011→— |
| `S11a` | 1/3 | S11a-011→S6K-036, S11a-020→— |
| `S12` | 0/3 | S12-001→—, S12-011→—, S12-020→— |
| `S12a` | 2/3 | S12a-020→— |
| `S4` | 2/3 | S4-011→— |
| `S4a` | 3/3 |  |
| `S5I` | 0/3 | S5I-001→S5a-001, S5I-011→—, S5I-020→— |
| `S5R` | 2/3 | S5R-001→— |
| `S5a` | 3/3 |  |
| `S6H` | 2/3 | S6H-011→— |
| `S6K` | 1/3 | S6K-001→—, S6K-020→— |
| `S6a` | 0/3 | S6a-001→—, S6a-011→—, S6a-020→— |
| `S7D` | 1/3 | S7D-011→—, S7D-056→— |
| `S7R` | 2/3 | S7R-001→— |
| `S8` | 1/3 | S8-001→—, S8-011→— |
| `S8a` | 1/3 | S8a-001→—, S8a-020→— |
| `S8b` | 1/3 | S8b-011→—, S8b-020→— |
| `S9` | 0/3 | S9-001→—, S9-011→—, S9-020→— |
| `S9a` | 1/3 | S9a-011→—, S9a-020→— |
| `SCA` | 3/3 |  |
| `SCB` | 3/3 |  |
| `SCC` | 3/3 |  |
| `SCD` | 3/3 |  |
| `SDL` | 3/3 |  |
| `SDM` | 3/3 |  |
| `SDP` | 2/3 | SDP-020→SDM-020 |
| `SH` | 0/3 | SH-001→—, SH-011→—, SH-020→— |
| `SI` | 2/3 | SI-001→SCB-001 |
| `SJ` | 3/3 |  |
| `SK` | 2/3 | SK-020→— |
| `SLD` | 2/3 | SLD-001→— |
| `SLL` | 2/3 | SLL-001→— |
| `SN` | 2/3 | SN-011→— |
| `SP5` | 0/3 | SP5-001→—, SP5-009→—, SP5-013→— |
| `SP6` | 1/3 | SP6-003→—, SP6-006→— |
| `SPD` | 1/3 | SPD-011→—, SPD-020→— |
| `SPZ` | 3/3 |  |
| `SV10` | 0/3 | SV10-001→—, SV10-049→—, SV10-098→— |
| `SV1S` | 0/3 | SV1S-001→—, SV1S-011→—, SV1S-020→— |
| `SV1V` | 0/3 | SV1V-001→—, SV1V-011→—, SV1V-020→— |
| `SV1a` | 0/3 | SV1a-001→—, SV1a-011→—, SV1a-020→— |
| `SV2D` | 2/3 | SV2D-020→— |
| `SV2P` | 0/3 | SV2P-001→—, SV2P-011→—, SV2P-020→— |
| `SV2a` | 0/3 | SV2a-001→—, SV2a-011→—, SV2a-020→— |
| `SV3` | 0/3 | SV3-001→—, SV3-011→—, SV3-020→— |
| `SV3a` | 2/3 | SV3a-011→— |
| `SV4K` | 0/3 | SV4K-001→—, SV4K-011→—, SV4K-020→— |
| `SV4M` | 0/3 | SV4M-001→—, SV4M-011→—, SV4M-020→— |
| `SV4a` | 3/3 |  |
| `SV5K` | 1/3 | SV5K-001→—, SV5K-020→— |
| `SV5M` | 1/3 | SV5M-011→—, SV5M-020→— |
| `SV5a` | 1/3 | SV5a-001→—, SV5a-011→— |
| `SV6` | 2/3 | SV6-011→— |
| `SV7` | 1/3 | SV7-067→—, SV7-132→— |
| `SV7a` | 0/3 | SV7a-001→—, SV7a-033→—, SV7a-064→— |
| `SV8` | 0/3 | SV8-001→—, SV8-053→—, SV8-106→— |
| `SV8a` | 2/3 | SV8a-237→— |
| `SV9` | 1/3 | SV9-051→—, SV9-100→— |
| `SV9a` | 0/3 | SV9a-001→—, SV9a-047→—, SV9a-092→— |
| `SVAL` | 3/3 |  |
| `SVAM` | 3/3 |  |
| `SVAW` | 2/3 | SVAW-020→SVAM-020 |
| `SVB` | 3/3 |  |
| `SVC` | 2/3 | SVC-020→SVAL-020 |
| `SVD` | 3/3 |  |
| `SVEL` | 1/3 | SVEL-001→—, SVEL-011→SVEM-011 |
| `SVEM` | 3/3 |  |
| `SVF` | 3/3 |  |
| `SVHK` | 3/3 |  |
| `SVHM` | 3/3 |  |
| `SVP1` | 3/3 |  |

</details>

## Português — TCG Pocket (digital) (`pt-br`)

| Métrica | app_atual | proposta |
|---|---|---|
| Carta correta (id) | 0.0% | 47.6% |
| Nome correto | 0.0% | 47.6% |
| Número correto | 0.0% | 47.6% |
| Coleção correta | 0.0% | 47.6% |
| Carta certa no top-3 | 0.0% | 47.6% |
| OCR: sigla → coleção | 0.0% | 0.0% |
| OCR: número | 0.0% | 0.0% |
| OCR: nome | 0.0% | 57.1% |
| OCR: PS/HP | 9.5% | 90.5% |
| Auto-aprovadas | 0 | 0 |
| Auto-aprovadas erradas | 0 | 0 |
| Não identificadas | 21 | 11 |
| Coleções com 3/3 | 0 | 0 |
| Coleções com 0/3 | 7 | 0 |

Pré-processamento: {'CENTER_CROP': 10, 'OPENCV_WARP': 11}. Origem dos candidatos (proposta): {'NONE': 11, 'NAME': 10}.

<details><summary>Acerto por coleção (proposta)</summary>

| Coleção | Acertos | Cartas erradas → reconhecido como |
|---|---|---|
| `A1` | 2/3 | A1-286→— |
| `A1a` | 2/3 | A1a-086→— |
| `A2` | 1/3 | A2-104→—, A2-207→— |
| `A2a` | 1/3 | A2a-001→—, A2a-096→— |
| `A2b` | 1/3 | A2b-056→—, A2b-111→— |
| `A3` | 1/3 | A3-120→—, A3-239→— |
| `P-A` | 2/3 | P-A-001→— |

</details>
