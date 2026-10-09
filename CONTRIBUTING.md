# CONTRIBUTING.md



## Kodeline (KMP) — regras do projeto

Este ficheiro guarda as regras que se aplicam a
**todo** o código Kotlin do repositório.

## Comandos

JDK 21. Todos os módulos usam o convention plugin `kodeline.kmp` (`build-logic/`), com o target
`jvm`. Os que a app macOS nativa partilha (tudo menos `:ui:desktop` e `:app`) usam
`kodeline.kmp.apple`, que junta `macosArm64`: as specs de `commonTest` correm nos dois, e as que
dependem da JVM ficam em `jvmTest`. Decisão e fases em `docs/adr/0002-app-macos-nativa.md`.

- Definição de feito: `./gradlew jvmTest :konsist-test:test`, mais `./gradlew macosArm64Test` num
  Mac (CI corre `./gradlew build`).
- Um módulo: `./gradlew :infrastructure:jira:jvmTest`.
- Uma spec: `./gradlew :application:jvmTest --tests 'io.kodeline.application.usecase.SyncContributionsSpec'`
  (o Kotest só filtra por classe de spec, não por Given/When/Then).
- Correr a app: `./gradlew :app:run` (Compose/JVM, em qualquer SO; dados em `~/.kodeline/kodeline.db`,
  SQLite).
- App macOS nativa (a mesma UI Compose em Kotlin/Native, `macos/` + `:apple`): `macos/build.sh` (debug, nunca se atualiza) ou
  `macos/build.sh --release X.Y.Z` (produção, auto-update e `macos/build/Kodeline-X.Y.Z.dmg`). Abrir
  com `open -n macos/build/Kodeline.app` (lançada em segundo plano por um shell não interativo, a
  janela pode não abrir). Com `--env KODELINE_SNAPSHOT=<pasta>` grava cada ecrã num PNG e sai, sem
  precisar de gravação de ecrã. Não abrir uma build `--release` a partir de `macos/build/`: com o
  auto-update ligado, regista o LaunchAgent real para esse caminho.
  Com `KODELINE_SNAPSHOT_SPRINTS=<n>` escolhe antes as n últimas sprints, como o seletor. O alvo
  macOS do Compose é experimental (`org.jetbrains.compose.experimental.macos.enabled` em
  `gradle.properties`); o Swift (`macos/Kodeline/`) é só o host: menu, Ed25519 do CryptoKit e
  `--check-updates`. Nunca passar value classes (ids) do Swift para o Kotlin: no Kotlin/Native o
  cast não é verificado e a app cai (SIGSEGV).
- Instalador do Windows e do Linux: `./gradlew :app:packageDistributionForCurrentOS`; depois de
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
  instancia os contratos nos seus `jvmTest`.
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
  as camadas em `Layers.kt`.
- Auto-update (só builds instalados: com `jpackage.app-path` na JVM, com `KodelineUpdates` no
  `Info.plist` da build de release nativa; `:app:run` e a build debug nunca se atualizam):
  - `UpdateCoordinator` (`:app:shared`) regista o agente no agendador do SO (`OsUpdateAgent`: LaunchAgent,
    schtasks ou timer do systemd a correr `Kodeline --check-updates`, que o `Main` entrega ao
    `UpdateAgent`, sem janela), corre `CheckForUpdate` no arranque e lê a `pending_update` de minuto a
    minuto (o agente é outro processo sobre o mesmo SQLite; `app.lock` diz-lhe se a app está aberta);
  - com o auto-update ligado instala dentro de `SyncCoordinator.exclusive { }` (espera a sync em
    curso) e sai; o ajudante destacado de `NativeUpdateInstaller` instala e reabre a app;
  - só descarrega com sessão numa conta com o pedido da beta aprovado: `KodelineReleases.link`
    pede `accountDesktopDownload` (link assinado de 20 min); sem isso a versão fica anunciada e o
    sino leva à página de download da landing (`KodelineServer.siteOf`), que pede o código de
    convite. O instalador só fica com o tamanho, o SHA-256 e a assinatura Ed25519 válidos para
    `AppInstallation.RELEASE_PUBLIC_KEY`. A chave privada fica em
    `~/.config/kodeline/release-signing.pem` (`make release:keygen` no kodeline-api);
  - versão: `-Pkodeline.version=X.Y.Z` (o CI tira-a do tag `vX.Y.Z`); publicar:
    `make release:publish:<stg|prod> VERSION=X.Y.Z` no kodeline-api. Sem esperar pelo CI (o DMG
    nativo feito aqui): `macos/build.sh --release X.Y.Z` e depois, no kodeline-api,
    `make release:publish:<env> VERSION=X.Y.Z INSTALLERS=<caminho>/macos/build/Kodeline-X.Y.Z.dmg`
    (Windows e Linux ficam na release anterior que os tenha).
- Servidor Kodeline (opcional, a app funciona igual sem conta ou sem rede):
  - `:infrastructure:kodeline` (`KodelineGraphQlCloud`) fala com o GraphQL do kodeline-api, só com
    servidores `https://kodeline.io` ou um subdomínio (`KodelineServer`, verificado também a cada
    chamada), sem seguir redirecionamentos, e com um cliente próprio que só
    aceita certificados de kodeline.io (`KodelineTrustManager` na JVM, `handleChallenge` do Darwin no
    macOS);
  - o servidor vem de `CloudServer`: `-Pkodeline.profile=prod` compila o de produção (`BuildProfile`,
    gerado em `app/build.gradle.kts`) e os Ajustes não mostram o campo; nos outros builds (dev por
    omissão) o campo "Servidor" aparece mascarado. Os instaladores do CI são construídos com prod;
  - `CloudSessionKeeper` (`application/cloud`) é o único dono da sessão: a conta em SQLite, o
    refresh token no `SecretStore` e o access token só em memória;
  - no início de cada ciclo, o `SyncCoordinator` corre `PullMetricsFromCloud`. Ele pergunta à
    conta o que ela tem (`latestMetrics`, sem corpos) e baixa, em lotes de 20
    (`metricsSnapshots`), as capturas que faltam para `cloud_metrics`:
    - fica a mais recente por módulo e seleção;
    - cada corpo passa por `canonicalBody`, que decodifica no contrato e recodifica como o desktop
      codifica as suas capturas, para o fingerprint comparar com o delas;
    - a seleção de campos do download sai dos `SerialDescriptor` do contrato (`metricsSelections`)
      e o `KodelineModules` a entrega ao adapter;
  - no fim de cada ciclo, o `SyncCoordinator` corre `SyncMetricsToCloud`:
    - `CaptureMetrics` enfileira em `pending_metrics` só os módulos cujo corpo mudou, com a chave
      de idempotência gerada nesse momento;
    - "mudou" quer dizer diferente da última captura da fila. Sem nenhuma na fila, diferente do
      último envio deste computador **e** da mais recente da conta: assim um computador novo não
      reenvia o que a conta já tem, e dois computadores com dados diferentes não ficam a reenviar
      alternadamente;
    - `PublishPendingMetrics` envia a fila por ordem e guarda cada envio, com o id devolvido, em
      `cloud_metrics`;
  - sem conta ou com a sincronização desligada, os passos da nuvem são pulados com uma linha no
    log;
  - terminar a sessão e iniciar uma nova limpam a fila, o último envio e a `cloud_metrics`:
    - depois de uma sessão que expirou, esses dados podem ser de outra conta ou de outro servidor;
    - o primeiro download traz de volta o que a conta tem;
  - `application/cloud/MetricsContract.kt` é uma cópia do contrato do servidor.
    `KodelineContractSpec` (`:app`) valida os pedidos reais contra
    `app/src/jvmTest/resources/kodeline.graphqls`, uma cópia do SDL do servidor: quando o SDL
    mudar, copiar e ver o que parte;
  - com o envio ligado, todo "Sincronizar agora" manual abre um diálogo (`ShellViewModel.syncNow`);
    o agendado não pergunta;
  - aceitação contra um servidor real:
    `KODELINE_ACCEPTANCE_URL=https://api-stg.kodeline.io ./gradlew :app:jvmTest --tests '*KodelineServerAcceptanceSpec'`
    (cria uma conta nesse servidor).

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
  `SecretStore`, `ReleaseSignatures`, notificador, `FileSaver`). A UI só conhece use cases.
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
- Textos da UI em pt-PT, num único ficheiro de strings.
