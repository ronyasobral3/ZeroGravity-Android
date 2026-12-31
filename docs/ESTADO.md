# Estado do projeto
- Atualizado em: 2026-12-31
- Commit do SR-Source: 2255352843855fbf41644bbd3f01aa1be92c2ee3 (branch `android-mvp`)
- Máquina (CPU, GPU, RAM): Windows 64-bit (VS 18 Community / JDK / Android SDK 35)
- Celular (modelo, chip, Android): 23117RA68G (emerald_global), MT6789 (mt6789), Android 16 (`arm64-v8a`)
- Tarefa atual: **Release `v1.0.0` compilada e instalada no aparelho (`8,46 MB`, R8, 0 avisos)** — arquitetura modular (13 módulos Kotlin + `MainActivity.kt` reduzido em ~1.300 linhas), `OnBackInvokedCallback`, `R8/ProGuard`, **Rumble** com intensidade/teste, **Gamepad Hotkeys**, **Pausa inteligente de áudio**, modo **`20:9 / Cheia`**, **MSAA**, **Texturas HD (.zip)** e **Patches Gecko (.ini)**
- Bloqueio atual: nenhum
- Próximo passo: Commit local + push/tag/release `v1.0.0` no GitHub (quando aprovado pelo desenvolvedor)

## Tarefas
| ID | Status | Log | Observações |
|---|---|---|---|
| T0 | concluído | - | `cl`, `link` (MSVC 14.51.36231 / VS 18 Community), `cmake 3.22.1`, `ninja 1.10.2`, `python3 3.13.2`, `git 2.45.2` |
| T1 | concluído | [T1.log](file:///d:/GitHub/OUTROS/PORT/logs/T1.log) | Clone recursivo concluído no commit `2255352`, branch `android-mvp` |
| T2 | concluído | [T2.log](file:///d:/GitHub/OUTROS/PORT/logs/T2.log) | `dolrecomp.exe`, `moderngekko-run.exe` e `SR-Source.exe` (v0.4.1) compilados com sucesso (1744 alvos) |
| T3 | concluído (extração) | - | Disco extraído em `<user_dir>/games/<GAME_ID>` (`sys/`, `files/`, `disc/`) |
| T4 | concluído | [T4.log](file:///d:/GitHub/OUTROS/PORT/logs/T4.log) | `recompile.sh` gerou 189 chunks (`src/recompiled/<GAME_ID>/chunks/*.c`) e `recomp.stamp`; 0 `unknown`, sem `suspicious` |
| T5 | concluído (Windows) | [T5.log](file:///d:/GitHub/OUTROS/PORT/logs/T5.log) | Módulo nativo compilado (`quick`) e staged em `build/chassis/` e `build/game-quick/stage/`. Nota: alvo `preflight` existe apenas em `if(UNIX)` no `src/platform/CMakeLists.txt` |
| T6 | concluído | [T6.log](file:///d:/GitHub/OUTROS/PORT/logs/T6.log) | `cpu core: StaticRecomp`, módulo carregado (`entry=0x8000403C`), corrida completa finalizada |
| T7 | concluído | [T7_build.log](file:///d:/GitHub/OUTROS/PORT/logs/T7_build.log) | `release` (`-O2`) em Pista 1 (personagem padrão): `StaticRecomp` 26/19 FPS vs `JIT64` 60/60 FPS |
| T8 | concluído | [T8.log](file:///d:/GitHub/OUTROS/PORT/logs/T8.log) | `ok=189 falha=0` com NDK `27.0.12077973` (`--target=aarch64-linux-android30 -std=c11 -O1`, `-DDOLRECOMP_CPU_HEADER="core/cpu.h"`, includes de `<GAME_ID>` e `GXRuntime/include`) |
| E1-A | concluído (build libs) | [etapa1_dolphin_android_build.log](file:///d:/GitHub/OUTROS/PORT/logs/etapa1_dolphin_android_build.log) | `libcore.a` (`JitArm64`), `libvideovulkan.a`, `libvideoogl.a`, `libaudiocommon.a`, `libinputcommon.a`, `libdiscio.a`, `libuicommon.a`, `libandroidcommon.a`, `libcommon.a` compilados para `arm64-v8a`. Nota: `AchievementAdapter.cpp` exige `USE_RETRO_ACHIEVEMENTS=ON` |
| E1-PoC | concluído | [etapa1_jit_poc_run.log](file:///d:/GitHub/OUTROS/PORT/logs/etapa1_jit_poc_run.log) | `etapa1_jit_poc` (16,2 MB stripped) rodou `main.dol` com **`JITARM64`** no `23117RA68G` (`MT6789`, Android 16) por 3s: `pc` avançou de `0x8000403C` → `0x800DD280`, atingiu **494.870.022 ticks** (pico de +217,9M ticks em 0,25s ≈ **871 MHz** emulados entre `t=0.50s` e `t=0.75s`). Crash apenas no shutdown (`GCAdapter::Shutdown` sem `JavaVM*`) |
| E2 | concluído (boot Vulkan) | [etapa2_vk_test.log](file:///d:/GitHub/OUTROS/PORT/logs/etapa2_vk_test.log) | APK `com.zgandroid.port` (11,16 MB, `arm64-v8a`, `libzgandroid.so` 16,48 MB alinhado a 16 KB) bootou `<disco>.rvz` com **`JITARM64 DC` + `Vulkan`** no `23117RA68G` (`2400x1080`): **59,99 FPS** na tela de aviso do Wii, **43–46 FPS** na abertura/cutscene, **47,8 bilhões de ticks** (~729 MHz = 100% clock real) sem crash após evitar duplo `ANativeWindow_release` e desativar `GFX_BACKEND_MULTITHREADING` |
| E3 | concluído | [etapa3_test.log](file:///d:/GitHub/OUTROS/PORT/logs/etapa3_test.log) | **60/59 FPS estáveis em corrida**, controle externo e **analógico virtual circular** OK, save persistente OK (`user/Wii/title/00010000/<TITLE_ID_HEX>`), `onPause`/`onResume` OK, ícone `icon.jpg` + tela inicial (`SELECIONAR ISO / RVZ` + `RODAR JOGO` com rota salva) instalados e verificados |
| E4 | concluído (validação `StaticRecomp` ARM64 + renomeação) | - | Otimizações aplicadas na Mali (`AUDIO_LATENCY=60`, `AUDIO_BUFFER_SIZE=160`, `SHADER_CACHE=true`, hacks EFB/XFB); ocultação automática dos botões virtuais ao usar controle externo; módulo `StaticRecomp` ARM64 `-O2` (189 chunks, 70,4 MB stripped) compilado e testado localmente no `23117RA68G` (`mod_active=1`, `StaticRecompIdlePC=0x80059F08`): **~17,7 FPS médio / 15,4 FPS mín (26%–35% speed)** em corrida real. Módulo local removido; app/pacote/docs renomeados para `ZeroGravity-Android` (`com.zerogravity.android`) |

## Desempenho
| Data | Preset | Modo | Pista | FPS médio | FPS mínimo |
|---|---|---|---|---|---|
| 2026-12-27 | quick | StaticRecomp | Pista 1 | 26 | 19 |
| 2026-12-27 | release | StaticRecomp | Pista 1 | 26 | 19 |
| 2026-12-27 | release | JIT64 | Pista 1 | 60 | 60 |
| 2026-12-27 | Android E3 | JITARM64 DC + Vulkan (`23117RA68G` / `MT6789`) | Corrida (teste manual) | 60 | 59 |
| 2026-12-27 | Android E4 | StaticRecomp ARM64 `-O2` + Vulkan (`23117RA68G` / `MT6789`, `mod_active=1`) | Corrida (log `[perf]` ADB) | 17,7 | 15,4 |
| 2026-12-27 | Android Release | JITARM64 DC + Vulkan (`23117RA68G`, `app-release.apk` assinado) | Corrida + telemetria (PSS 993 MB, bat. 38,6 °C, 0 erros) | 56,8 | 51,3 |
| 2026-12-28 | Android v0.3.0 (baseline CSV) | JITARM64 + Vulkan 1x (`CPU 100%`, sem VBI Skip/ADPF, 161 s) | Corrida (`18,6%` com `speed < 95%`, `max_speed` 106,5%, 37,0 °C) | 58,5 | 38,5 |
| 2026-12-28 | Android v0.4.0 (A/B CSV) | JITARM64 + Vulkan 1x (`CPU 100%`, `VBI Skip` + `ADPF` + otim., 248 s) | Corrida (`0,0%` com `speed < 95%`, `speed` 98–100%, `VPS` 59,9, `max_speed` 114,7%, 35,3–37,1 °C; queda isolada a 36,9 FPS durante notificação heads-up) | 58,7 | 36,9 |

## Regressão por Release (`R1`–`R6`)
| Release / Build | Data | Aparelho | R1 (Menu/SAF) | R2 (Corrida) | R3 (GC/GD) | R4 (Áudio) | R5 (Save) | R6 (FPS) |
|---|---|---|---|---|---|---|---|---|
| `v0.7.0` | 2026-12-28 | `23117RA68G` | OK | OK | OK | OK | OK | OK (~58,7 FPS) |
| `v0.8.0` | 2026-12-31 | `23117RA68G` | OK | OK | OK | OK | OK | OK (R8 + Rumble) |
| `v1.0.0` | 2026-12-31 | `23117RA68G` | OK | OK | OK | OK | OK | OK (20:9 + Hotkeys + Mods + R8) |

## Decisões
- 2026-12-31: Plano de desenvolvimento atualizado para **v3** em `MVP_Zero_Gravity_Android.md`, alinhado à arquitetura real (`JITARM64` + `v0.7.0`) e ao roadmap `v0.7.0` → `v1.0.0` (Blocos C e D + fechamento das Etapas 4 e 6).
- 2026-12-27: Estrutura do projeto criada dentro de `d:\GitHub\OUTROS\PORT\` (`ZG=/d/GitHub/OUTROS/PORT`) em vez de `C:\dev\zg\`.
- 2026-12-27: Disco próprio do usuário armazenado localmente em pasta ignorada pelo Git (`meu disco do jogo/`).
- 2026-12-27: Removidas menções a marcas, nomes de código e siglas do jogo original nos arquivos versionados.
- 2026-12-27: **Decisão Seção 7 (MVP → Etapa 1):** priorizar **`JitArm64`** na Etapa 1, pois `StaticRecomp` atingiu 26/19 FPS no PC (`release` `-O2`) contra 60/60 FPS do `JIT64`.
- 2026-12-27: **Decisão pós-teste `StaticRecomp` no celular:** após confirmar `17,7 / 15,4 FPS` (`~30% speed`) no `StaticRecomp` ARM64 `-O2` diretamente no `23117RA68G` contra `60 / 59 FPS` no `JITARM64`, manter o foco em `JITARM64` e renomear projeto, app, pacote (`com.zerogravity.android`) e documentação para **`ZeroGravity-Android`** para deixar explícito que não se trata de recompilação estática.

- 2026-12-28: **Direção de produto confirmada (Launcher dedicado):** manter o ZeroGravity Android enxuto e focado no jogo-alvo (1 disco no Launcher, presets afinados para corrida/desempenho, sem inflar para biblioteca multi-jogos genérica), incorporando apenas melhorias que beneficiam diretamente o gameplay — como **leitura direta SAF sem cópia** (`ContentBridge`) e refatoração modular.

## Tarefas futuras (Escopo focado — Launcher dedicado)
- **Fase 1 (`v0.6.0`) — concluída:** Perfis de entrada (padrão GameCube puro), *Audio Stretching* + volume/latência, `AXIS_BRAKE`/`AXIS_GAS` + *deadzone* + vibração tátil, botões opcionais no HUD (`Z`, `D-Pad`, `C-Stick`) e Memory Card GC (`GCI Folder`).
- **Fase 2 (`v0.7.0`) — concluída:** Perfis de precisão gráfica, modo de shaders / anisotrópico / widescreen hack / VSync, Fast-Forward `2x` e Reset no Menu Rápido, confirmação ao sobrescrever Save State + Auto-Save, pílula de telemetria nativa + interruptor/exportação de CSV, `Host_Error()` via JNI, `onDestroy()` não bloqueante, Vulkan `required="false"` e **leitura direta SAF Zero-Cópia (`ContentBridge.kt`)**.
- **Próximas melhorias opcionais (manutenção e polimento):**
  - Modularizar `MainActivity.kt` em componentes menores (`ui/` e `core/`) e migrar `onBackPressed`/`startActivityForResult` para `OnBackPressedDispatcher`/`ActivityResultContracts`.
  - Habilitar R8/ProGuard em Release com regras `keep` para JNI (`MainActivity` e `ContentBridge`).
  - Investigar suporte opcional a drivers Vulkan customizados (Adreno / Turnip) para aparelhos Snapdragon.
