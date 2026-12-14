# Kodeline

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
./gradlew :app:run                              # abre a janela (JVM, em qualquer SO)
./gradlew :app:packageDistributionForCurrentOS  # msi / deb em app/build/compose/binaries
macos/build.sh                                  # a app macOS nativa em macos/build/Kodeline.app
```

Ao arrancar: logging, base SQLite em `~/.kodeline/kodeline.db`, deteção dos CLIs,
scheduler de sincronização, janela. Em Ajustes configura-se cada fonte (método de acesso,
organização / grupo / site, board do Jira, token) e guarda-se; os tokens vão para o
Keychain (macOS) ou para um ficheiro cifrado (outros SO), nunca para o SQLite. Também em
Ajustes se escolhe o idioma (sistema, português ou inglês), o tema de cores (o padrão original ou
verde-água, vermelho, laranja, cinza ou roxo) e a aparência. No topo de cada
ecrã há a contagem para a próxima sincronização e o sino com as notificações (erros de
comunicação com as fontes e sincronizações concluídas, cada uma com o seu registo).

Variáveis de ambiente do logging: `LOG_LEVEL` (`trace|debug|info|warn|error`),
`LOG_LEVEL_<NAMESPACE>` (ex.: `LOG_LEVEL_IO_KODELINE_APPLICATION=debug`) e `LOG_FORMAT`
(`simple|ansi|clef`).

## Módulos

```
build-logic/                 convention plugins `kodeline.kmp` (jvm) e `kodeline.kmp.apple` (+ macosArm64)
core/logging/                logging 5W, sem dependências
core/process/                CommandRunner (ProcessBuilder na JVM, posix_spawn no macOS) para os adapters CLI
domain/                      modelo, serviços, eventos, erros, ports, in-memory, DSL (Kotlin puro)
application/                 use cases, read models, bus de eventos in-memory
infrastructure/github/       GitHubGraphqlSourceControl e GitHubCliSourceControl
infrastructure/gitlab/       GitLabRestSourceControl e GitLabCliSourceControl
infrastructure/jira/         JiraRestIssueTracker e JiraCliIssueTracker
infrastructure/persistence/  repositórios SQLDelight sobre SQLite
infrastructure/system/       PathCliLocator, Keychain / ficheiro cifrado
ui/presentation/             um ViewModel por ecrã, textos (pt e en), formatos
ui/desktop/                  Compose Multiplatform, Material 3
app/shared/                  módulos Koin partilhados, scheduler de sincronização, retries
app/                         composition root da JVM (Windows, Linux), `main()`
apple/ + macos/              composition root e janela da app macOS nativa, e o host Swift
testing/                     contract tests por port, fakes e runner guionado
konsist-test/                regras de arquitetura
```

Regra de dependência: `app`/`apple` → `ui` → `application` → `domain`; `infrastructure/* → domain`;
`core/*` usável por todos. Nada depende de `infrastructure/*` exceto os composition roots. Cada
par de adapters (API e CLI) passa o mesmo contract test com fixtures gravadas.

## Comandos

- Tudo: `./gradlew build`
- Definição de feito: `./gradlew jvmTest :konsist-test:test`, mais `./gradlew macosArm64Test` num Mac

## Diagramas

Diagramas de sequência por domínio, cada um com command → serviço de domínio → eventos
produzidos, subscritores e as consultas do domínio:

- [Sincronização](docs/sequences/sincronizacao.md) — `SyncContributions`
- [Sprints e velocidade](docs/sequences/sprints.md) — `CloseSprint`, `ComputeSprintVelocity`
- [Integrações](docs/sequences/integracoes.md) — `ConfigureIntegration`, `SetUpJira`, `DetectCliTools`, `InstallCliTool`
- [Definições](docs/sequences/definicoes.md) — `SaveSettings`, `ClearLocalCache`

Mapa interativo da arquitetura (nós, arestas e fluxos, com o caminho de cada fluxo em destaque):
[docs/architecture/architecture.html](docs/architecture/architecture.html), gerado a partir de
[docs/architecture/architecture.json](docs/architecture/architecture.json) (nós, arestas e passos
de cada fluxo). Os três são gerados por `python3 docs/architecture/generate.py`.

## Builds nativos (Linux, macOS, Windows)

No Windows e no Linux a app é empacotada pelo `jpackage` do JDK através do plugin Compose
Desktop, que gera um runtime jlinked com os módulos declarados em `app/build.gradle.kts`
(`modules(...)`; `./gradlew :app:suggestRuntimeModules` recalcula a lista depois de mudar
dependências). No macOS a app é nativa (Kotlin/Native, a mesma UI Compose), construída por
`macos/build.sh`. Cada sistema operativo só consegue gerar o seu próprio formato:

| SO      | Formato | Comando local                      | Resultado                              |
|---------|---------|------------------------------------|----------------------------------------|
| macOS   | `.dmg`  | `macos/build.sh --release X.Y.Z`   | `macos/build/Kodeline-X.Y.Z.dmg`       |
| Windows | `.msi`  | `./gradlew :app:packageMsi`        | `app/build/compose/binaries/main/msi/` |
| Linux   | `.deb`  | `./gradlew :app:packageDeb`        | `app/build/compose/binaries/main/deb/` |

Requisitos por SO:

- Windows e Linux: JDK 21 com `jpackage` (o Temurin inclui-o). A versão do pacote vem de
  `-Pkodeline.version=X.Y.Z` (1.0.0 por omissão); o CI passa-a a partir do tag `vX.Y.Z`.
- Windows: o WiX Toolset é descarregado automaticamente pelo plugin.
- Linux: `fakeroot` e `dpkg` para o `.deb` (`sudo apt-get install fakeroot`).
- macOS: Apple silicon, macOS 14 ou mais recente e o Xcode (para o `swiftc`). A app é assinada
  ad hoc, sem notarização: o Gatekeeper avisa na primeira abertura.

CI (`.github/workflows/build.yml`): o job `test` corre `./gradlew build` (todos os testes e
as regras Konsist) em Ubuntu; `macos` corre os testes Kotlin/Native e constrói o `.dmg`;
`package` constrói o `.msi` e o `.deb`; num tag `v*`, o job `release` anexa os três instaladores
a uma GitHub Release. As variantes `packageRelease*` (com ProGuard) não estão validadas: usa as
sem "Release".

## Licença

[Apache License 2.0](LICENSE).
