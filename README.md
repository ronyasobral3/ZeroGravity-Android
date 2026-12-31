# ZeroGravity-Android

> **Desenvolvimento:** Projeto feito com auxílio de IA, com revisão do desenvolvedor.
>
> **Aviso legal:** Este projeto é **não oficial**, **sem fins lucrativos** e **não é afiliado, patrocinado ou endossado pela SEGA** (ou por qualquer titular dos direitos da obra original). Nenhum arquivo do jogo, imagem de disco, BIOS, save ou código gerado a partir do jogo é distribuído neste repositório ou nas Releases. Para utilizar o aplicativo, **o usuário deve fornecer os próprios arquivos originais** extraídos de sua cópia legítima.

Launcher / frontend experimental dedicado para **Android ARM64** (`arm64-v8a`, API 30+, alinhado a 16 KB) baseado no núcleo do **Dolphin** (`JITARM64` + `Vulkan` + `Cubeb`, GPL-3.0).

> **Nota técnica:** Este aplicativo **não é uma recompilação estática nativa nem uma descompilação**. Ele executa a imagem de disco fornecida pelo usuário por meio do núcleo **Dolphin `JITARM64`** embarcado em uma interface dedicada para Android. O modo `StaticRecomp` do projeto original (`SR-Source` / `RecompCore`) chegou a ser compilado e testado diretamente no aparelho Android ARM64 (`-O2`), mas ficou em **~17,7 FPS de média / 15,4 FPS de mínimo (~30% de velocidade)** em corrida real, contra **60 FPS de média / 59 FPS de mínimo (100% de velocidade)** no `JITARM64`. Por isso, o projeto foi mantido em `JITARM64` e renomeado para `ZeroGravity-Android` para evitar qualquer confusão.

## Download

Baixe o APK mais recente na página de Releases:

- **Versão estável atual:** [`v1.0.0`](https://github.com/ronyasobral3/ZeroGravity-Android/releases/tag/v1.0.0) (`ZeroGravity-Android-v1.0.0-arm64-v8a.apk`, `8,46 MB` otimizado com R8)
- **SHA-256:** `DF010EC932829BEF7AA1F70798C1D4399E6D9E48C301F53DB3C6518985CB88CE`

## Status atual

- **Dispositivo testado:** `23117RA68G` (`MT6789` / Mali-G57 MC2, Android 16, `2400x1080`)
- **Desempenho em corrida (`JITARM64` + `Vulkan`, escala `1x`, `VBI Skip` + `ADPF`):** **58,7 FPS de média / 59,9 FPS de mediana**, **VPS médio 59,9 (mín. 58,8)** e **98%–100% de velocidade** (0% do tempo abaixo de 95% em sessão monitorada de 4,3 min; RAM estável em ~1,13 GB e bateria em 35–37 °C)
- **Comparativo medido no mesmo aparelho (`StaticRecomp` ARM64 `-O2`):** **~17,7 FPS de média / 15,4 FPS de mínimo** (`26%–35% de velocidade`, inviável para jogar — e `26/19 FPS` no PC contra `60/60 FPS` no `JIT64`)
- **Recursos funcionando:**
  - **Interface redesenhada (Electric Indigo & Carbon) + Bilíngue (`PT-BR` / `EN`):** launcher paisagem em 2 colunas com seletor instantâneo de idioma no cabeçalho, **Configurações** com menu lateral persistente (**Vídeo**, **Desempenho**, **Áudio**, **Controles**), seletores segmentados, switches em pílula e steppers monoespaçados
  - **Perfis de entrada configuráveis:** escolha entre **GameCube puro** (Wiimote 1 desligado para exibir prompts nativos de GC), **GC + Wiimote** ou **Classic Controller**
  - **Áudio Cubeb configurável + Pausa inteligente:** **Audio Stretching** (suaviza quedas pontuais abaixo de 60 FPS), controle de **volume** (`0%–100%`), **latência** (`20–120 ms`) e **pausa automática** ao desconectar fone Bluetooth (`ACTION_AUDIO_BECOMING_NOISY`) ou perder foco de áudio
  - **Vídeo, 20:9, MSAA e Mods:** **Vulkan** ou **OpenGL ES** (instalação liberada também em aparelhos só-GLES), resolução interna (`1x`, `2x`, `3x`), proporção da tela (**`16:9`**, **`20:9 / Cheia`** edge-to-edge, `Auto`, `4:3`), **Anti-Aliasing MSAA (`Off`/`2x`/`4x`)**, **perfil de precisão gráfica** (`Desempenho` / `Equilibrado` / `Precisão`), **compilação de shaders** (`Assíncrono`, `Híbrido Ubershaders`, `Síncrono`), **filtro anisotrópico (`1x`–`16x`)**, **Widescreen Hack**, **VSync**, **Pacotes de Texturas HD (`user/Load/Textures/` + importador `.zip`)** e **Patches / Códigos Gecko (`user/GameSettings/` + importador `.ini`)**
  - **Desempenho e telemetria:** **clock da CPU emulada** (`60%`–`100%`), **VBI Skip**, **decodificação de texturas na GPU**, **modo desempenho Android (ADPF)**, **pílula de telemetria nativa no HUD** (`Desligado` / `FPS` / `Completo: FPS + Speed% + Temp°C`), **Auto-Save ao sair** e **log diagnóstico CSV opcional** com exportação direta
  - **Reconhecimento como jogo no Android (`appCategory="game"`):** integração automática com o **Modo Jogo / Game Turbo** do sistema (perfil de desempenho e bloqueio de notificações flutuantes durante a partida)
  - **Menu rápido in-game** (engrenagem no canto superior direito ou botão Voltar): pausar/continuar, **Salvar / Carregar Estado em 3 slots horizontais com prévia visual (`PixelCopy`), confirmação ao sobrescrever e slot `Auto-Save`**, **Avanço rápido (`2x`)**, **Reiniciar jogo**, mostrar/ocultar controles, editar botões e voltar ao launcher ou às configurações
  - **Tratamento de erros e estabilidade:** encaminhamento de erros nativos (`Host_Error`) para banner na interface e encerramento não bloqueante no `onDestroy()`
  - **Backup e restauração de saves (`.zip`)** direto pela tela inicial (`Exportar` / `Importar`), incluindo **Memory Card GameCube (`GCI Folder` no Slot A)**, saves Wii e Save States
  - **Vibração do jogo (Rumble) no celular e no controle físico:** motor de rumble do GameCube/Wiimote conectado ao vibrador do Android (`VibratorManager` + `VibrationAttributes.USAGE_MEDIA`) e ao vibrador de controles Bluetooth/USB no Android 12+ (com fallback automático para o celular), incluindo **barra de intensidade (`20%`–`100%`)** e botão **Testar vibração** em **Configurações → Controles**
  - **Atalhos no controle físico (Gamepad Hotkeys):** combos práticos sem sair do gamepad (`SELECT+START` ou `L3+R3` para Menu Rápido, `SELECT+R1` para Quick Save no Slot 1, `SELECT+L1` para Quick Load, `SELECT+Y` para Avanço Rápido `2x` e `B` para voltar nos menus) com notificações discretas no HUD
  - **Customização de controles:** editor visual com **grade de alinhamento (`24dp`), snap-to-grid (`⊞`), guia `Área útil (16:9)`** e ajuste individual de escala (`60%`–`160%`), **botões extras opcionais no HUD (`Z`, `D-Pad dedicado` e `C-Stick`)**, **vibração tátil**, **zona morta (Deadzone `5%–30%`)**, leitura de gatilhos `AXIS_BRAKE`/`AXIS_GAS` e **remapeamento de controles físicos** (Bluetooth/USB) em grade 3×4 com ocultação automática dos controles virtuais ao usar o gamepad
  - Áudio nativo **Cubeb** (`AUDIO_LATENCY=60`, `AUDIO_BUFFER_SIZE=160`)
  - Controles na tela com **analógico virtual circular** (espelhado para o D-Pad nos menus) e botões `A/B/X/Y`, `START`, `L (GC)`, `R (GD)`
  - **Leitura direta sem cópia (SAF Zero-Cópia):** ao escolher seu `.rvz`/`.iso`/`.wbfs`/`.gcm`/`.dol` no Android 11–16, o app abre o arquivo diretamente via `ContentBridge` / descritor de arquivo POSIX sem duplicar gigabytes no armazenamento interno (com fallback automático caso o provedor não suporte leitura direta)
  - Saves persistentes na pasta privada do app e pausa/retorno (`onPause` / `onResume`)
  - Diagnóstico contínuo de desempenho (1 amostra/s em `user/Logs/perf_diag_latest.csv` e resumo `[perf]` no `logcat`)

## Como instalar e usar no Android

1. Baixe e instale o APK (`arm64-v8a`, Android 11+ com suporte a Vulkan). Talvez seja necessário permitir a instalação de fontes desconhecidas (ou **Instalar via USB** em aparelhos HyperOS/MIUI).
2. Abra o app **ZeroGravity Android** e toque em **`SELECIONAR ISO / RVZ`** para apontar para sua própria cópia do disco (`.iso`, `.rvz`, `.wbfs`, `.gcm` ou `.dol`).
   - O aplicativo salva o caminho do arquivo selecionado para não precisar selecioná-lo ou copiá-lo novamente nas próximas execuções.
3. Opcionalmente, toque em **`CONFIGURAÇÕES`** para ajustar resolução, backend gráfico, proporção, posição/tamanho dos botões na tela ou remapear seu controle físico.
4. Toque em **`RODAR JOGO`**. Durante a partida, toque no **ícone de engrenagem** no canto superior direito (ou aperte **Voltar**) para abrir o **Menu rápido** (Save States, mostrar/ocultar controles, editar botões ou voltar às configurações).
5. Para fazer backup ou restaurar seus saves, use **`EXPORTAR SAVE (.ZIP)`** e **`IMPORTAR SAVE (.ZIP)`** na tela inicial.

## Problemas conhecidos

- **Engasgos pontuais de áudio e notificações:** em GPUs Mali, efeitos novos podem causar microengasgos na primeira passagem enquanto o shader é compilado (reduzidos nas execuções seguintes pelo `GFX_SHADER_CACHE` e pelo `VBI Skip`). Notificações flutuantes (*heads-up*) com desfoque do sistema podem causar queda momentânea de FPS durante a exibição do banner — recomenda-se ativar o bloqueio de notificações no **Modo Jogo / Game Turbo** do aparelho.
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

# 2. Gerar APK Release assinado (ou assembleDebug para depuração)
cd android
gradle assembleRelease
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
