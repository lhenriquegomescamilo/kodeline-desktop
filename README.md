# Performance Tracker

Aplicação desktop (macOS, Windows, Linux) em Kotlin Multiplatform + Compose Multiplatform
que mede o desempenho individual a partir de três fontes: código (GitHub, GitLab), tickets
(Jira) e velocidade por sprint. Cada fonte é lida pela API com token ou pelo CLI já
autenticado (`gh`, `glab`, `jira`).

Arquitetura: DDD + Clean Architecture com ports & adapters, Arrow `Either`, Kotest,
Konsist. As regras estão em `CONTRIBUTING.md`.

## Módulos

```
build-logic/                 convention plugin `perf.kmp` (KMP jvm, JDK 21, Kotest)
core/logging/                logging 5W, sem dependências
domain/                      modelo, serviços, eventos, erros, ports, DSL (Kotlin puro)
application/                 use cases e read models
infrastructure/github/       adapters GitHub (GraphQL e CLI)
infrastructure/gitlab/       adapters GitLab (REST e CLI)
infrastructure/jira/         adapters Jira (REST e CLI)
infrastructure/persistence/  repositórios SQLDelight (+ in-memory)
infrastructure/system/       localização de CLIs, secret store
ui/desktop/                  Compose Multiplatform, Material 3
app/                         composition root (Koin) e `main()`
konsist-test/                regras de arquitetura
```

Regra de dependência: `app → ui → application → domain`; `infrastructure/* → domain`;
`core/*` usável por todos. Nada depende de `infrastructure/*` exceto `app`.

## Comandos

- Tudo: `./gradlew build`
- Definição de feito: `./gradlew jvmTest :konsist-test:test`
- App desktop: `./gradlew :app:run`
