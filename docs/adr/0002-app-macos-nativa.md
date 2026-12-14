# ADR 0002 — App macOS nativa: SwiftUI sobre um framework Kotlin/Native

> Nota (14/12/2026): o auto-update e a ligação ao servidor Kodeline saíram da app. O que este
> registo diz sobre eles (publicação, stg, `--check-updates`) fica como história.

**Estado:** aceite e revisto em 04/10/2026: o macOS nativo passa a desenhar a mesma UI Compose (Material 3) em Kotlin/Native, em vez de SwiftUI (ver "Revisão"); translucidez em 09/10/2026 (ver "Translucidez" e o ADR 0003) · **Data:** 2026-10-03

## Contexto

A app de macOS é Compose Desktop numa JVM, empacotada pelo jpackage. O `.app` ocupa 196 MB: 79 MB
são o runtime Java 21 e 116 MB são 113 JARs. Quem a usa sente quatro coisas:

- o arranque é lento;
- gasta muita memória;
- é grande;
- não parece uma app de Mac.

O Compose Multiplatform não tem target nativo oficial para desktop: a documentação diz que corre
na JVM. Os caminhos nativos que existem são experimentais. O GraalVM Native Image com o AWT
linkado ainda falha na barra de título e no redimensionamento. O Compose sobre SDL3 é um projeto
da comunidade.

## Decisão

- **UI:** uma app **SwiftUI**, só para macOS (`macos/`).
- **Partilhado em Kotlin:** o domínio, a aplicação e, a partir da Fase 2, a apresentação
  (ViewModels, textos pt/en, reducers). Compilam para `macosArm64` no framework `KodelineKit`
  (módulo `:apple`), com o SKIE para a interop: `sealed` passa a `enum` Swift, `Flow`/`StateFlow` a
  `AsyncSequence` e `suspend` a `async`.
- **Windows e Linux** continuam no Compose/JVM, com os mesmos ViewModels.
- **O macOS mínimo é o 14 (Sonoma),** para usar o `@Observable` e o Swift Charts completo.
- **A troca é numa só release (2.0.0),** já com tudo: os 7 ecrãs, o wizard, a conta Kodeline e o
  grafo da rede com os três layouts. A 2.0.0 instala-se por cima da 1.x pelo auto-update atual, com
  os mesmos dados (`~/.kodeline`, base v14), o mesmo keychain e o mesmo agente.
- **O target é opt-in.** O convention `kodeline.kmp.apple` junta `macosArm64()` ao `jvm()`, só nos
  módulos partilhados; `:ui:desktop` e `:app` continuam só JVM.

## Fase 0: prova de viabilidade

`:core:logging`, `:domain` e `:application` compilaram para `macosArm64` sem mudar uma linha.

A app SwiftUI mínima (`macos/spike/`, montada com `swiftc` por `macos/spike/build.sh`):
- lê `ListSprints` e `GetPerformanceOverview` pelo `KodelineKit`, sobre repositórios em memória;
- observa um `StateFlow` como `AsyncSequence`;
- trata um `sealed interface` com `onEnum(of:)`;
- desenha a velocidade com o Swift Charts.

Medições neste Mac (M-series, macOS 27). A ferramenta mede o tempo até à primeira janela visível
do processo e o RSS 10 s depois:

| | JVM (Compose, jpackage 1.0.1) | Nativa (SwiftUI + KodelineKit) |
|---|---|---|
| Primeira janela, a frio / a quente | 2,53 s / 1,19 s | 0,58 s / 0,25 s |
| Memória (RSS aos 10 s) | 252–326 MB | 86 MB |
| Tamanho do `.app` | 196 MB | 14 MB |

**Ressalva:** a prova ainda não tem SQLite, rede, Koin nem os ecrãs todos, por isso a nativa vai
crescer. Mesmo assim, as diferenças são de várias vezes. As medições repetem-se no fim, com a app
completa.

**Notas da interop:**
- Uma `List<Int>` chega ao Swift como `[KotlinInt]`, por isso as listas de números expostas ao
  Swift precisam de `.intValue`.
- O `Either` do Arrow chega sem o tipo genérico. Os ViewModels partilhados (Fase 2) já expõem estado
  (`UiState`), e não `Either`.

## Fase 1: núcleo multiplataforma

Tudo o que a app nativa vai usar abaixo da apresentação compila para `macosArm64`, com testes nos
dois targets:

- **GitHub, GitLab e Jira:** passaram para commonMain sem mudar o comportamento.
- **Processos:** `PosixCommandRunner`, com `posix_spawn` por uma cinterop de `spawn.h`, pipes lidos
  com `poll`, timeout e a mesma resolução do PATH. A port ganhou `start(command, log)`, o
  arranque destacado que o instalador usa.
- **SQLite:** `NativeSqliteDriver` sobre o mesmo `~/.kodeline/kodeline.db`, com `journalMode =
  DELETE`. A `NativeMigrationSpec` prova que uma base v1 migra até à v14.
- **Servidor Kodeline:**
  - o cliente usa o Darwin (URLSession) e, como o `KodelineTrustManager`, só aceita certificados de
    kodeline.io (`handleChallenge`);
  - o SHA-256 vem do CommonCrypto e os ficheiros do kotlinx-io;
  - o Ed25519 passou para trás de `ReleaseSignatures`; a versão macOS (CryptoKit) chega na Fase 3;
  - a aceitação contra stg passa nos dois targets.
- **Sistema:** keychain (CLI `security`), CLIs, PATH do terminal, Homebrew, agente (launchd),
  instalador e notificações passaram para commonMain. A bandeja do Windows e o
  `EncryptedFileSecretStore` ficam na JVM.

As specs que dependem da JVM (o classpath, os ficheiros temporários do `java.nio`) ficaram em
`jvmTest`.

## Fases 2 a 6: apresentação, composition root, app, grafo e distribuição

- **Apresentação partilhada (`:ui:presentation`):** os ViewModels, os textos, os formatos, as
  notificações, o estado do wizard e os reducers servem o Compose e o SwiftUI. A língua é um
  `StateFlow`.
- **Composition root:** `:app:shared` junta o que os dois roots partilham:
  - os módulos Koin;
  - a sync e o auto-update;
  - os retries e o resolver das integrações;
  - o lock da app e o agente.

  O `AppGraph` (JVM) e o `AppleGraph` (`:apple`, `KodelineKit.framework`) só juntam os adapters da
  sua plataforma. O Ed25519 do macOS é o do CryptoKit, implementado em Swift, e aceita a assinatura
  real da 1.1.0.
- **App SwiftUI (`macos/`):** os 7 ecrãs, o wizard, a conta e as notificações, com o Swift Charts. O
  `macos/build.sh` compila sem projeto Xcode.
- **Grafo:** os layouts (hierárquico horizontal e vertical, e orgânico) estão em Kotlin, deterministas
  e com testes. O SwiftUI desenha-os num `Canvas`, com pan, zoom, arrastar nós, colapsar e pesquisa.
- **Distribuição:**
  - o `macos/build.sh --release X.Y.Z` gera o `Kodeline-X.Y.Z.dmg`, com o mesmo bundle id e
    executável da 1.x;
  - o ajudante de instalação da 1.x foi corrido contra o DMG real e troca a app JVM pela nativa;
  - no CI, um job de macOS corre os testes nativos e empacota a app, e o jpackage fica só com o
    Windows e o Linux.

**Medições finais, neste Mac.** A app completa corre sobre os dados reais (`~/.kodeline`): o
`NSHomeDirectory` ignora uma `HOME` isolada.

| | JVM (Compose, jpackage 1.0.1) | Nativa 2.0.0 (release) |
|---|---|---|
| Primeira janela, a frio / a quente | 2,53 s / 1,19 s | 0,61 s / 0,22 s |
| Memória (RSS aos 10 s) | 252–326 MB | 160 MB |
| Tamanho do `.app` / do instalador | 196 MB / — | 25 MB / 6,8 MB |

## Fase 7: a 2.0.0 em stg (04/10/2026)

- **Publicação:** `make release:publish:stg VERSION=2.0.0` publicou os três instaladores da tag
  `v2.0.0`. O `.dmg` nativo tem 7,1 MB; o da 1.1.0 tinha 135 MB.
- **Verificado:**
  - a assinatura confere com o verificador CryptoKit da app;
  - o link assinado descarrega o `.dmg` com o tamanho e o SHA-256 publicados;
  - o `.dmg` traz a app nativa (2.0.0, `io.kodeline.app`, macOS 14, arm64, assinada ad hoc);
  - o ajudante de instalação da 1.x troca a app Java por ela e reabre-a;
  - `--check-updates` corre sem janela.
- **Por fazer à mão:** instalar pela página de download e o auto-update de uma 1.x contra stg
  (passo 10 do roteiro `docs/runbooks/teste-download-desktop.md` do kodeline-api).
- **A tag `v2.0.0` está no branch `feat/macos-nativo`, não no `master`:** o `release.sh` só cria a
  tag no `master` quando ela falta. Se o branch mudar o código antes do merge, a produção deve
  publicar outra versão (2.0.1) em vez de reaproveitar a 2.0.0 de stg.

## Revisão (04/10/2026): o Material 3 também no macOS nativo

A 2.0.0 SwiftUI arrancava depressa, mas não mantinha o Material Design da app, e a ponte
Swift↔Kotlin teve um defeito grave:

- **O crash:** escolher sprints no seletor SwiftUI fazia a app cair (SIGSEGV em `bindString`, a
  partir do `SqlDelightSprintRepository.find`).
- **A causa:** o Swift devolvia ao Kotlin os ids como valores Swift, onde o Kotlin esperava a value
  class `SprintId`, e no Kotlin/Native esse cast não é verificado.

**Nova decisão:**

- **Uma só UI.** O `:ui:desktop` (Compose, Material 3) compila também para `macosArm64`. O macOS
  desenha-o nativamente, numa janela Compose aberta pelo `:apple` (`KodelineMac`). O Swift fica só
  como host: o menu, o Ed25519 do CryptoKit e o `--check-updates`.
- **O alvo macOS do Compose é experimental.** O plugin pede
  `org.jetbrains.compose.experimental.macos.enabled`. Na prova funcionaram a janela, o desenho em
  Material 3 (ícones, tema) e a escrita com acentos, por eventos de teclado. O scroll, a cópia e a
  abertura de links ficaram por experimentar à mão.
- **O Kuiver saiu.** Não tem macOS, por isso o grafo da rede passou a um `Canvas` Compose sobre os
  `NetworkLayouts`, nas duas plataformas.
- **Os ids nunca atravessam o Swift.** Com toda a UI em Kotlin, a classe de defeito do crash
  desaparece. O cenário das várias sprints foi verificado na build nova.

| | JVM 1.x | SwiftUI 2.0.0 | Compose nativo (release) |
|---|---|---|---|
| Primeira janela, a frio / a quente | 2,53 s / 1,19 s | 0,61 s / 0,22 s | 0,73 s / 0,26 s |
| Memória (RSS aos 10 s) | 252–326 MB | 160 MB | ~130 MB |
| `.app` / instalador | 196 MB / — | 25 MB / 6,8 MB | 57 MB / 20 MB |

A `v2.0.0` (em stg) tem o crash do seletor e não deve ir para produção. A `v2.0.1`, com o mesmo
crash, foi apagada (release e tag). A versão seguinte é a 2.1.0.

## Translucidez (2.2.0, 09/10/2026)

O rail e a barra de título passam a vidro do sistema, como no Finder e no Mail; o conteúdo fica
opaco. É a definição "Translucência" em Aparência, ligada por omissão, e só existe no macOS nativo
(a JVM não mostra o interruptor).

- **Sem mexer no Compose.** A janela do Compose para macOS não tem opção de transparência, mas o
  `WindowScope.window` dá o `NSWindow`, e a `CAMetalLayer` do Skiko 0.150.1 já é `opaque = false`,
  com fundo transparente. O `Translucency` (`:apple`) põe um `NSVisualEffectView` (sidebar,
  behindWindow) por baixo da vista Compose e torna a janela transparente.
- **O que falta ao Skiko:** o `SkiaLayer.update` grava cada frame sobre `clear(WHITE)`. Uma cor
  transparente não chega, por isso a UI limpa a área do vidro com `BlendMode.Clear` (`glass` no
  `App.kt`). Se o Skiko mudar esse fundo, ou passar a desenhar por uma camada offscreen, o rail
  volta a ficar opaco: ver as capturas a cada subida do Compose.
- **Acessibilidade:** com "Reduzir transparência" a janela fica opaca, também quando a opção muda
  com a app aberta. A aparência da janela (Aqua ou DarkAqua) segue a da app.
- **As capturas não mostram o desfoque.** O `KODELINE_SNAPSHOT` grava só a janela, sem o que está
  por trás, por isso o material aparece liso. O desfoque real só se vê no ecrã (até à 2.3.0: ver o
  ADR 0003).
- **Base de dados v15:** a migração 14 sobe a base para v15, e o SQLiter das versões nativas
  anteriores recusa abrir uma base mais nova ("newer than config version"). Voltar da 2.2.0 para a
  2.1.x deixa a app sem arrancar.

Medições da 2.2.0 (release, neste Mac), a quente por mediana de cinco arranques alternados:

| | Compose nativo 2.1.0 | 2.2.0, translucidez ligada | 2.2.0, desligada |
|---|---|---|---|
| Primeira janela, a frio / a quente | 0,73 s / 0,26 s | 0,84 s / 0,26 s | — / 0,24 s |
| Memória (RSS aos 10 s) | ~130 MB | 126–136 MB | 130–141 MB |
| `.app` / instalador | 57 MB / 20 MB | 57 MB / 21 MB | |

A diferença entre ligada e desligada está dentro do ruído: o vidro aplica-se depois de a janela
aparecer, quando o grafo arranca.

## Consequências

- Desde a revisão há uma só UI (Compose) para os três sistemas, sobre uma só lógica de apresentação.
- O SKIE tem de acompanhar cada subida de Kotlin. As versões sobem juntas.
- Sem orçamento para o Apple Developer Program, a app continua com assinatura ad-hoc e com o aviso
  "Abrir mesmo assim" no primeiro arranque.
- As fases seguintes estão no plano:
  1. núcleo multiplataforma;
  2. apresentação partilhada;
  3. composition root nativo;
  4. app SwiftUI;
  5. grafo;
  6. distribuição e troca;
  7. verificação em stg.
