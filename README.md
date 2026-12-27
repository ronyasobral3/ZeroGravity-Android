# ZeroGravity-Recomp

> **Desenvolvimento:** Projeto feito com auxílio de IA, com revisão do desenvolvedor.
>
> **Aviso legal / Disclaimer:** Este projeto é **não oficial**, **sem fins lucrativos** e **não é afiliado, patrocinado ou endossado pela SEGA** (ou por qualquer titular dos direitos da obra original). Nenhum arquivo do jogo, imagem de disco, BIOS, save ou código gerado a partir do jogo é distribuído neste repositório ou nas Releases. Para utilizar o aplicativo, **o usuário deve fornecer os próprios arquivos originais** extraídos de sua cópia legítima.

Port experimental para **Android ARM64** (`arm64-v8a`, API 30+, alinhado a 16 KB) utilizando `JITARM64` e `Vulkan`, baseado em runtime derivado do Dolphin/ModernGekko (GPL-3.0).

## Download

Baixe o APK mais recente na página de Releases:

- **Pre-release atual:** [`v0.1.0`](https://github.com/ronyasobral3/ZeroGravity-Recomp/releases/tag/v0.1.0) (`ZeroGravity-Recomp-v0.1.0-arm64-v8a.apk`)
- **SHA-256:** `EB74EB6D3BE00A04009580BBE68CF49681586B6CC16F22C15C0E32FCFE577F81`

## Status atual

- **Dispositivo testado:** `23117RA68G` (`MT6789` / Mali-G57 MC2, Android 16, `2400x1080`)
- **Desempenho em corrida:** **60 FPS médio / 59 FPS mínimo** estáveis (`JITARM64 DC` + `Vulkan`, escala interna `1x`)
- **Por que `JITARM64`?** Nos testes de benchmark do MVP no PC (`release`, `-O2`), o modo `StaticRecomp` atingiu **26/19 FPS** contra **60/60 FPS** do `JIT64`. No aparelho ARM64 real, o `JITARM64` atingiu ~100% da velocidade de clock nativa (~729 MHz).
- **Recursos funcionando:**
  - Vídeo **Vulkan** com `AsynchronousSkipRendering` (2 threads) e `GFX_SHADER_CACHE`
  - Áudio nativo **Cubeb** (`AUDIO_LATENCY=60`, `AUDIO_BUFFER_SIZE=160`)
  - Controle físico (Bluetooth/USB) com mapeamento automático e ocultação automática dos botões virtuais ao pressionar qualquer botão (use o botão `PAD` para exibi-los novamente)
  - Overlay de toque com **analógico virtual circular** (espelhado para o D-Pad nos menus), botões `A/B/X/Y`, `START`, `L (GC)`, `R (GD)` e botão `PAD` para ocultar/exibir
  - Saves persistentes na pasta privada do app e pausa/retorno (`onPause` / `onResume`)
  - Tela inicial com seletor de arquivo e gravação da rota (evita copiar novamente o mesmo arquivo)

## Como instalar e usar no Android

1. Baixe e instale o APK (`arm64-v8a`, Android 11+ com suporte a Vulkan). Talvez seja necessário permitir instalação de fontes desconhecidas (ou **Instalar via USB** em aparelhos HyperOS/MIUI).
2. Abra o app **ZeroGravity** e toque em **`SELECIONAR ISO / RVZ`** para apontar para sua própria cópia do disco (`.iso`, `.rvz`, `.wbfs`, `.gcm` ou `.dol`).
   - O aplicativo grava a rota do arquivo selecionado para não precisar selecioná-lo ou copiá-lo novamente nas próximas execuções.
3. Toque em **`RODAR JOGO`**.
4. Para usar controle físico, conecte-o via Bluetooth/USB e toque no botão **`PAD`** no canto superior esquerdo para ocultar o overlay de toque.

## Problemas conhecidos

- **Engasgos pontuais de áudio:** em GPUs Mali, alguns efeitos novos podem causar micro-engasgos na primeira passagem enquanto o shader é compilado. Nas execuções seguintes, o `GFX_SHADER_CACHE` reduz significativamente o problema.
- **Arquitetura suportada:** apenas `arm64-v8a` (64-bit). Não há suporte a 32-bit.

## Estrutura do repositório

- `android/` — aplicativo Android (Gradle + Kotlin + JNI `native_bridge.cpp`).
- `scripts/` — scripts de ambiente e build nativo (`build_android_native.ps1`, `env.sh`, PoC da Etapa 1).
- `docs/ESTADO.md` — registro de progresso, validações e medições de desempenho.
- `MVP_Zero_Gravity_Android.md` — plano de execução do projeto.
- `icon.jpg` — ícone utilizado no app e na tela inicial.

## Requisitos e como compilar (Windows)

- Android SDK (`platforms/android-35`, `build-tools/35.0.0`, `ndk/27.0.12077973`, `cmake/3.22.1`)
- JDK 17+ / 21 e Gradle 8.9
- Clone local do runtime (`SR-Source/`, ignorado pelo `.gitignore`) com as bibliotecas estáticas `arm64-v8a` compiladas em `SR-Source/build/dolphin-android-test/` (`libcore.a`, `libvideovulkan.a`, `libaudiocommon.a`, etc.)

```powershell
# 1. Compilar libzgandroid.so (arm64-v8a) e copiar assets Sys/
.\scripts\build_android_native.ps1

# 2. Gerar APK de depuração
cd android
gradle assembleDebug
```

*(Nota: se você só vai alterar UI/Kotlin no Android e já possui `libzgandroid.so` em `android/app/src/main/jniLibs/arm64-v8a/`, não é necessário recompilar o C++.)*

## Créditos e código-fonte correspondente (GPL-3.0)

O binário Android (`libzgandroid.so`) incluído na Release é compilado a partir dos seguintes projetos open-source sem modificações nos seus fontes — as adaptações deste repositório ficam em `android/` e `scripts/`:

- **Dolphin Emulator Project** (GPL-2.0-or-later) — base do runtime, `JitArm64`, `Vulkan` e `assets/Sys/`.
- **KnivesDevilish/SR-Source** (GPL-3.0) — commit [`2255352843855fbf41644bbd3f01aa1be92c2ee3`](https://github.com/KnivesDevilish/SR-Source/commit/2255352843855fbf41644bbd3f01aa1be92c2ee3)
- **KnivesDevilish/ModernGekko** (GPL-3.0) — commit [`308769e6b455302638f6aab1576d3521d2406ed1`](https://github.com/KnivesDevilish/ModernGekko/commit/308769e6b455302638f6aab1576d3521d2406ed1)
- **KnivesDevilish/RecompCore** (GPL-2.0-or-later / GPL-3.0) — commit [`f15d630c3f4507f1cab2efd63c7b7eca92b02162`](https://github.com/KnivesDevilish/RecompCore/commit/f15d630c3f4507f1cab2efd63c7b7eca92b02162)

## Licença e contribuições

- Este repositório e os binários derivados seguem os termos da **GNU General Public License v3.0 (GPL-3.0)** — veja [LICENSE](LICENSE).
- Nunca envie (commit/push) arquivos do jogo, imagens de disco, saves, APKs contendo dados de terceiros ou código recompilado gerado a partir do disco.
