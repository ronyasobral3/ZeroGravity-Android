# ZeroGravity-Android

> **Desenvolvimento:** Projeto feito com auxílio de IA, com revisão do desenvolvedor.
>
> **Aviso legal:** Este projeto é **não oficial**, **sem fins lucrativos** e **não é afiliado, patrocinado ou endossado pela SEGA** (ou por qualquer titular dos direitos da obra original). Nenhum arquivo do jogo, imagem de disco, BIOS, save ou código gerado a partir do jogo é distribuído neste repositório ou nas Releases. Para utilizar o aplicativo, **o usuário deve fornecer os próprios arquivos originais** extraídos de sua cópia legítima.

Launcher / frontend experimental dedicado para **Android ARM64** (`arm64-v8a`, API 30+, alinhado a 16 KB) baseado no núcleo do **Dolphin** (`JITARM64` + `Vulkan` + `Cubeb`, GPL-3.0).

> **Nota técnica:** Este aplicativo **não é uma recompilação estática nativa nem uma descompilação**. Ele executa a imagem de disco fornecida pelo usuário por meio do núcleo **Dolphin `JITARM64`** embarcado em uma interface dedicada para Android. O modo `StaticRecomp` do projeto original (`SR-Source` / `RecompCore`) chegou a ser compilado e testado diretamente no aparelho Android ARM64 (`-O2`), mas ficou em **~17,7 FPS de média / 15,4 FPS de mínimo (~30% de velocidade)** em corrida real, contra **60 FPS de média / 59 FPS de mínimo (100% de velocidade)** no `JITARM64`. Por isso, o projeto foi mantido em `JITARM64` e renomeado para `ZeroGravity-Android` para evitar qualquer confusão.

## Download

Baixe o APK mais recente na página de Releases:

- **Pre-release atual:** [`v0.2.0`](https://github.com/ronyasobral3/ZeroGravity-Android/releases/tag/v0.2.0) (`ZeroGravity-Android-v0.2.0-arm64-v8a.apk`)
- **SHA-256:** `9F499B2AC2B877A8611973720D5B36F43F9AE2AC39162FE591FF1790A9635150`

## Status atual

- **Dispositivo testado:** `23117RA68G` (`MT6789` / Mali-G57 MC2, Android 16, `2400x1080`)
- **Desempenho em corrida (`JITARM64` + `Vulkan`):** **60 FPS de média / 59 FPS de mínimo** estáveis (`100% de velocidade`, escala interna `1x`)
- **Comparativo medido no mesmo aparelho (`StaticRecomp` ARM64 `-O2`):** **~17,7 FPS de média / 15,4 FPS de mínimo** (`26%–35% de velocidade`, inviável para jogar — e `26/19 FPS` no PC contra `60/60 FPS` no `JIT64`)
- **Recursos funcionando:**
  - Vídeo **Vulkan** com `AsynchronousSkipRendering` (2 threads) e `GFX_SHADER_CACHE`
  - Áudio nativo **Cubeb** (`AUDIO_LATENCY=60`, `AUDIO_BUFFER_SIZE=160`)
  - Controle físico (Bluetooth/USB) com mapeamento automático e ocultação automática dos botões virtuais ao pressionar qualquer botão (use o botão `PAD` para exibi-los novamente)
  - Controles na tela (overlay) com **analógico virtual circular** (espelhado para o D-Pad nos menus), botões `A/B/X/Y`, `START`, `L (GC)`, `R (GD)` e botão `PAD` para ocultar/exibir
  - Saves persistentes na pasta privada do app e pausa/retorno (`onPause` / `onResume`)
  - Tela inicial com seletor de arquivo e gravação do caminho selecionado (evita copiar novamente o mesmo arquivo)
  - Log de desempenho `[perf]` no `logcat` (FPS, VPS, velocidade em % e folga máxima a cada 2 s)

## Como instalar e usar no Android

1. Baixe e instale o APK (`arm64-v8a`, Android 11+ com suporte a Vulkan). Talvez seja necessário permitir a instalação de fontes desconhecidas (ou **Instalar via USB** em aparelhos HyperOS/MIUI).
2. Abra o app **ZeroGravity Android** e toque em **`SELECIONAR ISO / RVZ`** para apontar para sua própria cópia do disco (`.iso`, `.rvz`, `.wbfs`, `.gcm` ou `.dol`).
   - O aplicativo salva o caminho do arquivo selecionado para não precisar selecioná-lo ou copiá-lo novamente nas próximas execuções.
3. Toque em **`RODAR JOGO`**.
4. Para usar controle físico, conecte-o via Bluetooth/USB — ao pressionar qualquer botão do controle, os botões virtuais somem automaticamente (toque em **`PAD`** no canto superior esquerdo caso queira reexibi-los).

## Problemas conhecidos

- **Engasgos pontuais de áudio:** em GPUs Mali, alguns efeitos novos podem causar microengasgos na primeira passagem enquanto o shader é compilado. Nas execuções seguintes, o `GFX_SHADER_CACHE` reduz significativamente o problema.
- **Arquitetura suportada:** apenas `arm64-v8a` (64 bits). Não há suporte a 32 bits.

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

*(Nota: se você for alterar apenas a interface/Kotlin no Android e já possuir `libzgandroid.so` em `android/app/src/main/jniLibs/arm64-v8a/`, não é necessário recompilar o C++.)*

## Créditos e código-fonte correspondente (GPL-3.0)

O binário Android (`libzgandroid.so`) incluído na Release é compilado a partir dos seguintes projetos de código aberto, sem modificações em seu código-fonte — as adaptações deste repositório ficam em `android/` e `scripts/`:

- **Dolphin Emulator Project** (GPL-2.0-or-later) — base do runtime, `JitArm64`, `Vulkan` e `assets/Sys/`.
- **KnivesDevilish/SR-Source** (GPL-3.0) — commit [`2255352843855fbf41644bbd3f01aa1be92c2ee3`](https://github.com/KnivesDevilish/SR-Source/commit/2255352843855fbf41644bbd3f01aa1be92c2ee3)
- **KnivesDevilish/ModernGekko** (GPL-3.0) — commit [`308769e6b455302638f6aab1576d3521d2406ed1`](https://github.com/KnivesDevilish/ModernGekko/commit/308769e6b455302638f6aab1576d3521d2406ed1)
- **KnivesDevilish/RecompCore** (GPL-2.0-or-later / GPL-3.0) — commit [`f15d630c3f4507f1cab2efd63c7b7eca92b02162`](https://github.com/KnivesDevilish/RecompCore/commit/f15d630c3f4507f1cab2efd63c7b7eca92b02162)

## Licença e contribuições

- Este repositório e os binários derivados seguem os termos da **GNU General Public License v3.0 (GPL-3.0)** — veja [LICENSE](LICENSE).
- Nunca envie (commit/push) arquivos do jogo, imagens de disco, saves, APKs contendo dados de terceiros ou código recompilado gerado a partir do disco.
