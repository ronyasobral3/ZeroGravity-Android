# ZeroGravity-Recomp

> **Aviso legal / Disclaimer:** Este projeto é **não oficial**, **sem fins lucrativos** e **não é afiliado, patrocinado ou endossado pela SEGA** (ou por qualquer titular dos direitos da obra original). Nenhum arquivo do jogo, imagem de disco, BIOS, save ou código gerado a partir do jogo é distribuído neste repositório. Para utilizar o aplicativo, **o usuário deve fornecer os próprios arquivos originais** extraídos de sua cópia legítima.

Projeto experimental para execução em **Android ARM64** (`arm64-v8a`) com `JITARM64` e `Vulkan`, usando runtime derivado do Dolphin/ModernGekko (GPL-3.0).

## Estrutura

- `android/` — aplicativo Android (Gradle + Kotlin + JNI `native_bridge.cpp`), somente `arm64-v8a`.
- `scripts/` — scripts de ambiente e build nativo (`build_android_native.ps1`, `env.sh`, PoC da Etapa 1).
- `docs/ESTADO.md` — registro de progresso, validações e medições de desempenho.
- `MVP_Zero_Gravity_Android.md` — plano de execução do projeto.

## Como funciona no Android

1. Instale o APK no aparelho (`arm64-v8a`, Android 11+ com suporte a Vulkan).
2. Na tela inicial, toque em **`SELECIONAR ISO / RVZ`** e aponte para sua própria imagem de disco (`.iso`, `.rvz`, `.wbfs`, `.gcm` ou `.dol`).
   - O aplicativo grava a rota do arquivo selecionado para não precisar selecioná-lo ou copiá-lo novamente nas próximas execuções.
3. Toque em **`RODAR JOGO`**.
4. Controles disponíveis:
   - **Controle físico** (Bluetooth/USB): mapeamento automático (`A/B/X/Y`, `L1/R1`, `Start`, D-Pad e analógicos).
   - **Controles de toque:** analógico virtual circular (espelhado para o D-Pad nos menus), botões `A/B/X/Y`, `START`, `L (GC)` e `R (GD)`, com botão `PAD` para ocultar/exibir o overlay.

## Requisitos de build (Windows)

- Android SDK (`platforms/android-35`, `build-tools/35.0.0`, `ndk/27.0.12077973`, `cmake/3.22.1`)
- JDK 17+ / 21 e Gradle 8.9
- Submódulos/runtime nativo compilados em `SR-Source/` (ignorado pelo Git)

```powershell
# Compilar libzgandroid.so (arm64-v8a) e copiar assets Sys/
.\scripts\build_android_native.ps1

# Gerar APK de depuração
cd android
gradle assembleDebug
```

## Licença e contribuições

- Código derivado de projetos GPL-3.0 segue os termos da **GPL-3.0**.
- Nunca envie (commit/push) arquivos do jogo, imagens de disco, saves, APKs contendo dados de terceiros ou código recompilado gerado a partir do disco.
