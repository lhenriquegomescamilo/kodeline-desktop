# Kodeline

Aplicação desktop (macOS, Windows, Linux) que mostra o teu desempenho individual a partir do
trabalho que já fazes: código no GitHub e no GitLab, tickets no Jira e velocidade por sprint.
Os dados ficam no teu computador.

Site: [kodeline.io](https://kodeline.io)

![Visão geral do Kodeline](docs/screenshots/overview.png)

## O que mostra

| Código | Tickets |
|---|---|
| ![Contribuições em código](docs/screenshots/code.png) | ![Tickets do Jira](docs/screenshots/tickets.png) |
| **Velocidade** | **Revisões** |
| ![Velocidade por sprint](docs/screenshots/velocity.png) | ![Revisões de código](docs/screenshots/reviews.png) |
| **Rede de trabalho** | **Tema escuro** |
| ![Rede de trabalho](docs/screenshots/network.png) | ![Visão geral no tema escuro](docs/screenshots/overview-dark.png) |

## Como funciona

- Cada fonte é lida pela API com um token ou pelo CLI já autenticado (`gh`, `glab`,
  [`jira`](https://github.com/ankitpokhrel/jira-cli)), à escolha nos Ajustes.
- Tudo fica guardado localmente em SQLite (`~/.kodeline/kodeline.db`). Os tokens vão para o
  Keychain (macOS) ou para um ficheiro cifrado (Windows, Linux).
- A sincronização é manual ou agendada. A interface existe em português e em inglês, com tema
  claro ou escuro.

## Executar

Requisito: JDK 21.

```
./gradlew :app:run     # abre a janela (JVM, em qualquer sistema)
macos/build.sh         # app macOS nativa em macos/build/Kodeline.app (Apple silicon, Xcode)
```

## Instaladores

```
macos/build.sh --release X.Y.Z                    # macos/build/Kodeline-X.Y.Z.dmg
./gradlew :app:packageDistributionForCurrentOS    # .msi ou .deb em app/build/compose/binaries
```

Cada sistema só gera o seu próprio formato. No Linux o `.deb` precisa do `fakeroot`. A app do
macOS é assinada ad hoc, sem notarização: o Gatekeeper avisa na primeira abertura.

## Desenvolvimento

Kotlin Multiplatform e Compose Multiplatform, com DDD e Clean Architecture (ports & adapters),
Arrow `Either`, Kotest e Konsist.

- Regras do projeto e mapa do código: [CONTRIBUTING.md](CONTRIBUTING.md)
- Testes: `./gradlew jvmTest :konsist-test:test`, mais `./gradlew macosArm64Test` num Mac
- Decisões: [docs/adr](docs/adr); diagramas de sequência: [docs/sequences](docs/sequences);
  mapa da arquitetura: [docs/architecture](docs/architecture)

## Licença

[Apache License 2.0](LICENSE).
