# Contribuir para o Kodeline

As regras que se aplicam a **todo** o código Kotlin do repositório, e o mapa do que exige ler
vários ficheiros para perceber.

## Comandos

JDK 21. Os módulos usam o convention plugin `kodeline.kmp` (`build-logic/`), com o target
`jvm`. Os que a app macOS nativa partilha (todos menos `:app`) usam `kodeline.kmp.apple`, que
junta `macosArm64` só num host Mac: as specs de `commonTest` correm nos dois, e as que dependem
da JVM ficam em `jvmTest`. Fora das convenções ficam `:konsist-test` (Kotlin/JVM simples) e
`:apple` (só `macosArm64`, incluído no `settings.gradle.kts` apenas num Mac). Decisão e fases em
`docs/adr/0002-app-macos-nativa.md`. Não há linter nem formatador: o estilo verificável é o do
Konsist.

- Definição de feito: `./gradlew jvmTest :konsist-test:test`, mais `./gradlew macosArm64Test` num
  Mac (CI corre `./gradlew build`).
- Um módulo: `./gradlew :infrastructure:jira:jvmTest`.
- Uma spec: `./gradlew :application:jvmTest --tests 'io.kodeline.application.usecase.SyncContributionsSpec'`
  (o Kotest só filtra por classe de spec, não por Given/When/Then).
- Correr a app: `./gradlew :app:run` (Compose/JVM, em qualquer SO; dados em `~/.kodeline/kodeline.db`,
  SQLite).
- App macOS nativa (a mesma UI Compose em Kotlin/Native, `macos/` + `:apple`): `macos/build.sh` (debug) ou
  `macos/build.sh --release X.Y.Z` (release e `macos/build/Kodeline-X.Y.Z.dmg`). Abrir
  com `open -n macos/build/Kodeline.app` (lançada em segundo plano por um shell não interativo, a
  janela pode não abrir). Com `--env KODELINE_SNAPSHOT=<pasta>` grava cada ecrã num PNG e sai, sem
  precisar de gravação de ecrã.
  Com `KODELINE_SNAPSHOT_SPRINTS=<n>` escolhe antes as n últimas sprints, como o seletor; com
  `KODELINE_SNAPSHOT_HEIGHT=<pontos>` a janela fica com essa altura. A build nativa abre (e
  migra) a mesma `~/.kodeline/kodeline.db` da app instalada: para a experimentar, abrir com
  `--env CFFIXED_USER_HOME=<pasta>` (o `NSHomeDirectory` ignora o `HOME`). O alvo
  macOS do Compose é experimental (`org.jetbrains.compose.experimental.macos.enabled` em
  `gradle.properties`); o Swift (`macos/Kodeline/`) é só o host: o menu. Nunca passar value classes (ids) do Swift para o Kotlin: no Kotlin/Native o
  cast não é verificado e a app cai (SIGSEGV).
- Instalador do Windows e do Linux: `./gradlew :app:packageDistributionForCurrentOS`, com
  `-Pkodeline.version=X.Y.Z` (o CI tira a versão do tag `vX.Y.Z`); depois de
  mudar dependências, `./gradlew :app:suggestRuntimeModules` atualiza `modules(...)` em
  `app/build.gradle.kts`.
- Docs de arquitetura (`docs/sequences/*.md`, `docs/architecture/architecture.{json,html}`) são
  gerados por `python3 docs/architecture/generate.py` a partir de um inventário escrito à mão
  nesse script: nova use case / fluxo → atualizar o script e regenerar.
- Mudar o esquema SQLite: editar o `.sq` em `infrastructure/persistence/src/commonMain/sqldelight/`,
  criar a migração seguinte em `migrations/<n>.sqm` e subir o `user_version` esperado em `MigrationSpec`.
- Se o compilador incremental falhar com "FqNames can't be derived from DirtyData", repetir o comando.

## Mapa (o que exige ler vários ficheiros)

- `testing/` guarda os contract tests de cada port (`RepositoryContracts.kt`,
  `IntegrationContracts.kt`), fakes e `ScriptedCommandRunner` (respostas guionadas para os
  adapters CLI, que correm via `core/process` `CommandRunner`). Cada módulo de adapter
  instancia os contratos nos seus `jvmTest` (o SQLDelight em `commonTest`, para correrem também
  no macOS).
- Os adapters concretos (API ou CLI por fonte) são escolhidos em runtime por
  `SettingsIntegrationPortResolver` (`:app:shared`) a partir das `Settings`, atrás da port
  `IntegrationPortResolver` (`:application`); os retries vivem em `app/shared/.../Resilience.kt`
  (`ResilientSourceControl`, `ResilientIssueTracker`).
- `SyncCoordinator` (`:app:shared`) é o dono do ciclo de sincronização: fecha sprint terminado →
  `SyncContributions` por fonte → `ComputeSprintVelocity`. Agendado pela frequência nas
  definições (0 = manual), disparado pela UI via `SyncTrigger`; nunca no arranque.
- UI: `:ui:presentation` (JVM e macOS) tem um ViewModel por ecrã em `screens/<ecrã>/`, os
  textos, os formatos e os reducers; `:ui:desktop` (Compose, Material 3) desenha em todos os
  sistemas: na JVM no Windows e no Linux, em Kotlin/Native no macOS (`KodelineMac`, em `:apple`).
  `ShellViewModel` trata do shell (idioma, notificações, contagem para a sync). `Strings.kt` é
  bilingue (`t(pt, en)`, sem `const`, regra Konsist); a língua é um `StateFlow`
  (`Strings.languageFlow`) e a raiz Compose redesenha-se quando muda.
- Konsist (`konsist-test/`): `DependencyRuleSpec`, `DomainPuritySpec`, `ConventionsSpec`;
  as camadas em `Layers.kt`. Além do que este ficheiro já diz, o `ConventionsSpec` exige que cada
  classe de `application.usecase` se invoque por `operator fun invoke` e que o kotlin-graphs
  (`io.github.alexandrepiveteau.graphs`) só seja importado em `application`.
- As versões até à 2.3 atualizavam-se sozinhas e registavam um agente no agendador do SO
  (`Kodeline --check-updates`). O `RetiredUpdateAgent` (`:infrastructure:system`) retira esse
  agente no arranque, e a app sai sem abrir a janela quando é ele a chamá-la.

## Arquitetura

- Clean Architecture + DDD com ports & adapters. Dependências apontam para dentro:
  `app`/`apple` → `ui` → `application` → `domain`; `infrastructure/<x> → domain`; `core/* ← todos`.
- Pacote raiz `io.kodeline`: `domain`, `application`, `infrastructure.<tecnologia>`,
  `core.logging`, `core.process`, `ui.presentation`, `ui.desktop`, `app`, `app.shared`, `apple`.
  Módulos Gradle com o mesmo nome.
- O módulo `:domain` importa apenas `kotlin.*`, `kotlinx.*`, `arrow.*` e o seu próprio
  pacote. Sem Ktor, SQLDelight, Compose, `java.time`, logging.
- Ports são interfaces em `domain/port`, nomeadas pelo papel (`SourceControlPort`,
  `TicketRepository`). Adapters vivem em `infrastructure/<tecnologia>` e são nomeados
  pela tecnologia (`GitHubCliSourceControl`, `SqlDelightTicketRepository`). Nunca `*Impl`.
- Os ports ligam-se aos adapters em dois composition roots (Koin), um por plataforma: o `AppGraph`
  (`:app`, JVM) e o `AppleGraph` (`:apple`, o `KodelineKit.framework` da app nativa). Ambos juntam
  os `KodelineModules` de `:app:shared` aos adapters da sua plataforma (`CommandRunner`, cliente HTTP,
  `SecretStore`, `FileSaver`). A UI só conhece use cases.
- Se um pedaço de código não cabe numa destas caixas, o design está errado: para e
  reestrutura em vez de acrescentar uma dependência lateral.

## Erros e eventos

- Toda a função falível devolve `Either<SealedError, A>`; erros sealed em
  `domain/error`, raiz `DomainError { val message: String }`. Erros de nível superior
  compõem os inferiores (`SyncError.SourceControl(val error: SourceControlError)`).
- Compor com `either { }` + `.bind()` + `ensure`. `mapLeft` para traduzir vocabulários
  nas fronteiras. `Either.catch { }` só nos adapters, sempre a guardar `cause`.
- Sem `else` num `when` sobre sealed. Sem `Exception` numa assinatura do domínio.
- Tudo o que acontece de relevante é um `DomainEvent` sealed com `occurredAt`,
  publicado no `DomainEventBus` **depois** da escrita bem-sucedida. Clock injetado
  (`now: () -> Instant`).
- Retries apenas com `Schedule` (arrow-resilience) num decorator da port; nunca no
  call site.

## Tipos

- Ids são `value class`. `StoryPoints` é `value class` sobre `Int` ≥ 0. Durações em
  `kotlin.time.Duration`; datas `kotlinx-datetime`; instantes `kotlin.time.Instant`.
- Domínio imutável; alterações via métodos com intenção (`ticket.markDone(at)`),
  coleções read-only.

## DSL builders

- `@KodelineDsl` (`@DslMarker`) com um builder por agregado (`developer { }`, `sprint { }`,
  `mergeRequest { }`, `review { }`, `ticket { }`, `commit { }`). Todos os campos com
  default; verbos para compostos (`on(2026, 9, 1)`, `points(5)`).
- São a única fonte de fixtures nos testes. Nunca cries `makeTicket(...)` ao lado de um
  teste — estende o builder.

## Logging 5W

- `kodelineLogger("io.kodeline.application.SyncContributions")` com DSL `what`/`where`/`who`/
  `why`/`metadata`. Use cases logam a INFO após a escrita; adapters a DEBUG; o domínio
  nunca loga.
- Config lida uma vez no arranque: `LOG_LEVEL`, `LOG_LEVEL_<NAMESPACE>`, `LOG_FORMAT`
  (`simple`|`ansi`|`clef`). Parsing puro (`LoggingConfig.fromEnv(map)`), testado.

## Testes

- Kotest BDD (`BehaviorSpec` Given/When/Then). Fixtures dos builders. Fakes in-memory
  em vez de mocks (MockK só para verificar interações).
- Cada port tem um contract test parametrizado sobre todas as implementações
  (in-memory, SQLDelight; REST e CLI da mesma fonte).
- `:konsist-test` (Konsist + Kotest) guarda a dependency rule, a pureza do domínio e as
  convenções. Nova convenção → nova regra Konsist no mesmo commit.
- Feito = `./gradlew jvmTest :konsist-test:test` verde.

## Estilo de trabalho

- Commits pequenos e atómicos.
- Textos da UI em pt-PT e inglês (`t(pt, en)`), num único ficheiro (`Strings.kt`).
