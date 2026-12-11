# Avaliação real no emulador/aparelho (`tools/device-eval`)

Mede o reconhecimento do **app instalado**, sem mock: as fotos vão para uma pasta do aparelho, são importadas
pela Captura → "Pasta (SAF)" e o resultado vem do log `PokeScanRecognition` + banco do app (build debug).
O nome do arquivo (SKU) só serve de gabarito aqui; o app nunca o usa para identificar a carta.

| Script | Função |
|---|---|
| `ground_truth.py` | Gera `data/test_ground_truth.csv` (arquivo → SKU, SHA-256) a partir das pastas em `data/` |
| `fetch_dataset.py` | Dataset A: API TCGdex, coleções sorteadas, 1ª/meio/última carta |
| `build_dataset_git.py` | Dataset B: clone de `tcgdex/cards-database` em `tmp/tcgdex-db`, 1 carta por terço, CDN png→webp, 300 ms |
| `ui.py` | Toques via `uiautomator` (abrir o seletor de pasta, sincronizar catálogo) |
| `pulldb.sh` | Copia o banco do app (run-as) para `data/db/` |
| `evaluate.py <logs> <prefixo>` | Compara com o gabarito: acerto geral/por origem, tabela de erros, causa provável, tempo |
| `proto/crop_proto.py`, `proto/roi_proto.py` | Protótipos do recorte e da ROI do rodapé (OpenCV Python, Tesseract) |

Fotos, logs e banco ficam em `data/` (fora do Git). Resultados: `docs/avaliacao/`.
