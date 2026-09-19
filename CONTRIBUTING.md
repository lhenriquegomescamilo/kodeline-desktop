# CONTRIBUTING.md — regras do projeto Performance Tracker (KMP)

Este ficheiro guarda as regras que se aplicam a
**todo** o código Kotlin do repositório.

## Arquitetura

- Clean Architecture + DDD com ports & adapters. Dependências apontam para dentro:
  `app → ui → application → domain`; `infrastructure/<x> → domain`; `core/* ← todos`.
- Pacote raiz `com.perf`: `domain`, `application`, `infrastructure.<tecnologia>`,
  `core.logging`, `ui.desktop`, `app`. Módulos Gradle com o mesmo nome.
- O módulo `:domain` importa apenas `kotlin.*`, `kotlinx.*`, `arrow.*` e o seu próprio
  pacote. Sem Ktor, SQLDelight, Compose, `java.time`, logging.
- Ports são interfaces em `domain/port`, nomeadas pelo papel (`SourceControlPort`,
  `TicketRepository`). Adapters vivem em `infrastructure/<tecnologia>` e são nomeados
  pela tecnologia (`GitHubCliSourceControl`, `SqlDelightTicketRepository`). Nunca `*Impl`.
- Um único composition root (`AppGraph`, Koin, em `:app`) liga ports a adapters. A UI só
  conhece use cases.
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

- `@PerfDsl` (`@DslMarker`) com um builder por agregado (`developer { }`, `sprint { }`,
  `mergeRequest { }`, `review { }`, `ticket { }`, `commit { }`). Todos os campos com
  default; verbos para compostos (`on(2026, 9, 1)`, `points(5)`).
- São a única fonte de fixtures nos testes. Nunca cries `makeTicket(...)` ao lado de um
  teste — estende o builder.

## Logging 5W

- `perfLogger("com.perf.application.SyncContributions")` com DSL `what`/`where`/`who`/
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
