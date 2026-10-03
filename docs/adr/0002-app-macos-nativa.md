# ADR 0002 — App macOS nativa: SwiftUI sobre um framework Kotlin/Native

**Estado:** aceite, Fases 0 e 1 concluídas · **Data:** 2026-10-03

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

## Consequências

- Passa a haver duas UIs para manter (Compose e SwiftUI), sobre uma só lógica de apresentação.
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
