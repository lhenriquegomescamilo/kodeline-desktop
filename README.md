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
./gradlew :app:run                              # abre a janela
./gradlew :app:packageDistributionForCurrentOS  # dmg / msi / deb em app/build/compose/binaries
```

Ao arrancar: logging, base SQLite em `~/.kodeline/kodeline.db`, deteção dos CLIs,
scheduler de sincronização, janela. Em Ajustes configura-se cada fonte (método de acesso,
organização / grupo / site, board do Jira, token) e guarda-se; os tokens vão para o
Keychain (macOS) ou para um ficheiro cifrado (outros SO), nunca para o SQLite. Também em
Ajustes se escolhe o idioma (sistema, português ou inglês), o tema de cores (o padrão original ou
verde-água, vermelho, laranja, cinza ou roxo) e a aparência. No topo de cada
ecrã há a contagem para a próxima sincronização e o sino com as notificações (erros de
comunicação com as fontes e sincronizações concluídas, cada uma com o seu registo).

Atualizações (só na app instalada): ao arrancar, e de 6 em 6 horas por um agente registado no
agendador do SO (`Kodeline --check-updates`), a app pergunta ao servidor Kodeline pela versão mais
recente. Uma versão nova aparece no sino com o link para a página de download da landing page, que
pede o código de convite de quem teve o pedido da beta aprovado. Com "Atualizar automaticamente"
ligado (Ajustes → Sincronização) e sessão iniciada numa conta aprovada, é descarregada por um link
assinado de 20 minutos, verificada (tamanho, SHA-256 e assinatura Ed25519 da equipa) e instalada
logo que não haja uma sincronização em curso; a app fecha e volta a abrir na versão nova. As versões publicam-se a partir do kodeline-api com
`make release:publish:<stg|prod> VERSION=X.Y.Z` (cria o tag `vX.Y.Z` aqui, espera o CI e envia os
instaladores assinados para o cluster).

Variáveis de ambiente do logging: `LOG_LEVEL` (`trace|debug|info|warn|error`),
`LOG_LEVEL_<NAMESPACE>` (ex.: `LOG_LEVEL_IO_KODELINE_APPLICATION=debug`) e `LOG_FORMAT`
(`simple|ansi|clef`).

## Módulos

```
build-logic/                 convention plugin `kodeline.kmp` (KMP jvm, JDK 21, Kotest)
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

## Diagramas

Diagramas de sequência por domínio, cada um com command → serviço de domínio → eventos
produzidos, subscritores e as consultas do domínio:

- [Sincronização](docs/sequences/sincronizacao.md) — `SyncContributions`
- [Sprints e velocidade](docs/sequences/sprints.md) — `CloseSprint`, `ComputeSprintVelocity`
- [Integrações](docs/sequences/integracoes.md) — `ConfigureIntegration`, `SetUpJira`, `DetectCliTools`, `InstallCliTool`
- [Definições](docs/sequences/definicoes.md) — `SaveSettings`, `ClearLocalCache`
- [Atualização](docs/sequences/atualizacao.md) — `CheckForUpdate`, `InstallPendingUpdate`, `RegisterUpdateAgent`

Mapa interativo da arquitetura (nós, arestas e fluxos, com o caminho de cada fluxo em destaque):
[docs/architecture/architecture.html](docs/architecture/architecture.html), gerado a partir de
[docs/architecture/architecture.json](docs/architecture/architecture.json) (nós, arestas e passos
de cada fluxo). Os três são gerados por `python3 docs/architecture/generate.py`.

## Builds nativos (Linux, macOS, Windows)

A app é empacotada pelo `jpackage` do JDK através do plugin Compose Desktop, que gera um
runtime jlinked com os módulos declarados em `app/build.gradle.kts` (`modules(...)`;
`./gradlew :app:suggestRuntimeModules` recalcula a lista depois de mudar dependências).
Cada sistema operativo só consegue gerar o seu próprio formato, por isso a estratégia é uma
matriz de três máquinas no CI mais os comandos locais equivalentes:

| SO      | Formato | Comando local                  | Resultado                                |
|---------|---------|--------------------------------|------------------------------------------|
| macOS   | `.dmg`  | `./gradlew :app:packageDmg`    | `app/build/compose/binaries/main/dmg/`   |
| Windows | `.msi`  | `./gradlew :app:packageMsi`    | `app/build/compose/binaries/main/msi/`   |
| Linux   | `.deb`  | `./gradlew :app:packageDeb`    | `app/build/compose/binaries/main/deb/`   |

`./gradlew :app:packageDistributionForCurrentOS` escolhe o formato do SO em que corre.

Requisitos por SO:

- Todos: JDK 21 com `jpackage` (o Temurin inclui-o). A versão do pacote vem de
  `-Pkodeline.version=X.Y.Z` (1.0.0 por omissão); o CI passa-a a partir do tag `vX.Y.Z`.
- Windows: o WiX Toolset é descarregado automaticamente pelo plugin.
- Linux: `fakeroot` e `dpkg` para o `.deb` (`sudo apt-get install fakeroot`).
- macOS: sem assinatura nem notarização configuradas; o Gatekeeper avisa na primeira
  abertura. Para distribuir fora da equipa, configurar `macOS { signing { } }` e
  `notarization { }` no bloco `nativeDistributions` com um Developer ID.

CI (`.github/workflows/build.yml`): o job `test` corre `./gradlew build` (todos os testes e
as regras Konsist) em Ubuntu; `package` corre em `ubuntu-latest`, `macos-latest` e
`windows-latest` e publica cada instalador como artefacto do workflow; num tag `v*`, o job
`release` anexa os três instaladores a uma GitHub Release. As variantes `packageRelease*`
(com ProGuard) não estão validadas: usa as sem "Release".
