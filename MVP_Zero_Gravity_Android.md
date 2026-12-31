# ZeroGravity-Android: plano de desenvolvimento (v3)

Documento de referência para conduzir a evolução e manutenção do **ZeroGravity-Android** no Windows.

## 0. Como usar este documento

1. Ao retomar o trabalho, leia [docs/ESTADO.md](docs/ESTADO.md) primeiro.
2. Execute uma tarefa/bloco por vez e valide o build antes de avançar.
3. Registre resultados, medições e decisões em [docs/ESTADO.md](docs/ESTADO.md).

### 0.1 Regras para o agente de IA

- Trabalhe em uma tarefa por vez.
- Antes de usar um script, alvo ou opção, leia o arquivo que o define.
- Não invente caminhos, flags, resultados ou medições. Se não executou, escreva "não testado".
- Ao falhar: guarde o log, identifique o **primeiro** erro, formule uma hipótese e mude uma coisa por vez.
- Depois de 3 tentativas sem avanço, pare e relate: comando, erro, tentativas e próxima hipótese.
- Peça aprovação antes de: apagar pastas, instalar software, atualizar submódulos para outra revisão, fazer `push` ou publicar qualquer coisa.
- Nunca faça commit de arquivos do jogo, código gerado, módulos compilados ou saves.
- Mudanças de escopo ou arquitetura são decisões do responsável humano.

## 1. Objetivo e Direção de Produto

Rodar o título alvo (Wii, NTSC-U) como app **Android ARM64** (`arm64-v8a`, API 30+, alinhado a 16 KB) em um **launcher dedicado**, enxuto e afinado para desempenho/corrida, usando a cópia legítima fornecida pelo próprio usuário via SAF Zero-Cópia.

### Decisão arquitetural consolidada (MVP → v0.7.0)
- **Núcleo adotado:** Dolphin **`JITARM64` + `Vulkan` (fallback OpenGL ES) + `Cubeb`** (GPL-3.0).
- **Por que não `StaticRecomp`:** compilado e medido no PC (`26/19 FPS` vs `60/60 FPS` no `JIT64`) e diretamente no celular ARM64 `-O2` (`~17,7/15,4 FPS` vs `60/59 FPS` no `JITARM64`). O projeto foi renomeado para **ZeroGravity-Android** para refletir explicitamente o uso do `JITARM64`.

## 2. Pré-requisitos e Build (Windows)

| Item | Observação |
|---|---|
| Windows 10/11 64-bit | PowerShell |
| Android SDK | `platforms/android-35`, `build-tools/35.0.0`, `ndk/27.0.12077973`, `cmake/3.22.1` |
| JDK 17+ / 21 e Gradle 8.9 | Build do app em `android/` |
| Runtime local (`SR-Source/`) | Bibliotecas estáticas `arm64-v8a` compiladas (ignorado pelo Git) |
| Disco do jogo | Cópia legítima em `.rvz`, `.iso`, `.wbfs`, `.gcm` ou `.dol` (privado) |
| Celular ARM64 | Android 11+ (`arm64-v8a`) com Vulkan ou OpenGL ES |

### Comandos principais

```powershell
# 1. Recompilar libzgandroid.so (apenas se alterar C++/JNI)
.\scripts\build_android_native.ps1

# 2. Compilar APK (Debug ou Release assinado)
cd android
gradle assembleDebug
gradle assembleRelease
```

## 3. Estrutura do repositório

```text
d:\GitHub\OUTROS\PORT\
├── android\                    # App Android (Gradle + Kotlin + JNI native_bridge.cpp)
├── scripts\                    # Scripts de build nativo e ambiente
├── docs\
│   ├── ESTADO.md               # Memória viva do projeto, medições e regressões
│   └── prototipe\              # Design system e protótipos de UI
├── logs\                       # Logs de build, execução e CSVs de telemetria
├── SR-Source\                  # Runtime upstream (local, ignorado pelo Git)
├── MVP_Zero_Gravity_Android.md # Este plano (v3)
└── README.md                   # Documentação pública do projeto
```

## 4. Histórico de fases concluídas

- **MVP (`T0`–`T8`) — concluído:** ambiente Windows, clone do `SR-Source` (`2255352`), build das ferramentas, geração dos 189 chunks, comparação `StaticRecomp` vs `JIT64`, e cross-compile ARM64 (`ok=189 falha=0`).
- **Etapa 1 (PoC ARM64) — concluída:** libs do Dolphin compiladas para `arm64-v8a` e PoC `JITARM64` validado no aparelho (`23117RA68G`).
- **Etapa 2 (Boot Android) — concluída:** APK `arm64-v8a` com Vulkan inicializando o jogo a ~60 FPS.
- **Etapa 3 (Jogo completo) — concluída:** áudio Cubeb, controles virtuais/físicos, saves persistentes e ciclo de vida (`onPause`/`onResume`).
- **Etapa 5 (Toque e acesso ao disco) — concluída:** HUD customizável com editor visual, perfis de entrada (padrão GameCube puro) e leitura direta SAF Zero-Cópia (`ContentBridge`).
- **Releases `v0.1.0` → `v0.7.0` — concluídas:** UI *Electric Indigo & Carbon* bilíngue (`PT-BR`/`EN`), 3 slots visuais de Save State (`PixelCopy`) + Auto-Save, Fast-Forward `2x`, Reset, telemetria nativa + CSV, `Host_Error()` via JNI e blindagem de estabilidade.

## 5. Roadmap consolidado (`v0.7.0` → `v1.0.0`)

### Bloco C: Refatoração modular do `MainActivity.kt` (concluído)
- 13 módulos coesos extraídos em `com.zerogravity.android` (`AppPreferences`, `AudioFocusHelper`, `DeviceTelemetryHelper`, `EditorControlsOverlay`, `GameFileHelper`, `GamepadHotkeyHandler`, `GamepadRemapOverlay`, `InGameMenuOverlay`, `ModImportHelper`, `RumbleController`, `StateSlotsOverlay`, `StateThumbHelper`, `VirtualControls`), preservando 100% das assinaturas JNI (`native*`).

### Bloco D: Modernização Android 16+ e Otimização de Release (concluído)
- `OnBackInvokedCallback` (API 33+, `enableOnBackInvokedCallback="true"`), zero dependências AndroidX externas e `R8/ProGuard` (`isMinifyEnabled` + `isShrinkResources` + `proguard-rules.pro` com `-keep` JNI), compilando com **0 avisos** e reduzindo o APK para **8,46 MB**.

### Recursos de `v1.0.0` (concluídos)
- **Rumble do jogo** no celular e controles Bluetooth/USB (Android 12+), com barra de intensidade (`20%–100%`) e botão de teste.
- **Gamepad Hotkeys** (`SELECT+START`/`L3+R3` Menu, `SELECT+R1` Quick Save, `SELECT+L1` Quick Load, `SELECT+Y` 2x, `B` voltar) + toast HUD.
- **Pausa inteligente de áudio** (`AudioFocus` + `ACTION_AUDIO_BECOMING_NOISY`).
- **Proporção `20:9 / Cheia`** edge-to-edge, **Anti-Aliasing MSAA (`Off`/`2x`/`4x`)**, **Pacotes de Texturas HD (`.zip`)** e **Patches / Códigos Gecko (`.ini`)**.

### Evolução futura (pós-`v1.0.0`, opcional)
- Testar estabilidade em um 2º aparelho (Snapdragon) e investigar drivers Vulkan customizados (Adreno / Turnip).

## 6. Testes de regressão

Repetir antes de cada release e registrar o resultado em [docs/ESTADO.md](docs/ESTADO.md):

| ID | Teste | Esperado |
|---|---|---|
| R1 | Abrir até o menu (via SAF Zero-Cópia) | sem erro |
| R2 | Uma corrida na mesma pista | termina estável |
| R3 | Gravity Control e Gravity Dive | respondem corretamente |
| R4 | Música, efeitos e vozes | sem falhas audíveis |
| R5 | Salvar (in-game + Save State), fechar e reabrir | progresso mantido |
| R6 | FPS comparado ao último registro | queda menor que 10% |

## 7. Legal e colaboração

- Use apenas sua própria cópia do jogo.
- Não publique arquivos do jogo, código gerado, módulos nem APKs que os contenham.
- Código derivado do Dolphin / SR-Source segue a **GPL-3.0**.

## 8. Prompt inicial sugerido para o agente

```text
Leia MVP_Zero_Gravity_Android.md e docs/ESTADO.md.
Siga as regras da seção 0.1. Execute a próxima tarefa pendente,
mostre os comandos e o resultado, atualize o ESTADO.md e pare.
```
