# Performance Tracker

Aplicação desktop (macOS, Windows, Linux) em Kotlin Multiplatform + Compose Multiplatform
que mede o desempenho individual a partir de três fontes: código (GitHub, GitLab), tickets
(Jira) e velocidade por sprint. Cada fonte é lida pela API com token ou pelo CLI já
autenticado (`gh`, `glab`, `jira`), à escolha nas definições, com deteção ao arrancar.

Arquitetura: DDD + Clean Architecture com ports & adapters, Arrow `Either`, Kotest,
Konsist. As regras estão em `CONTRIBUTING.md`; as decisões em `docs/adr/`.

## Executar

Requisitos: JDK 21. Opcionais: `gh`, `glab` e `jira` (github.com/ankitpokhrel/jira-cli)
autenticados, para usar o método CLI sem tokens.

```
./gradlew :app:run                              # abre a janela
./gradlew :app:packageDistributionForCurrentOS  # dmg / msi / deb em app/build/compose/binaries
```

Ao arrancar: logging, base SQLite em `~/.performance-tracker/perf.db`, deteção dos CLIs,
scheduler de sincronização, janela. Em Ajustes configura-se cada fonte (método de acesso,
organização / grupo / site, board do Jira, token) e guarda-se; os tokens vão para o
Keychain (macOS) ou para um ficheiro cifrado (outros SO), nunca para o SQLite.

Variáveis de ambiente do logging: `LOG_LEVEL` (`trace|debug|info|warn|error`),
`LOG_LEVEL_<NAMESPACE>` (ex.: `LOG_LEVEL_COM_PERF_APPLICATION=debug`) e `LOG_FORMAT`
(`simple|ansi|clef`).

## Módulos

```
build-logic/                 convention plugin `perf.kmp` (KMP jvm, JDK 21, Kotest)
core/logging/                logging 5W, sem dependências
core/process/                CommandRunner (ProcessBuilder) para os adapters CLI
domain/                      modelo, serviços, eventos, erros, ports, in-memory, DSL (Kotlin puro)
application/                 use cases, read models, bus de eventos in-memory
infrastructure/github/       GitHubGraphqlSourceControl e GitHubCliSourceControl
infrastructure/gitlab/       GitLabRestSourceControl e GitLabCliSourceControl
infrastructure/jira/         JiraRestIssueTracker e JiraCliIssueTracker
infrastructure/persistence/  repositórios SQLDelight sobre SQLite
infrastructure/system/       PathCliLocator, Keychain / ficheiro cifrado
ui/desktop/                  Compose Multiplatform, Material 3, ViewModels
app/                         composition root (Koin), scheduler, `main()`
testing/                     contract tests por port, fakes e runner guionado
konsist-test/                regras de arquitetura
```

Regra de dependência: `app → ui → application → domain`; `infrastructure/* → domain`;
`core/*` usável por todos. Nada depende de `infrastructure/*` exceto `app`. Cada par de
adapters (API e CLI) passa o mesmo contract test com fixtures gravadas.

## Comandos

- Tudo: `./gradlew build`
- Definição de feito: `./gradlew jvmTest :konsist-test:test`
