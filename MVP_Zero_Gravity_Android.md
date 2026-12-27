# ZeroGravity-Recomp (Android): plano de execução (v2)

Documento para uma pessoa **ou** um agente de IA conduzir o projeto do zero, no Windows.

## 0. Como usar este documento

1. Leia as seções 1 a 4 antes de executar qualquer comando.
2. Execute as tarefas da seção 6 **em ordem**. Não avance sem cumprir o "Pronto quando".
3. Registre cada resultado em `docs/ESTADO.md` (modelo na seção 10).
4. Ao retomar o trabalho, leia `docs/ESTADO.md` primeiro.

### 0.1 Regras para o agente de IA

- Trabalhe em uma tarefa por vez, no branch `android-mvp`.
- Antes de usar um script, alvo ou opção, leia o arquivo que o define. O upstream muda rápido.
- Não invente caminhos, flags, resultados ou medições. Se não executou, escreva "não testado".
- Ao falhar: guarde o log, identifique o **primeiro** erro, formule uma hipótese e mude uma coisa por vez.
- Depois de 3 tentativas sem avanço, pare e relate: comando, erro, tentativas e próxima hipótese.
- Peça aprovação antes de: apagar pastas, instalar software, atualizar submódulos para outra revisão, fazer `push` ou publicar qualquer coisa.
- Nunca faça commit de arquivos do jogo, código gerado, módulos compilados ou saves.
- A escolha de CPU core (seção 7) e a mudança de escopo são decisões do responsável humano.

## 1. Objetivo

Rodar o título alvo (Wii, NTSC-U, `<GAME_ID>`) como app Android ARM64, gerado por cada usuário a partir do próprio disco.

**Pergunta do MVP:** o código recompilado roda bem o bastante no PC e o projeto tem um caminho viável para ARM64?

| Dentro do MVP | Fora do MVP |
|---|---|
| Build no Windows | APK |
| Corrida completa em JIT64 e StaticRecomp | Toque e giroscópio |
| Medição de desempenho | Online e mods |
| Compilação do código gerado para ARM64 | Título anterior e 32-bit |

## 2. Contexto técnico

Fluxo: `main.dol` (PowerPC) → **DolRecomp** → código C → módulo nativo, carregado pelo **ModernGekko** (runtime derivado do Dolphin), que fornece gráficos, áudio, entrada e serviços do Wii.

Verificado no código ou na documentação do SR-Source (commit `2255352`):

- Licença GPL-3.0.
- Build no Windows: Git Bash dentro do ambiente do Visual Studio 2022 x64 (`.github/workflows/release.yml`).
- Os downloads oficiais usam JIT64, que é x86-64.
- O modo StaticRecomp existe, mas o README o descreve como bem mais lento no hardware de referência.
- Não há build Android suportado.
- O Dolphin incluído no runtime tem `Source/Android/` e o `JitArm64`.

**Hipóteses ainda não testadas:**

- H1: o build funciona na sua máquina com os passos abaixo.
- H2: o código gerado compila para AArch64.
- H3: o ModernGekko pode ser compilado para Android aproveitando o suporte do Dolphin.
- H4: algum núcleo de CPU atinge velocidade jogável em um celular.

Referências secundárias:

- Projetos secundários de referência (port anterior em Android com MPL-2.0 e port Windows do mesmo título) podem ser consultados apenas para UX de toque, instalador e comparação de comportamento.

## 3. Pré-requisitos

| Item | Observação |
|---|---|
| Windows 10/11 64-bit | |
| Visual Studio 2022 | carga "Desenvolvimento para desktop com C++" |
| Git for Windows | fornece o Git Bash |
| Python 3 | disponível como `python` |
| CMake 3.22+ e Ninja | `winget install Ninja-build.Ninja` |
| Android Studio | NDK, CMake e Platform-Tools |
| Disco do jogo | sua cópia, em ISO, WBFS ou RVZ |
| Celular ARM64 com Vulkan | necessário a partir da Etapa 1 |
| Espaço em disco | sugestão: 30 GB ou mais |

## 4. Estrutura do projeto

```
C:\dev\zg\
├── SR-Source\                  # upstream, branch android-mvp
│   ├── external\ModernGekko\   # runtime (submódulo)
│   ├── src\recompiled\         # gerado do jogo: privado
│   ├── game_assets\            # arquivos do jogo: privado
│   ├── tools\                  # scripts oficiais
│   └── build\                  # chassis, game-quick, game
├── android\                    # app Gradle (Etapa 2)
├── scripts\env.sh              # ambiente do Git Bash
├── docs\ESTADO.md              # memória do projeto
└── logs\                       # um arquivo por execução
```

Use caminhos curtos, sem acentos nem espaços.

## 5. Ambiente

Abra o **x64 Native Tools Command Prompt for VS 2022** e rode:

```bat
"C:\Program Files\Git\bin\bash.exe" -i
```

Na primeira vez:

```bash
git config --global core.longpaths true
mkdir -p /c/dev/zg/{scripts,docs,logs} ~/bin
printf '#!/bin/sh\nexec python "$@"\n' > ~/bin/python3 && chmod +x ~/bin/python3

cat > /c/dev/zg/scripts/env.sh <<'EOF'
export PATH="$(dirname "$(which cl)"):$HOME/bin:$PATH"
export CC=cl CXX=cl
export ZG=/c/dev/zg
export GAME="$(cygpath -m "$LOCALAPPDATA")/sr-source/games/<GAME_ID>"
set -o pipefail
EOF
```

Em **todo** terminal novo:

```bash
source /c/dev/zg/scripts/env.sh
```

## 6. Tarefas do MVP

### T0. Conferir o ambiente

```bash
which cl link cmake ninja python3 git
python3 --version && cmake --version && ninja --version
```

**Pronto quando:** tudo responde e `link` aponta para o Visual Studio, não para `/usr/bin/link`.

### T1. Clonar

```bash
cd $ZG
git clone --recursive https://github.com/KnivesDevilish/SR-Source.git
cd SR-Source
git submodule update --init --recursive --force
git switch -c android-mvp
git rev-parse HEAD
```

**Pronto quando:** os submódulos existem e o commit está anotado no `ESTADO.md`. Se for diferente de `2255352`, releia o README e o `release.yml`.

### T2. Compilar ferramentas e launcher

```bash
cd $ZG/SR-Source
bash tools/build_tools.sh --chassis 2>&1 | tee $ZG/logs/T2.log
```

Compila o Dolphin, por isso é demorado.

**Pronto quando:** existem `build/dolrecomp/dolrecomp.exe` e `build/chassis/SR-Source.exe`.

### T3. Extrair o jogo e criar a referência

```bash
(cd build/chassis && ./SR-Source.exe)
```

**Manual:** em **Game Files**, extraia o disco. Depois jogue uma corrida com o núcleo JIT64.

**Pronto quando:** `ls "$GAME"` mostra `sys/` e `files/`, e a corrida terminou. Anote pista, personagem e FPS.

### T4. Gerar o código recompilado

```bash
ASSETS_DIR="$GAME" bash tools/dolrecomp/recompile.sh 2>&1 | tee $ZG/logs/T4.log
```

**Pronto quando:** existem `src/recompiled/<GAME_ID>/chunks/*.c` e `recomp.stamp`. Procure no log por `suspicious` e `unknown`.

### T5. Compilar o módulo e validar

```bash
cmake --preset quick -DSRZGS_GAME_ROOT="$GAME"
cmake --build --preset quick 2>&1 | tee $ZG/logs/T5.log
cmake --build --preset quick --target srzgs_preflight
```

O preflight só faz sentido **depois** do build: ele exige o código gerado, o módulo e o runner.

**Pronto quando:** o build termina e o preflight mostra `ready`.

### T6. Rodar em StaticRecomp

```bash
MODERNGEKKO_STATICRECOMP=1 cmake --build --preset quick --target srzgs_run 2>&1 | tee $ZG/logs/T6.log
```

**Pronto quando:** o log mostra o núcleo `staticrecomp` na linha `cpu core:` e uma corrida termina.

Se o jogo não abrir, isole o problema rodando sem o módulo:

```bash
cmake --build --preset quick --target srzgs_run_baseline
```

Se a referência funciona e T6 não, o problema está no módulo ou na recompilação.

### T7. Medir desempenho

```bash
cmake --preset release -DSRZGS_GAME_ROOT="$GAME"
cmake --build --preset release
MODERNGEKKO_STATICRECOMP=1 cmake --build --preset release --target srzgs_run
MODERNGEKKO_STATICRECOMP=0 cmake --build --preset release --target srzgs_run
```

Mesma pista, personagem e resolução. Faça 3 corridas por modo e anote FPS médio e mínimo.

**Pronto quando:** a tabela do `ESTADO.md` está preenchida para os dois modos.

### T8. Compilar o código gerado para ARM64

```bash
NDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk/ndk/<versao>"   # veja com ls
CLANG="$NDK/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe"
mkdir -p build/arm64-check
ok=0; falha=0
for f in src/recompiled/<GAME_ID>/chunks/*.c; do
  if "$CLANG" --target=aarch64-linux-android30 -O1 -c -I src/recompiled/<GAME_ID> \
       "$f" -o "build/arm64-check/$(basename "${f%.c}").o" 2>>$ZG/logs/T8.log
  then ok=$((ok+1)); else falha=$((falha+1)); fi
done
echo "ok=$ok falha=$falha"
```

Se faltar header, ache com `find external -name <arquivo>.h` e acrescente `-I`. Confira também as flags usadas em `build/game-quick/build.ninja`.

**Pronto quando:** `falha=0`, ou cada tipo de erro está documentado. Compilar não prova que o jogo roda.

## 7. Ponto de decisão

| Resultado | Próximo passo |
|---|---|
| T2 a T6 falham | corrigir o build no PC ou abrir issue no upstream |
| StaticRecomp jogável e T8 sem falhas | Etapa 1, comparando as duas opções |
| StaticRecomp lento | priorizar o JIT ARM64 |
| T8 com falhas | corrigir a geração no DolRecomp ou priorizar o JIT ARM64 |

"Jogável" para este projeto: 30 FPS estáveis ou mais no PC com folga. É uma meta proposta, ajustável. Um PC rápido não garante o mesmo no celular.

## 8. Etapas depois do MVP

### Etapa 1: prova de conceito em ARM64
- **A. JitArm64:** tentar compilar o ModernGekko para Android usando o suporte do Dolphin. Ler o `CMakeLists.txt` do runtime e `vendor/dolphin/Source/Android/`.
- **B. StaticRecomp:** adaptar o módulo e medir os gargalos (`tools/profile.sh`).
- **Teste:** um binário inicializa o runtime no aparelho e registra o erro ou o primeiro quadro.
- **Pronto quando:** há uma opção escolhida, com os números que a justificam.

### Etapa 2: boot no Android
- App em `android/`, somente `arm64-v8a`, superfície Vulkan, logs no `logcat`.
- Teste:
  ```bash
  adb install -r app-debug.apk
  adb logcat -c && adb logcat > $ZG/logs/android.log
  ```
- **Pronto quando:** o app chega ao menu do jogo.

### Etapa 3: jogo completo
- Áudio, controle físico, saves, acesso a arquivos, pausa e retorno.
- **Pronto quando:** uma corrida termina com som e o save sobrevive ao fechamento.

### Etapa 4: desempenho
- Começar em resolução 1x. Meta: 30 FPS estáveis, depois 60.
- **Pronto quando:** 30 minutos seguidos sem queda grave em 2 aparelhos, com FPS, temperatura e memória anotados.

### Etapa 5: toque e instalador
- Botões virtuais e instalador que usa o disco do próprio usuário.
- **Pronto quando:** outra pessoa instala em um PC limpo seguindo só a documentação.

### Etapa 6: conclusão
- Todas as pistas, campanhas e modos.
- **Pronto quando:** campanha completa sem travamentos, save íntegro e instalação reproduzível.

## 9. Testes de regressão

Repita após cada mudança relevante:

| ID | Teste | Esperado |
|---|---|---|
| R1 | Abrir até o menu | sem erro |
| R2 | Uma corrida na mesma pista | termina |
| R3 | Gravity Control e Gravity Dive | respondem |
| R4 | Música, efeitos e vozes | sem falhas audíveis |
| R5 | Salvar, fechar e reabrir | progresso mantido |
| R6 | FPS comparado ao último registro | queda menor que 10% |

## 10. Modelo de `docs/ESTADO.md`

```markdown
# Estado do projeto
- Atualizado em:
- Commit do SR-Source:
- Máquina (CPU, GPU, RAM):
- Celular (modelo, chip, Android):
- Tarefa atual:
- Bloqueio atual:
- Próximo passo:

## Tarefas
| ID | Status | Log | Observações |

## Desempenho
| Data | Preset | Modo | Pista | FPS médio | FPS mínimo |

## Decisões
- data: decisão e motivo
```

## 11. Problemas prováveis

| Sintoma | Verificar |
|---|---|
| `LNK` estranho ou `link: extra operand` | `link` do Git na frente do MSVC: recarregar `env.sh` |
| `python3 is needed` | o atalho em `~/bin` e o `PATH` |
| Caminho longo demais | `core.longpaths` e a pasta `C:\dev\zg` |
| `main.dol differs` | rodar T4 e T5 de novo |
| Módulo rejeitado | recompilar ferramentas e módulo na mesma revisão |
| Tela preta | testar `srzgs_run_baseline` e trocar Vulkan/OpenGL |

## 12. Legal e colaboração

- Use apenas sua própria cópia do jogo.
- Não publique arquivos do jogo, código gerado, módulos nem APKs que os contenham.
- Código derivado do SR-Source segue a GPL-3.0. Verifique a compatibilidade antes de trazer código de outro projeto.
- Fale com o autor do SR-Source antes da Etapa 2, para evitar trabalho duplicado.

## 13. Prompt inicial sugerido para o agente

```
Leia MVP_Zero_Gravity_Android_v2.md e docs/ESTADO.md (se existir).
Siga as regras da seção 0.1. Execute a próxima tarefa pendente,
mostre os comandos e o resultado, atualize o ESTADO.md e pare.
```
