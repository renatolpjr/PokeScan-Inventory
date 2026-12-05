# Validação do reconhecimento com imagens da TCGdex

Ferramenta offline que mede a acurácia do pipeline de reconhecimento do app usando cartas
reais do catálogo da [TCGdex](https://tcgdex.dev/pt-br).

> O reconhecimento **não tem modelo treinável**: usa OCR + regras de catálogo + um
> MobileNetV3 pré-treinado (MediaPipe) para desempate visual. O "treino" possível é
> ajustar regras/limiares e popular o cache de embeddings — esta ferramenta mede o efeito.

## O que ela faz

1. `fetch_dataset.py` baixa o catálogo completo do idioma (padrão `pt`) e escolhe
   **3 cartas por coleção** (primeira, do meio e última), com a imagem em alta
   (consulta) e em baixa (referência usada pelo app no desempate visual).
2. `evaluate.py` transforma cada imagem oficial numa **foto simulada** (perspectiva,
   rotação, fundo, luz irregular, desfoque, JPEG), roda o pipeline e valida se o id,
   nome, número e coleção reconhecidos batem com os dados oficiais da carta. Também mede
   a leitura do OCR (sigla, número, nome, PS/HP).
3. `pipeline.py` é um port fiel do pipeline Kotlin (pré-processamento OpenCV, regex do
   OCR, `PrintedCodeResolver`, `RoomCandidateCatalog`, score do
   `DefaultCardRecognitionEngine`, mesmo `.tflite`). **Única diferença:** o OCR é o
   RapidOCR, pois o ML Kit só roda em Android.

Duas variantes são comparadas:

| Variante | Mapa de siglas | PS/HP | Busca de candidatos |
|---|---|---|---|
| `app_atual` | 15 siglas fixas (só Escarlate e Violeta) | só "HP" | como no app |
| `proposta` | siglas oficiais de todas as coleções (API) | "HP" e "PS" | + nome sem estágio, nome+número, número/total |

## Como rodar

```powershell
python -m venv C:\Users\<você>\.dev-tools\recog-venv
C:\Users\<você>\.dev-tools\recog-venv\Scripts\python -m pip install -r requirements.txt
C:\Users\<você>\.dev-tools\recog-venv\Scripts\python fetch_dataset.py --lang pt --per-set 3 --out data
C:\Users\<você>\.dev-tools\recog-venv\Scripts\python evaluate.py --data data --model ..\..\vision\vision-embedding\src\main\assets\mobilenet_v3_small_embedder.tflite --out results
```

Saídas: `results/results.csv` (uma linha por carta × variante), `results/summary.json`
e `results/photos/` (as fotos simuladas). O último resultado está em
[`RESULTADOS.md`](RESULTADOS.md).

## Rodapé em fotos reais (`footer_eval.py`)

Compara, em fotos reais na resolução original, a leitura do rodapé como o app fazia (carta inteira
reduzida a ~1600 px) com a releitura em alta resolução ancorada na linha da numeração
(`FooterRoiPlanner`/`RoiFooterRefiner`) e as variantes CLAHE/invertida/binarizada. `--degrade` aplica
sobre as fotos reflexo no rodapé (`glare`), pouca luz (`dark`) e desfoque (`blur`).

```powershell
C:\Users\<você>\.dev-tools\recog-venv\Scripts\python footer_eval.py --photos C:\fotos-cartas --degrade none glare dark blur
```

As fotos do app ficam em `files/scans/<lote>/` no aparelho (`adb shell run-as br.com.pokescan.inventory ...`)
ou podem ser copiadas da galeria. O OCR aqui é o RapidOCR: mede o efeito do recorte, não o ML Kit.
