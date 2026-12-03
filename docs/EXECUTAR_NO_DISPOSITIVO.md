# Rodar o app no celular (Android Studio)

## 1. Abrir a pasta certa

Abra **`PokeScan-Inventory`** (a pasta que tem `settings.gradle.kts`), não a pasta acima dela.
Se o Android Studio abrir a pasta pai, ele não reconhece o projeto Gradle e não aparece
nenhuma configuração de **Run**.

`File > Open… > PokeScan-Inventory` e aguarde o **Gradle Sync** terminar (barra inferior).

## 2. SDK e JDK

- `local.properties` (não versionado) deve apontar para o SDK do Android Studio:
  `sdk.dir=C:/Users/<você>/AppData/Local/Android/Sdk`. O projeto precisa de
  **Android SDK Platform 35** e **Build-Tools 35** (`Tools > SDK Manager`).
- JDK: qualquer JDK **17 ou mais novo** serve, inclusive o embutido no Android Studio
  (`Settings > Build, Execution, Deployment > Build Tools > Gradle > Gradle JDK`). O projeto
  não exige um toolchain específico; todos os módulos geram bytecode Java 17.

## 3. Configuração de execução

O repositório traz `.run/app.run.xml`, que o Android Studio carrega sozinho: depois do sync,
a configuração **app** aparece ao lado do botão ▶. Se não aparecer:
`Run > Edit Configurations… > + > Android App`, módulo **pokescan_inventory.app.main**,
*Launch: Default Activity*.

- **Run (▶)** instala e abre o app.
- **Debug (🐞)** instala e conecta o depurador (breakpoints em Kotlin).

## 4. Conectar o celular

### Por cabo USB
1. No celular: `Configurações > Sobre o telefone > Informações do software` e toque 7× em
   **Número de compilação** para liberar as **Opções do desenvolvedor**.
2. Em **Opções do desenvolvedor**, ative **Depuração USB**.
3. Conecte o cabo e aceite **"Permitir depuração USB?"** no celular (marque "sempre").
4. No Windows, aparelhos Samsung precisam do **Samsung Android USB Driver**; outros fabricantes
   têm driver próprio (Google: `SDK Manager > SDK Tools > Google USB Driver`).

### Por Wi-Fi (Android 11+)
1. Celular e PC na **mesma rede Wi-Fi**.
2. Em **Opções do desenvolvedor**, ative **Depuração por Wi-Fi**.
3. No Android Studio: seletor de dispositivos > **Pair Devices Using Wi-Fi**, e no celular
   `Depuração por Wi-Fi > Parear dispositivo com código QR` (ou código de pareamento).
4. Depois de pareado, o aparelho aparece no seletor sempre que a depuração por Wi-Fi estiver ligada.

Para conferir pelo terminal:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices -l
```

## 5. Primeiro uso

- O APK de debug tem ~100 MB (OpenCV + MediaPipe + ML Kit); a primeira instalação por Wi-Fi
  leva alguns minutos.
- O app pede permissão de câmera e de notificações na tela de Captura.
- Emulador x86_64: rode o Gradle com `-PincludeX86=true` (o APK inclui só ARM por padrão).

## Problemas comuns

| Sintoma | Causa / solução |
|---|---|
| `Cannot find a Java installation ... languageVersion=17` | Versão antiga do `build-logic` pedia toolchain Java 17. Já corrigido: atualize o repositório e rode *Sync Project with Gradle Files*. |
| Sem configuração de Run | Pasta errada aberta (veja o passo 1) ou Gradle Sync falhou (veja a aba *Build*). |
| `SDK location not found` | `local.properties` ausente ou apontando para um SDK inexistente. |
| `Failed to find target android-35` | Instale *Android SDK Platform 35* no SDK Manager. |
| Daemon do Gradle cai por memória | `gradle.properties` já usa `-Xmx2g`; feche outros apps pesados. |
| Aparelho "unauthorized" | Aceite o pedido de depuração no celular; se não aparecer, revogue as autorizações em Opções do desenvolvedor e reconecte. |

## Ver os logs do app

**No Android Studio:** aba **Logcat** (parte de baixo), selecione o aparelho e filtre por
`package:br.com.pokescan.inventory`. Filtros úteis:

| Filtro | Mostra |
|---|---|
| `tag:WM-WorkerWrapper` | início/resultado dos workers (fila de cartas, catálogo) |
| `tag:BatchScanWorker` / `tag:CatalogSyncWorker` | mensagens do processamento e da sincronização |
| `tag:okhttp.OkHttpClient` | requisições à TCGdex (só em debug) |
| `level:error` | todos os erros |

**Pelo terminal:**

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb logcat -v time --pid=$(& $adb shell pidof br.com.pokescan.inventory)
```

Se o app já fechou, use `& $adb logcat -d -v time > log.txt` logo após reproduzir o problema
(o buffer do sistema é curto) e procure por `pokescan`, `WM-` e ` E/`.
