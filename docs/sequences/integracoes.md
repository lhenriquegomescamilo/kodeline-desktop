# Integrações

Commands que ligam a app ao GitHub, GitLab e Jira e às ferramentas de linha de comandos
(`gh`, `glab`, `jira`). Todos correm a partir do ecrã de Ajustes, exceto `DetectCliTools`, que
corre no arranque (`AppGraph.start`).

## Configurar uma integração (GitHub / GitLab / Jira)

Valida as definições e o token com as ports que uma sincronização usaria (`whoAmI()` e, no GitHub
e no GitLab, os merge requests de dois dias, que provam a organização ou o grupo) e só depois
guarda, ativa a integração e liga a identidade ao programador. Uma validação que falha não escreve
nada: reconfigurar nunca estraga uma integração que funciona.

```mermaid
sequenceDiagram
    autonumber
    participant VM as SettingsViewModel
    participant UC as ConfigureIntegration
    participant SR as SettingsRepository
    participant SS as SecretStore
    participant RES as IntegrationPortResolver
    participant P as SourceControlPort / IssueTrackerPort
    participant DR as DeveloperRepository
    participant DEV as Developer (agregado)
    participant BUS as DomainEventBus

    VM->>UC: invoke(Command(source, method, organisation, instanceUrl, boardId?, token?))
    UC->>SR: load()
    UC->>SS: get(token(source)) quando o comando não traz token
    UC->>RES: sourceControl(candidata, token) | issueTracker(candidata, credenciais)
    UC->>P: whoAmI()
    P-->>UC: SourceIdentity
    opt GitHub / GitLab
        UC->>P: mergeRequests(identity, dois dias)
    end
    opt o comando trouxe token
        UC->>SS: put(token(source), token)
    end
    UC->>SR: save(integração configurada, enabled = true)
    UC->>DR: me()
    UC->>DEV: linkIdentity(identity)
    UC->>DR: save(developer)
    opt o método de acesso mudou
        UC->>BUS: AccessMethodChanged(source, method)
    end
    UC-->>VM: SourceIdentity
```

## Configurar o Jira (com boards)

```mermaid
sequenceDiagram
    autonumber
    participant VM as SettingsViewModel
    participant LB as ListJiraBoards
    participant RES as IntegrationPortResolver
    participant ITP as IssueTrackerPort (API)
    participant UC as SetUpJira
    participant CLI as CliSetupPort
    participant CI as ConfigureIntegration

    VM->>LB: invoke(server, login, apiToken)
    LB->>RES: issueTracker(candidata por API, "login:token")
    LB->>ITP: projects() · boards()
    LB-->>VM: JiraBoardTree
    VM->>UC: invoke(Command(method, server, login, apiToken, board))
    opt method = Cli
        UC->>CLI: configureJira(JiraCliSetup(server, login, token, project, board))
    end
    UC->>CI: invoke(Command(Jira, method, organisation = projectKey, instanceUrl = server, boardId, token = "login:token"))
    Note over CI: fluxo anterior · valida, depois guarda o token · pode publicar AccessMethodChanged
    CI-->>UC: SourceIdentity
    UC-->>VM: SourceIdentity
```

## Detetar as ferramentas de linha de comandos (arranque)

```mermaid
sequenceDiagram
    autonumber
    participant AG as AppGraph (app)
    participant UC as DetectCliTools
    participant SR as SettingsRepository
    participant LOC as CliLocatorPort
    participant SET as CliSetupPort
    participant BUS as DomainEventBus

    AG->>UC: invoke()
    UC->>SR: load()
    loop gh, glab, jira
        UC->>LOC: locate(tool)
        alt instalada
            UC->>BUS: CliDetected(tool)
            UC->>LOC: authStatus(tool)
            opt preferCli e autenticada e ainda em API
                Note over UC: a fonte passa a Cli
            end
        else não instalada
            UC->>SET: installer(tool) — quem a pode instalar
        end
    end
    opt alguma fonte mudou para Cli
        UC->>SR: save(settings)
        UC->>BUS: AccessMethodChanged(source, Cli) × fonte
    end
    UC-->>AG: List<CliDetection>
```

## Instalar uma ferramenta (após o utilizador aceitar)

```mermaid
sequenceDiagram
    autonumber
    participant VM as SettingsViewModel
    participant UC as InstallCliTool
    participant SET as CliSetupPort (Homebrew)
    participant LOC as CliLocatorPort
    participant BUS as DomainEventBus

    VM->>UC: invoke(tool)
    UC->>SET: installer(tool)
    UC->>SET: install(tool)
    UC->>LOC: locate(tool)
    UC->>BUS: CliDetected(tool)
    UC-->>VM: CliTool
```

## Eventos produzidos

| Evento | Quando |
|---|---|
| `IntegrationEvent.AccessMethodChanged` | `ConfigureIntegration` quando o método muda; `DetectCliTools` quando uma fonte passa a Cli |
| `IntegrationEvent.CliDetected` | `DetectCliTools` por ferramenta encontrada; `InstallCliTool` depois da instalação |

## Subscritores

- `ShellViewModel`: em `AccessMethodChanged` recarrega as definições; `CliDetected` é ignorado.
- `SyncActivity`: ignora os eventos de integração.

## Consultas do domínio (sem eventos)

`GetIntegrationStatus` (definições, identidades, tokens guardados, deteção das CLIs) e
`ListJiraBoards`.
