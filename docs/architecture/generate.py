# Generates docs/sequences/*.md, docs/architecture/architecture.json and architecture.html and the
# README links from one hand-curated inventory of the code (nodes, edges, flows). Run from anywhere:
#   python3 docs/architecture/generate.py
import json, os, re, glob

ROOT = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..'))
os.makedirs(f'{ROOT}/docs/sequences', exist_ok=True)
os.makedirs(f'{ROOT}/docs/architecture', exist_ok=True)

# ---------------------------------------------------------------- sequence diagrams (pt-PT)
SEQ = {}
SEQ['sincronizacao.md'] = '''# Sincronização

Command `SyncContributions`, disparado pelo `SyncCoordinator` (ciclo agendado ou "sincronizar
agora" a partir da `ShellViewModel`). Para cada fonte ativa: `SyncStarted` → fetch → atribuição
e ligação (serviços de domínio) → escrita → `SyncCompleted` ou `SyncFailed`. Uma fonte a falhar
nunca bloqueia as outras. Os eventos são publicados no `DomainEventBus` **depois** da escrita.

```mermaid
sequenceDiagram
    autonumber
    participant SC as SyncCoordinator (app)
    participant UC as SyncContributions
    participant SR as SettingsRepository
    participant DR as DeveloperRepository
    participant RES as IntegrationPortResolver
    participant SCP as SourceControlPort (GitHub / GitLab)
    participant ITP as IssueTrackerPort (Jira)
    participant ATT as ContributionAttribution
    participant LNK as ContributionLinker
    participant CR as ContributionRepository
    participant TSR as TicketRepository / SprintRepository
    participant LOG as SyncLogRepository
    participant BUS as DomainEventBus

    SC->>UC: invoke(sources?)
    UC->>SR: load()
    UC->>DR: me()
    loop por cada fonte ativa
        UC->>BUS: SyncStarted(source, method)
        alt GitHub ou GitLab
            UC->>RES: sourceControl(source, method)
            UC->>SCP: mergeRequests(me, window)
            UC->>BUS: SyncProgressed(MergeRequests, n)
            UC->>SCP: commits(me, window)
            UC->>BUS: SyncProgressed(Commits, n)
            UC->>SCP: reviews(me, window)
            UC->>BUS: SyncProgressed(Reviews, n)
            UC->>ATT: attribute(contribuições, identity, me)
            opt metrics.linkMergeRequestsByKey
                UC->>LNK: link(mergeRequests) — chave no título ou branch
            end
            UC->>CR: upsertAll(commits + MRs + revisões)
            UC->>BUS: SyncProgressed(Stored, n)
            UC->>BUS: ContributionsRecorded(n, source)
            UC->>BUS: MergeRequestLinkedToTicket(ref, key) × cada ligação nova
            UC->>BUS: ReviewRecorded(mr, outcome, Given | Received) × cada revisão
        else Jira
            UC->>RES: issueTracker(method)
            UC->>ITP: sprints(board)
            UC->>BUS: SyncProgressed(Sprints, n)
            UC->>ITP: tickets(me, window)
            Note over UC: guarda só os tickets em que tenho papel (assignee, reporter, commenter)
            UC->>BUS: SyncProgressed(Tickets, n)
            UC->>TSR: upsertAll(sprints) · upsertAll(tickets)
            UC->>BUS: SyncProgressed(Stored, n)
        end
        UC->>LOG: record(SyncLogEntry)
        alt SyncOutcome.Completed
            UC->>BUS: SyncCompleted(source, contributions, tickets, sprints)
        else SyncOutcome.Failed
            UC->>BUS: SyncFailed(source, SyncError)
        end
    end
    UC-->>SC: SyncReport
```

## Download da conta Kodeline

Antes da parte local, o `SyncCoordinator` corre `PullMetricsFromCloud`. Com a sincronização
desligada ou sem sessão, não faz nada e deixa uma linha no log. Pergunta à conta o que ela tem
(sem os corpos) e baixa, em lotes de 20, só as capturas que o desktop ainda não tem. Cada corpo
passa pela forma canónica (decodificado no contrato e recodificado como o desktop codifica as
suas capturas), para o fingerprint comparar com o delas. Uma falha aqui fica no log e nunca
falha a sincronização.

```mermaid
sequenceDiagram
    autonumber
    participant SC as SyncCoordinator (app)
    participant PM as PullMetricsFromCloud
    participant K as CloudSessionKeeper
    participant DP as MetricsDownloadPort (KodelineGraphQlCloud)
    participant CR as CloudMetricsRepository
    participant BUS as DomainEventBus

    SC->>PM: invoke()
    alt sincronização desligada ou sem sessão
        PM-->>SC: Disabled / NotSignedIn (com log)
    else
        PM->>K: authorized { latest(token) } — um só refresh se o token for recusado
        PM->>CR: heldIds()
        alt a conta não tem nada que falte aqui
            PM-->>SC: UpToDate
        else
            loop lotes de 20 ids
                PM->>K: authorized { fetch(ids, token) }
                PM->>CR: keep(corpo canónico + fingerprint) — um corpo fora do contrato é pulado
            end
            PM-->>SC: Downloaded(n)
        end
        opt offline, falha ou sessão terminada
            PM->>BUS: SessionExpired (só quando a sessão acabou)
            PM-->>SC: Deferred(error)
        end
    end
```

## Envio ao servidor Kodeline

Depois da parte local, o `SyncCoordinator` corre `SyncMetricsToCloud`. Com o envio desligado ou
sem sessão não faz nada, e deixa uma linha no log. Uma captura só entra na fila quando difere da
última da fila ou, sem nenhuma na fila, do último envio deste computador **e** da mais recente
da conta. Uma falha aqui fica no `SyncReport.cloud` e nunca falha a sincronização.

```mermaid
sequenceDiagram
    autonumber
    participant SC as SyncCoordinator (app)
    participant SM as SyncMetricsToCloud
    participant CM as CaptureMetrics
    participant Q as GetPerformanceOverview · ListContributions · ListTickets · GetVelocityHistory · GetReviewMetrics
    participant PQ as PendingMetricsRepository
    participant CR as CloudMetricsRepository
    participant PP as PublishPendingMetrics
    participant K as CloudSessionKeeper
    participant UP as MetricsUploadPort (KodelineGraphQlCloud)
    participant BUS as DomainEventBus

    SC->>SM: invoke()
    alt envio desligado ou sem sessão
        SM-->>SC: Disabled / NotSignedIn
    else
        SM->>CM: invoke()
        CM->>Q: cada módulo com a seleção padrão (sprint ativa; as últimas 8 na Velocidade)
        CM->>PQ: pending() · lastPushedHash(módulo, seleção)
        CM->>CR: held(módulo, seleção) — o que a conta tem
        CM->>PQ: enqueue(captura com chave nova) × só os corpos que mudaram
        SM->>PP: invoke()
        loop fila, da mais antiga
            PP->>K: accessToken() — refresh se faltar menos de 1 min
            PP->>UP: push(captura, token) — a mesma chave em cada retry
            alt aceite
                PP->>PQ: markPushed · remove
                PP->>CR: keep(captura com o id devolvido)
            else token recusado
                PP->>K: renew() — um só refresh
            else recusada pelo servidor
                PP->>PQ: remove
                PP->>BUS: MetricsRejected
            else offline ou falha retentável
                Note over PP: o resto fica na fila para a próxima sincronização
            end
        end
        PP->>BUS: MetricsPublished · MetricsDeferred · SessionExpired
        SM-->>SC: Sent(PublishReport)
    end
```

## Eventos produzidos

| Evento | Quando |
|---|---|
| `SyncEvent.SyncStarted` | antes do fetch de cada fonte |
| `SyncEvent.SyncProgressed` | após cada etapa (MergeRequests, Commits, Reviews, Sprints, Tickets, Stored) |
| `ContributionEvent.ContributionsRecorded` | após `upsertAll` das contribuições de uma fonte de código |
| `ContributionEvent.MergeRequestLinkedToTicket` | por cada MR que ganhou ligação a um ticket nesta sincronização |
| `ContributionEvent.ReviewRecorded` | por cada revisão guardada, com a direção relativa a mim |
| `SyncEvent.SyncCompleted` / `SyncFailed` | depois do registo no `SyncLogRepository` |

## Subscritores

- `SyncCoordinator`: em `SyncCompleted` do Jira corre `ComputeSprintVelocity` (ver [sprints.md](sprints.md)).
- `ShellViewModel`: `CloudEvent` → notificações (métricas enviadas, adiadas, recusadas, sessão expirada).
- `ShellViewModel`: alimenta a `SyncActivity` (passos, progresso por fonte), a central de notificações (`SyncFailed` → card de erro, fim do ciclo → card Info), recarrega as sprints e faz *bump* da versão dos dados para os ecrãs recarregarem.

## Consultas do domínio (sem eventos)

`GetPerformanceOverview` (`SprintScorer`, `VelocityCalculator`), `ListContributions`, `GetReviewMetrics`
(`ReviewMetricsCalculator`) e `GetWorkNetwork` (rede eu → sprints → tickets → MRs / PRs → comentários,
caminhos e alcance por BFS do kotlin-graphs) leem o que a sincronização escreveu.
'''

SEQ['sprints.md'] = '''# Sprints e velocidade

Dois commands: `CloseSprint`, corrido no início de cada ciclo de sincronização, e
`ComputeSprintVelocity`, corrido depois de o Jira sincronizar (ou logo a seguir ao ciclo quando
o Jira não está ativo). Ambos re-pontuam as sprints com os meus tickets através de
`VelocityCalculator.personal`.

## Fechar a sprint que terminou

```mermaid
sequenceDiagram
    autonumber
    participant SC as SyncCoordinator (app)
    participant UC as CloseSprint
    participant SPR as SprintRepository
    participant TR as TicketRepository
    participant SR as SettingsRepository
    participant AGG as Sprint (agregado)
    participant BUS as DomainEventBus

    SC->>UC: invoke()
    UC->>SPR: active()
    alt sem sprint ativa ou janela ainda não terminou
        UC-->>SC: null
    else a janela terminou
        UC->>SR: load()
        UC->>TR: bySprint(active.id)
        Note over UC: entregues = meus tickets Done · pontos com countUnpointedAsOne
        UC->>AGG: close(delivered)
        AGG-->>UC: Sprint fechada (Either)
        UC->>SPR: upsertAll([closed])
        UC->>BUS: SprintClosed(sprintId, committed, delivered)
        UC-->>SC: Sprint
    end
```

## Recalcular a velocidade

```mermaid
sequenceDiagram
    autonumber
    participant SC as SyncCoordinator (app)
    participant UC as ComputeSprintVelocity
    participant SPR as SprintRepository
    participant TR as TicketRepository
    participant SR as SettingsRepository
    participant VC as VelocityCalculator
    participant VR as VelocityReportRepository
    participant BUS as DomainEventBus

    BUS-->>SC: SyncCompleted(Jira)
    SC->>UC: invoke(lastN = 8)
    UC->>SPR: all()
    UC->>TR: all()
    UC->>SR: load()
    UC->>VC: personal(sprints, tickets, countUnpointedAsOne)
    VC-->>UC: sprints re-pontuadas (comprometido = meus tickets, entregue = os Done)
    UC->>VC: calculate(sprints, lastN)
    VC-->>UC: VelocityReport (série, média, previsibilidade, tendência)
    UC->>VR: save(report)
    UC->>BUS: VelocityRecalculated(report)
    UC-->>SC: VelocityReport
```

## Eventos produzidos

| Evento | Quando |
|---|---|
| `SprintEvent.SprintClosed` | depois de a sprint fechada ser guardada |
| `SprintEvent.VelocityRecalculated` | depois de o relatório ser guardado |

## Subscritores

- `ShellViewModel`: em ambos recarrega a lista de sprints e faz *bump* da versão dos dados.
- `SyncActivity`: regista o passo "sprint fechada" / "velocidade recalculada" no registo do ciclo.

## Consultas do domínio (sem eventos)

`GetVelocityHistory` (`VelocityCalculator`, `correlation` de Pearson entre dias com revisões e
pontos entregues), `ExportSprintReport` (CSV a partir do histórico), `ListSprints` (`SprintResolver`).
'''

SEQ['integracoes.md'] = '''# Integrações

Commands que ligam a app ao GitHub, GitLab e Jira e às ferramentas de linha de comandos
(`gh`, `glab`, `jira`). Todos correm a partir do ecrã de Ajustes; `DetectCliTools` corre dentro
de `GetIntegrationStatus`, cada vez que os Ajustes carregam. Cada fonte configura-se num assistente
(`IntegrationWizardDialog`): método, onde, credenciais, board (só Jira) e "Testar e guardar".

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

## Detetar as ferramentas de linha de comandos (ao carregar os Ajustes)

Só observa: o método de acesso de uma fonte é o que a pessoa escolhe ao configurar.

```mermaid
sequenceDiagram
    autonumber
    participant GS as GetIntegrationStatus
    participant UC as DetectCliTools
    participant SR as SettingsRepository
    participant LOC as CliLocatorPort
    participant SET as CliSetupPort
    participant BUS as DomainEventBus

    GS->>UC: invoke()
    UC->>SR: load() — para marcar a ferramenta da fonte configurada por CLI
    loop gh, glab, jira
        UC->>LOC: locate(tool)
        alt instalada
            UC->>BUS: CliDetected(tool)
            UC->>LOC: authStatus(tool) — glab sobre o host do GitLab configurado
        else não instalada
            UC->>SET: installer(tool) — quem a pode instalar
        end
    end
    UC-->>GS: List<CliDetection>
```

## Verificar a sessão do gh ou do glab (assistente, antes de guardar)

A deteção só conhece o host guardado; o assistente pergunta à CLI pela instância que está a
configurar. Nada é escrito.

```mermaid
sequenceDiagram
    autonumber
    participant VM as SettingsViewModel
    participant UC as VerifyCliSession
    participant RES as IntegrationPortResolver
    participant P as SourceControlPort (CLI)

    VM->>UC: invoke(source, instanceUrl)
    UC->>RES: sourceControl(candidata por CLI, token = null)
    UC->>P: whoAmI() — glab api user --hostname <host>
    P-->>UC: SourceIdentity | CliFailed
    UC-->>VM: quem está autenticado, ou o erro da CLI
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
| `IntegrationEvent.AccessMethodChanged` | `ConfigureIntegration` quando o método muda |
| `IntegrationEvent.CliDetected` | `DetectCliTools` por ferramenta encontrada; `InstallCliTool` depois da instalação |

## Subscritores

- `ShellViewModel`: em `AccessMethodChanged` recarrega as definições; `CliDetected` é ignorado.
- `SyncActivity`: ignora os eventos de integração.

## Consultas do domínio (sem eventos)

`GetIntegrationStatus` (definições, identidades, tokens guardados, deteção das CLIs) e
`ListJiraBoards`.
'''

SEQ['definicoes.md'] = '''# Definições

## Guardar as definições

`SaveSettings` escreve métricas, sincronização, aparência, idioma, tema, o campo de story
points e o auto-update, e publica o evento com as definições antes e depois. A UI calcula as diferenças
(`settingsChanges`) e mostra-as na central de notificações.

```mermaid
sequenceDiagram
    autonumber
    participant VM as SettingsViewModel
    participant UC as SaveSettings
    participant SR as SettingsRepository
    participant SET as Settings (agregado)
    participant BUS as DomainEventBus
    participant SH as ShellViewModel

    VM->>UC: invoke(metrics, sync, appearance, language, theme, storyPointsField, updates)
    UC->>SR: load()
    UC->>SET: withMetrics · withSync · withAppearance · withLanguage · withTheme · withUpdates · withIntegration(Jira.storyPointsField)
    UC->>SR: save(updated)
    UC->>BUS: SettingsSaved(before, after)
    UC-->>VM: Settings
    BUS-->>SH: SettingsSaved
    SH->>SH: settingsChanges(before, after) → card Info "Definições guardadas"
    VM->>SH: refreshSettings() — idioma, tema, fontes ativas
```

## Limpar a cache local (sem eventos)

```mermaid
sequenceDiagram
    autonumber
    participant VM as SettingsViewModel
    participant UC as ClearLocalCache
    participant CR as ContributionRepository
    participant TR as TicketRepository
    participant SPR as SprintRepository
    participant LOG as SyncLogRepository

    VM->>UC: invoke()
    UC->>CR: clear()
    UC->>TR: clear()
    UC->>SPR: clear()
    UC->>LOG: clear()
    UC-->>VM: Unit
```

## Eventos produzidos

| Evento | Quando |
|---|---|
| `SettingsEvent.SettingsSaved` | depois de `SettingsRepository.save` |

## Subscritores

- `ShellViewModel`: transforma o evento na notificação com uma linha por valor alterado.
- `SyncActivity`: ignora.

## Consultas do domínio (sem eventos)

`LoadSettings` e `GetIntegrationStatus`.
'''

SEQ['atualizacao.md'] = '''# Atualização

A versão nova vem do servidor Kodeline (`latestDesktopRelease`, sem sessão, só metadados), publicada
por `make release:publish:<env> VERSION=X.Y.Z` no kodeline-api. O instalador só se descarrega por
um link assinado que expira em 20 minutos, que o servidor só dá a uma conta com o pedido da beta
aprovado (`accountDesktopDownload`, com a sessão). Sem essa conta, a versão fica anunciada e o
"Página de download" leva à landing page do mesmo ambiente, que pede o código de convite. O
instalador só é aceite com o tamanho e o SHA-256 publicados e com a assinatura Ed25519 desse SHA-256
válida para a chave pública compilada na app (`AppInstallation.RELEASE_PUBLIC_KEY`). Uma app corrida
a partir do código (`./gradlew :app:run`, sem `jpackage.app-path`) nunca se atualiza.

## No arranque da app e de minuto a minuto

```mermaid
sequenceDiagram
    autonumber
    participant UCO as UpdateCoordinator
    participant REG as RegisterUpdateAgent
    participant AG as UpdateAgentPort (OsUpdateAgent)
    participant CHK as CheckForUpdate
    participant REL as ReleasePort (KodelineReleases)
    participant PUR as PendingUpdateRepository
    participant BUS as DomainEventBus
    participant SH as ShellViewModel

    UCO->>REG: invoke(executável)
    REG->>AG: register — LaunchAgent / tarefa / timer do systemd, só se mudou
    UCO->>CHK: invoke(versão atual, plataforma, ~/.kodeline/updates)
    CHK->>REL: latest(plataforma)
    alt nada mais novo
        CHK->>PUR: clear()
    else versão mais nova
        CHK->>PUR: save(PendingUpdate)
        CHK->>BUS: UpdateAvailable (só da primeira vez)
        opt auto-update ligado e sessão numa conta aprovada
            CHK->>REL: link(plataforma, access token) — accountDesktopDownload
            CHK->>REL: download(update, link, updates/X.Y.Z) — tamanho, SHA-256 e assinatura
            CHK->>PUR: save(com o instalador)
        end
    end
    loop de minuto a minuto
        UCO->>PUR: load() — o agente pode ter encontrado uma versão
        UCO-->>SH: available (UpdateStatus) → notificação com a página de download, uma vez por versão
    end
```

## Instalar (auto-update ligado)

```mermaid
sequenceDiagram
    autonumber
    participant UCO as UpdateCoordinator
    participant SC as SyncCoordinator
    participant INS as InstallPendingUpdate
    participant NI as UpdateInstallerPort (NativeUpdateInstaller)
    participant BUS as DomainEventBus
    participant M as Main

    UCO->>SC: exclusive { } — espera a sincronização em curso e não deixa outra começar
    SC->>INS: invoke()
    INS->>NI: install(instalador) — ajudante destacado que espera a app sair
    INS->>BUS: UpdateInstalling
    UCO->>M: quit() → a janela fecha
    NI->>NI: hdiutil + troca do .app / msiexec /qn / pkexec dpkg -i, e reabre a app
```

## O agente (`Kodeline --check-updates`)

Corrido pelo agendador do SO no login e de 6 em 6 horas, com ou sem a app aberta. Não instala.

```mermaid
sequenceDiagram
    autonumber
    participant OS as Agendador do SO
    participant UA as UpdateAgent
    participant CHK as CheckForUpdate
    participant N as DesktopNotifierPort (NativeDesktopNotifier)

    OS->>UA: Kodeline --check-updates
    UA->>CHK: invoke (descarrega com o auto-update ligado)
    opt versão vista pela primeira vez e a app fechada (app.lock livre)
        UA->>N: notify — osascript / notify-send / balão da bandeja
    end
```

## Eventos produzidos

| Evento | Quando |
|---|---|
| `UpdateEvent.UpdateAvailable` | depois de guardar uma versão nova vista pela primeira vez |
| `UpdateEvent.UpdateInstalling` | depois de o ajudante de instalação arrancar |
| `UpdateEvent.UpdateFailed` | quando a descarga, a verificação ou a instalação falham |

## Subscritores

- `ShellViewModel`: `UpdateInstalling` e `UpdateFailed` viram notificações. A versão disponível
  chega por `UpdateStatus`, para incluir a que o agente encontrou com a app fechada.
- `SyncActivity`: ignora.
'''

for name, body in SEQ.items():
    with open(f'{ROOT}/docs/sequences/{name}', 'w') as f:
        f.write(body)

# ---------------------------------------------------------------- architecture data (English)
LAYERS = [
    ('ui', 'UI (:ui:presentation, :ui:desktop)', '#4355B9'),
    ('app', 'App (:app, :app:shared, :apple)', '#00796B'),
    ('application', 'Application (:application)', '#7B1FA2'),
    ('domain', 'Domain (:domain)', '#D84315'),
    ('ports', 'Domain ports (:domain)', '#C62828'),
    ('infrastructure', 'Infrastructure (:infrastructure:*)', '#546E7A'),
    ('external', 'External systems', '#263238'),
    ('core', 'Core (:core:*)', '#8E24AA'),
]

N = []  # nodes
def node(id, label, layer, kind, module, description, symbol=None, file=None):
    N.append(dict(id=id, label=label, layer=layer, kind=kind, module=module, description=description, symbol=symbol or label, file=file))

# UI
for scr, vm, dest in [('OverviewScreen', 'OverviewViewModel', 'Overview'), ('ContributionsScreen', 'ContributionsViewModel', 'Code'),
                      ('TicketsScreen', 'TicketsViewModel', 'Tickets'), ('VelocityScreen', 'VelocityViewModel', 'Velocity'),
                      ('ReviewsScreen', 'ReviewsViewModel', 'Reviews'), ('NetworkScreen', 'NetworkViewModel', 'Network'),
                      ('SettingsScreen', 'SettingsViewModel', 'Settings')]:
    node(scr, scr, 'ui', 'screen', ':ui:desktop', f'Compose screen (Material 3) for the "{dest}" destination, on the JVM (Windows, Linux) and natively on macOS; observes its view model state and renders cards, charts and tables.')
    node(vm, vm, 'ui', 'view-model', ':ui:presentation', f'Screen view model for "{dest}": reloads through its use case when the sprint selection, the data version or its own inputs change.')
node('ShellViewModel', 'ShellViewModel', 'ui', 'view-model', ':ui:presentation', 'Shared shell state: destination, sprint selection, sync running flag and countdown, notification centre, language and theme, the Kodeline account and sending switch (with the dialog before a manual sync that sends), a new version (UpdateStatus); subscribes to the DomainEventBus.')
node('SyncActivity', 'SyncActivity', 'ui', 'state', ':ui:presentation', 'Pure reducer of sync events into the steps and per-source progress shown during a cycle.')
node('Notifications', 'Notifications', 'ui', 'state', ':ui:presentation', 'Pure reducer for the notification centre: sync failures, completed cycles, failed actions, saved settings, a new version (with its download link) and installing or failing to.')
node('UiViewModels', 'UiViewModels', 'ui', 'composition', ':ui:presentation', 'Bundle of every view model, built by the composition root; the UI never constructs use cases or adapters.')
node('KodelineTheme', 'KodelineTheme', 'ui', 'theme', ':ui:desktop', 'Material 3 theme: the original design (Default) or one of five palette themes, light and dark.')
node('NetworkLayouts', 'NetworkLayouts', 'ui', 'state', ':ui:presentation', 'Deterministic layouts of the work network for its Compose canvas: hierarchical (longest-path levels, barycentre ordering), horizontal or vertical, and organic (Fruchterman–Reingold).')
node('Strings', 'Strings', 'ui', 'i18n', ':ui:presentation', 'Every UI text in Portuguese and English, with the formats (Format); the language is a StateFlow both UIs redraw on.')
# App
node('Main', 'Main', 'app', 'entry-point', ':app', 'JVM desktop entry point (Windows, Linux): reads the logging config; with --check-updates runs the UpdateAgent and exits; otherwise holds app.lock, starts the AppGraph and opens the window with the theme resolved from the settings, closing it when the auto-update asks to quit.')
node('UpdateAgent', 'UpdateAgent', 'app', 'entry-point', ':app:shared', 'Kodeline --check-updates, run by the OS scheduler at login and every 6 hours: checks for a new version (downloading it with auto-update on) and, the first time it sees one with the app closed, notifies through the system. Never installs.')
node('UpdateCoordinator', 'UpdateCoordinator', 'app', 'scheduler', ':app:shared', 'Installed builds only: at startup registers the update agent and checks; every minute reads the pending version for the UI (UpdateStatus) and, with auto-update on, downloads it and installs it inside SyncCoordinator.exclusive, then quits. A failed version is not retried until the next start.')
node('AppInstallation', 'AppInstallation', 'app', 'support', ':app:shared', 'This copy of the app: version (BuildProfile.VERSION, or the Info.plist on macOS), platform, installed executable (jpackage.app-path, or the release bundle\'s), downloads folder, the release public key; AppLock tells the agent whether the app is open.')
node('AppGraph', 'AppGraph', 'app', 'composition-root', ':app', 'JVM composition root (Koin): KodelineModules plus the JVM adapters (process runner, CIO client, secret store, Ed25519 through the JDK, AWT tray); starts the scheduler, the auto-update and the view models.')
node('AppleGraph', 'AppleGraph', 'app', 'composition-root', ':apple', 'macOS composition root (Koin) in KodelineKit.framework: KodelineModules plus the native adapters (posix_spawn runner, Darwin client, keychain, NSSavePanel, CryptoKit\'s Ed25519 from Swift); start for the window, checkForUpdates for launchd.')
node('KodelineModules', 'KodelineModules', 'app', 'composition', ':app:shared', 'The Koin bindings both roots share: repositories, adapters built the same way everywhere, use cases, the scheduler, the auto-update and the view models.')
node('KodelineApp', 'KodelineMac', 'app', 'entry-point', ':apple · macos/', 'The native macOS app: main.swift runs --check-updates without a window, else sets the menu and opens KodelineMac, the Compose window (the same KodelineApp and KodelineTheme as the JVM) over AppleGraph.', file='apple/src/macosMain/kotlin/io/kodeline/apple/KodelineWindow.kt')
node('SavePanelFileSaver', 'SavePanelFileSaver', 'app', 'adapter', ':apple', 'The macOS save dialog used by the CSV export.')
node('SyncCoordinator', 'SyncCoordinator', 'app', 'scheduler', ':app:shared', 'One sync cycle: close an ended sprint, sync every enabled source, recompute velocity after Jira, then send the metrics to the Kodeline server when sending is on; schedules the next cycle one frequency after the last one ended. exclusive { } runs a block with no sync running (the auto-update installs there).')
node('ResilientMetricsUpload', 'ResilientMetricsUpload', 'app', 'decorator', ':app:shared', 'MetricsUploadPort decorator: three tries with backoff for Offline and Retryable within one sync.')
node('SettingsIntegrationPortResolver', 'SettingsIntegrationPortResolver', 'app', 'resolver', ':app:shared', 'Picks the REST/GraphQL or CLI adapter for a source from the saved access method.')
node('AwtFileSaver', 'AwtFileSaver', 'app', 'adapter', ':app', 'AWT save dialog used by the CSV export on Windows and Linux.')
# Application
UC = {
 'SyncContributions': 'Command. For every enabled source: SyncStarted, fetch, attribute, link, store, SyncCompleted/SyncFailed. One source failing never blocks the others.',
 'CloseSprint': 'Command. Closes the active sprint once its window has ended, scoring my delivered points; publishes SprintClosed.',
 'ComputeSprintVelocity': 'Command. Re-scores every sprint with my tickets and stores the VelocityReport; publishes VelocityRecalculated.',
 'ConfigureIntegration': 'Command. Validates a source configuration and token through candidate ports (whoAmI(), plus two days of merge requests for GitHub/GitLab), then saves them, links the identity to the developer; publishes AccessMethodChanged when the method changes. A failed validation writes nothing.',
 'SetUpJira': 'Command. Configures jira-cli when chosen, then runs ConfigureIntegration for Jira with the credentials, which it stores after validating them.',
 'ListJiraBoards': 'Query. Lists Jira projects and boards through an API port built from credentials not saved yet.',
 'VerifyCliSession': 'Query. Who gh or glab is signed in as, through a CLI port for an instance not saved yet (the wizard\'s Verify).',
 'DetectCliTools': 'Command (run by GetIntegrationStatus). Locates gh, glab and jira and asks who is signed in; never changes an access method; publishes CliDetected.',
 'InstallCliTool': 'Command. Installs a CLI the user agreed to install and confirms it is on the PATH; publishes CliDetected.',
 'SaveSettings': 'Command. Writes metrics, sync, appearance, language, theme, story points field and auto-update; publishes SettingsSaved(before, after).',
 'CheckForUpdate': 'Command. Asks the server for the newest version for this platform; one newer than the app is kept as pending (UpdateAvailable the first time) and, with auto-update on and a session on an approved account, downloaded through a signed link and verified; nothing newer clears it.',
 'InstallPendingUpdate': 'Command. Hands the verified installer to the system; publishes UpdateInstalling, or UpdateFailed.',
 'RegisterUpdateAgent': 'Command. Registers Kodeline --check-updates with the OS scheduler.',
 'LoadSettings': 'Query. Loads the settings.',
 'ClearLocalCache': 'Command. Clears contributions, tickets, sprints and the sync log. No events.',
 'GetIntegrationStatus': 'Query. Settings, identities, stored tokens and CLI detection for the settings screen.',
 'ListSprints': 'Query. Sprint options for the selector, through the SprintResolver.',
 'GetPerformanceOverview': 'Query. Scorecard, velocity series, activity and commits per repository for the selected sprints.',
 'ListContributions': 'Query. My merge requests, commits and reviews with filters, plus the time-to-merge series.',
 'ListTickets': 'Query. My tickets per status, cycle time, points by type, involvement by role, and per ticket its comments, linked MRs (with files changed) and linked tickets for the density heat map.',
 'GetVelocityHistory': 'Query. Velocity rows per sprint with tickets, merged MRs, reviews and the review-time correlation.',
 'ExportSprintReport': 'Query. CSV of the velocity history.',
 'GetReviewMetrics': 'Query. Reviews given and received, first response and review time per sprint.',
 'SignInToCloud': 'Command. Logs in to the Kodeline server and starts the session (refresh token to the SecretStore, account persisted) with an empty queue and no copy of an account; publishes SignedIn.',
 'RegisterCloudAccount': 'Command. Creates the Kodeline account, then signs in to it.',
 'SignOutOfCloud': 'Command. Ends the session on the server (best effort) and here, turns sending off and empties the queue and the copy of the account\'s metrics; publishes SignedOut.',
 'SetMetricsSharing': 'Command. The "send metrics when syncing" switch; refuses to turn on without a session; publishes SettingsSaved.',
 'CaptureMetrics': 'Command. Each module as its screen shows it with nothing selected, in the server contract; queues the bodies that differ from the last one queued, or else from both this desktop\'s last push and the account\'s latest, each with its idempotency key.',
 'PullMetricsFromCloud': 'Command. The sync cycle\'s first step when sending is on and signed in: lists what the account holds and downloads, 20 at a time, the captures this desktop lacks into its copy, each made canonical; answers a CloudPullOutcome, never fails.',
 'PublishPendingMetrics': 'Command. Sends the queue oldest first, keeping each sent capture with its id as the account\'s latest: one refresh on a refused token, stops when offline or failing, drops refused captures; publishes MetricsPublished / MetricsDeferred / MetricsRejected / SessionExpired.',
 'SyncMetricsToCloud': 'Command. The sync cycle\'s cloud step (capture, then publish) when sending is on and signed in; answers a CloudSyncOutcome, never fails.',
 'GetCloudStatus': 'Query. Account, sending switch, server, queue size and last push for the settings card and the rail.',
 'GetWorkNetwork': 'Query. The work network: me → selected sprints → my tickets → linked merge requests, plus the merge requests I reviewed and my comments; NetworkView answers paths from me, reachability, what stays visible under collapsed nodes, and text search, with kotlin-graphs BFS.',
}
for k, d in UC.items():
    node(k, k, 'application', 'command' if d.startswith('Command') else 'query', ':application', d)
node('SprintResolver', 'SprintResolver', 'application', 'support', ':application', 'Resolves a sprint selection: the requested sprints or the default (active sprint, else the current period from the settings).')
node('IntegrationPortResolver', 'IntegrationPortResolver', 'application', 'port', ':application', 'Application-level port: gives the SourceControlPort / IssueTrackerPort for a source and access method.')
node('InMemoryDomainEventBus', 'InMemoryDomainEventBus', 'application', 'adapter', ':application', 'SharedFlow-backed DomainEventBus used in production.')
node('AppClock', 'AppClock', 'application', 'support', ':application', 'Injected clock and time zone; also derives the sync window from the settings.')
node('CloudSessionKeeper', 'CloudSessionKeeper', 'application', 'support', ':application', 'Owns the Kodeline session: the account, the refresh token in the SecretStore and the access token in memory only; one refresh at a time.')
# Domain
for k, d in {
 'Ticket': 'Aggregate. A Jira issue with status, points, sprint, my roles (assignee, reporter, commenter), all comments, its issue links and cycle timestamps; intent methods start, sendToReview, markDone.',
 'Sprint': 'Aggregate. A sprint window with committed and delivered points; intent methods activate, close, commit, record.',
 'Contribution': 'Aggregate (sealed). MergeRequest, Commit and Review from GitHub or GitLab, attributed to a developer.',
 'Developer': 'Aggregate. Me, with one identity per source (linkIdentity).',
 'Settings': 'Aggregate. Integrations, metrics, sync, appearance, language, theme, cloud (sending switch and server) and updates (auto-update switch).',
 'PendingUpdate': 'Value. The newest version found (AvailableUpdate: version, download URL, size, SHA-256, signature) and, once verified, its installer.',
 'DomainEvent': 'Sealed events: SyncEvent, ContributionEvent, SprintEvent, IntegrationEvent, SettingsEvent, CloudEvent, UpdateEvent, each with occurredAt.',
 'DomainError': 'Sealed errors: Validation, SourceControl, IssueTracker, Persistence, SecretStore, System, Sync, Cloud, Update. Every fallible function returns Either.',
 'VelocityCalculator': 'Domain service. Re-scores sprints with my tickets (personal) and computes the velocity report (average, predictability, trend).',
 'SprintScorer': 'Domain service. Scorecard for a sprint selection: my contributions in the windows and my done tickets.',
 'CycleTimeCalculator': 'Domain service. Cycle time of done tickets: average and median per type.',
 'ReviewMetricsCalculator': 'Domain service. Reviews given and received, first response and review time.',
 'ContributionAttribution': 'Domain service. Maps source logins onto the canonical developer id.',
 'ContributionLinker': 'Domain service. Links merge requests to tickets by the key in the title or the source branch.',
 'Statistics': 'Domain service. Median, average and Pearson correlation.',
}.items():
    node(k, k, 'domain', 'aggregate' if d.startswith('Aggregate') else ('service' if d.startswith('Domain service') else 'type'), ':domain', d)
# Ports
for k, d in {
 'SourceControlPort': 'whoAmI, mergeRequests, commits, reviews for GitHub or GitLab.',
 'IssueTrackerPort': 'whoAmI, sprints, tickets, boards, projects for Jira.',
 'ContributionRepository': 'upsertAll, inWindow, recent, clear.',
 'TicketRepository': 'upsertAll, find, bySprint, inWindow, all, clear.',
 'SprintRepository': 'upsertAll, find, all, active, clear.',
 'DeveloperRepository': 'save, me.',
 'SettingsRepository': 'load, save.',
 'SyncLogRepository': 'record, latest, clear.',
 'VelocityReportRepository': 'save, latest.',
 'SecretStore': 'get, put, delete of tokens by SecretKey.',
 'CliLocatorPort': 'locate a CLI tool and read its auth status.',
 'CliSetupPort': 'installer, install, configureJira.',
 'DomainEventBus': 'events (SharedFlow) and publish.',
 'CloudAccountPort': 'register, login, refresh (rotates the refresh token), logout on the Kodeline server.',
 'MetricsUploadPort': 'push(capture, accessToken) of one module capture.',
 'MetricsDownloadPort': 'latest(accessToken): what the account holds, without bodies; fetch(ids, accessToken): the bodies, at most 20 ids.',
 'CloudMetricsRepository': 'Per module and selection, the newest capture the account is known to hold (downloaded or sent from here).',
 'PendingMetricsRepository': 'The queue of captures to send and the last body sent per module and selection.',
 'CloudAccountRepository': 'The signed-in Kodeline account.',
 'ReleasePort': 'latest(platform): the newest version on the Kodeline server (metadata); link(platform, accessToken): a signed link for an approved account; download(update, link, directory): the installer, kept only when verified.',
 'PendingUpdateRepository': 'The newest version found, shared by the app and the update agent.',
 'UpdateInstallerPort': 'install(installer): replaces the app once it quits and opens it again.',
 'UpdateAgentPort': 'register(executable): the OS scheduler runs --check-updates.',
 'DesktopNotifierPort': 'notify(title, text, link) through the operating system.',
}.items():
    node(k, k, 'ports', 'port', ':domain', 'Port (interface). ' + d)
# Infrastructure
for k, mod, d in [
 ('GitHubGraphqlSourceControl', ':infrastructure:github', 'SourceControlPort over the GitHub GraphQL API with a token.'),
 ('GitHubCliSourceControl', ':infrastructure:github', 'SourceControlPort over the gh CLI (GraphQL through gh api).'),
 ('GitLabRestSourceControl', ':infrastructure:gitlab', 'SourceControlPort over the GitLab REST API with a token.'),
 ('GitLabCliSourceControl', ':infrastructure:gitlab', 'SourceControlPort over the glab CLI.'),
 ('JiraRestIssueTracker', ':infrastructure:jira', 'IssueTrackerPort over the Jira Cloud REST API (JQL: assignee, reporter or watcher).'),
 ('JiraCliIssueTracker', ':infrastructure:jira', 'IssueTrackerPort over jira-cli.'),
 ('SqlDelightContributionRepository', ':infrastructure:persistence', 'ContributionRepository on SQLite through SQLDelight.'),
 ('SqlDelightTicketRepository', ':infrastructure:persistence', 'TicketRepository on SQLite.'),
 ('SqlDelightSprintRepository', ':infrastructure:persistence', 'SprintRepository on SQLite.'),
 ('SqlDelightDeveloperRepository', ':infrastructure:persistence', 'DeveloperRepository on SQLite.'),
 ('SqlDelightSettingsRepository', ':infrastructure:persistence', 'SettingsRepository on SQLite (schema migrations in sqldelight/migrations/<n>.sqm).'),
 ('SqlDelightPendingUpdateRepository', ':infrastructure:persistence', 'PendingUpdateRepository on SQLite (table pending_update, one row).'),
 ('KodelineReleases', ':infrastructure:kodeline', 'ReleasePort: latestDesktopRelease (anonymous GraphQL), accountDesktopDownload (signed link, 20 minutes, for an approved account) and the installer through that link, checked for size, SHA-256 and the Ed25519 signature.'),
 ('NativeUpdateInstaller', ':infrastructure:system', 'UpdateInstallerPort: a detached helper waits for the app to quit, installs (hdiutil + .app swap, msiexec /qn, pkexec dpkg -i) and reopens it.'),
 ('OsUpdateAgent', ':infrastructure:system', 'UpdateAgentPort: LaunchAgent (macOS), Task Scheduler (Windows) or systemd user timer (Linux), written only when it changed.'),
 ('NativeDesktopNotifier', ':infrastructure:system', 'DesktopNotifierPort: osascript, notify-send or a Windows tray balloon.'),
 ('SqlDelightSyncLogRepository', ':infrastructure:persistence', 'SyncLogRepository on SQLite.'),
 ('KodelineDatabaseFactory', ':infrastructure:persistence', 'Opens the SQLite file and applies the migrations.'),
 ('SqlDelightPendingMetricsRepository', ':infrastructure:persistence', 'PendingMetricsRepository on SQLite.'),
 ('SqlDelightCloudAccountRepository', ':infrastructure:persistence', 'CloudAccountRepository on SQLite.'),
 ('SqlDelightCloudMetricsRepository', ':infrastructure:persistence', 'CloudMetricsRepository on SQLite (table cloud_metrics).'),
 ('KodelineGraphQlCloud', ':infrastructure:kodeline', 'CloudAccountPort, MetricsUploadPort and MetricsDownloadPort over the Kodeline server\'s GraphQL API (5 s to connect, 15 s per call).'),
 ('InMemoryVelocityReportRepository', ':domain', 'VelocityReportRepository kept in memory (the report is recomputed each cycle).'),
 ('MacOsKeychainSecretStore', ':infrastructure:system', 'SecretStore on the macOS Keychain (security CLI).'),
 ('EncryptedFileSecretStore', ':infrastructure:system', 'SecretStore on an encrypted file for other operating systems.'),
 ('PathCliLocator', ':infrastructure:system', 'CliLocatorPort: finds gh, glab and jira on the PATH and asks their auth status.'),
 ('HomebrewCliSetup', ':infrastructure:system', 'CliSetupPort: installs tools with Homebrew and configures jira-cli.'),
 ('ShellPath', ':infrastructure:system', 'The PATH a terminal would have: current + login shell (-l) + Homebrew and ~/.local/bin, so a packaged app still finds gh, glab and jira.'),
]:
    node(k, k, 'infrastructure', 'adapter', mod, d)
# External
for k, d in {'GitHub': 'GitHub GraphQL API or the gh CLI.', 'GitLab': 'GitLab REST API or the glab CLI.', 'Jira': 'Jira Cloud REST API or jira-cli.',
             'SQLite': '~/.kodeline/kodeline.db', 'Kodeline': 'The Kodeline server (kodeline-api), GraphQL at <apiUrl>/graphql.', 'Keychain': 'macOS Keychain (or the encrypted file elsewhere).', 'Homebrew': 'brew, used to install the CLIs.',
             'System': 'The operating system: its scheduler (launchd, Task Scheduler, systemd), installers (hdiutil, msiexec, dpkg) and notifications.'}.items():
    node(k, k, 'external', 'external', '-', d)
# Core
node('KodelineLogger', 'KodelineLogger', 'core', 'logging', ':core:logging', '5W logging (what/where/who/why/metadata) with LOG_LEVEL and LOG_FORMAT read once at startup.')
node('CommandRunner', 'CommandRunner', 'core', 'process', ':core:process', 'Runs external processes (gh, glab, jira, brew, security) for the CLI adapters; bare names are resolved on the PATH it hands the child.')

# resolve files
def find_file(symbol):
    pat = re.compile(r'\b(class|object|interface|enum class|sealed interface|fun interface|abstract class|data class|fun)\s+' + re.escape(symbol) + r'\b')
    hits = []
    for path in glob.glob(f'{ROOT}/**/src/*Main/**/*.kt', recursive=True):
        if '/build/' in path: continue
        try:
            text = open(path).read()
        except Exception:
            continue
        if pat.search(text):
            hits.append(os.path.relpath(path, ROOT))
    hits.sort(key=lambda p: (0 if p.split('/')[0] in ('domain','application','ui','app','infrastructure','core') else 1, len(p)))
    if not hits:
        hits = [os.path.relpath(p, ROOT) for p in glob.glob(f'{ROOT}/**/src/*Main/**/{symbol}.kt', recursive=True) if '/build/' not in p]
    return hits[0] if hits else None
for n in N:
    if n['layer'] != 'external':
        n['file'] = n['file'] or find_file(n['symbol'])
    n.pop('symbol')
missing = [n['id'] for n in N if n['layer'] != 'external' and not n['file']]

E = []
edge_ids = set()
def edge(a, b, kind='calls', label=None):
    eid = f'{a}->{b}:{kind}'
    if eid in edge_ids: return
    edge_ids.add(eid)
    E.append(dict(id=eid, **{'from': a, 'to': b}, kind=kind, label=label))

# UI
for scr, vm in [('OverviewScreen','OverviewViewModel'),('ContributionsScreen','ContributionsViewModel'),('TicketsScreen','TicketsViewModel'),('VelocityScreen','VelocityViewModel'),('ReviewsScreen','ReviewsViewModel'),('NetworkScreen','NetworkViewModel'),('SettingsScreen','SettingsViewModel')]:
    edge(scr, vm, 'observes'); edge(scr, 'ShellViewModel', 'observes'); edge(scr, 'Strings', 'uses'); edge(scr, 'KodelineTheme', 'uses')
for vm in ['OverviewViewModel','ContributionsViewModel','TicketsViewModel','VelocityViewModel','ReviewsViewModel','NetworkViewModel','SettingsViewModel']:
    edge(vm, 'ShellViewModel', 'observes')
edge('OverviewViewModel','GetPerformanceOverview'); edge('ContributionsViewModel','ListContributions'); edge('TicketsViewModel','ListTickets')
edge('VelocityViewModel','GetVelocityHistory'); edge('VelocityViewModel','ExportSprintReport'); edge('VelocityViewModel','AwtFileSaver')
edge('ReviewsViewModel','GetReviewMetrics'); edge('NetworkViewModel','GetWorkNetwork')
for uc in ['GetIntegrationStatus','ConfigureIntegration','SaveSettings','ClearLocalCache','InstallCliTool','SetUpJira','ListJiraBoards','VerifyCliSession','SignInToCloud','RegisterCloudAccount','SignOutOfCloud','SetMetricsSharing']:
    edge('SettingsViewModel', uc)
edge('ShellViewModel','GetCloudStatus','calls','rail indicator · asks before a manual sync that sends')
edge('ShellViewModel','ListSprints'); edge('ShellViewModel','LoadSettings'); edge('ShellViewModel','SyncCoordinator','calls','syncNow / nextSyncAt')
edge('ShellViewModel','UpdateCoordinator','observes','available (UpdateStatus)'); edge('ShellViewModel','DomainEventBus','subscribes'); edge('ShellViewModel','SyncActivity','uses'); edge('ShellViewModel','Notifications','uses'); edge('ShellViewModel','Strings','uses')
edge('UiViewModels','ShellViewModel','holds')
for vm in ['OverviewViewModel','ContributionsViewModel','TicketsViewModel','VelocityViewModel','ReviewsViewModel','NetworkViewModel','SettingsViewModel']:
    edge('UiViewModels', vm, 'holds')
# App
edge('Main','AppGraph'); edge('Main','KodelineTheme','uses'); edge('Main','KodelineLogger','configures')
edge('AppGraph','KodelineModules','uses'); edge('AppleGraph','KodelineModules','uses'); edge('KodelineApp','AppleGraph','calls','start · checkForUpdates')
edge('AppleGraph','KodelineDatabaseFactory'); edge('AppleGraph','ShellPath','calls','resolve PATH at startup'); edge('AppleGraph','SyncCoordinator','calls','start'); edge('AppleGraph','UpdateCoordinator','calls','start'); edge('AppleGraph','UiViewModels','calls','start'); edge('AppleGraph','UpdateAgent','calls','--check-updates')
for a in ['MacOsKeychainSecretStore','NativeDesktopNotifier','SavePanelFileSaver','KodelineReleases']:
    edge('AppleGraph', a, 'binds')
edge('VelocityViewModel','SavePanelFileSaver'); edge('NetworkScreen','NetworkLayouts','uses')
edge('AppGraph','KodelineDatabaseFactory'); edge('AppGraph','ShellPath','calls','resolve PATH at startup'); edge('ShellPath','CommandRunner','uses'); edge('AppGraph','SyncCoordinator','calls','start'); edge('AppGraph','UpdateCoordinator','calls','start'); edge('AppGraph','AppInstallation','uses'); edge('AppGraph','UiViewModels','calls','start')
for a in ['GitHubGraphqlSourceControl','GitHubCliSourceControl','GitLabRestSourceControl','GitLabCliSourceControl','JiraRestIssueTracker','JiraCliIssueTracker','SqlDelightContributionRepository','SqlDelightTicketRepository','SqlDelightSprintRepository','SqlDelightDeveloperRepository','SqlDelightSettingsRepository','SqlDelightSyncLogRepository','InMemoryVelocityReportRepository','MacOsKeychainSecretStore','EncryptedFileSecretStore','PathCliLocator','HomebrewCliSetup','InMemoryDomainEventBus','SettingsIntegrationPortResolver','AwtFileSaver','KodelineGraphQlCloud','ResilientMetricsUpload','SqlDelightPendingMetricsRepository','SqlDelightCloudAccountRepository','SqlDelightCloudMetricsRepository','SqlDelightPendingUpdateRepository','KodelineReleases','NativeUpdateInstaller','OsUpdateAgent','NativeDesktopNotifier']:
    edge('AppGraph', a, 'binds')
edge('Main','UpdateAgent','calls','--check-updates'); edge('UpdateAgent','AppInstallation','uses'); edge('UpdateAgent','CheckForUpdate'); edge('UpdateAgent','DesktopNotifierPort')
edge('UpdateCoordinator','RegisterUpdateAgent'); edge('UpdateCoordinator','CheckForUpdate'); edge('UpdateCoordinator','InstallPendingUpdate'); edge('UpdateCoordinator','PendingUpdateRepository'); edge('UpdateCoordinator','SettingsRepository')
edge('UpdateCoordinator','SyncCoordinator','calls','exclusive { install }'); edge('UpdateCoordinator','Main','calls','quit')
edge('SyncCoordinator','PullMetricsFromCloud'); edge('SyncCoordinator','SyncMetricsToCloud'); edge('ResilientMetricsUpload','MetricsUploadPort','implements'); edge('ResilientMetricsUpload','KodelineGraphQlCloud','decorates')
edge('SyncCoordinator','CloseSprint'); edge('SyncCoordinator','SyncContributions'); edge('SyncCoordinator','ComputeSprintVelocity'); edge('SyncCoordinator','SettingsRepository'); edge('SyncCoordinator','DomainEventBus','subscribes')
edge('SettingsIntegrationPortResolver','IntegrationPortResolver','implements'); edge('SettingsIntegrationPortResolver','SettingsRepository')
for a in ['GitHubGraphqlSourceControl','GitHubCliSourceControl','GitLabRestSourceControl','GitLabCliSourceControl','JiraRestIssueTracker','JiraCliIssueTracker']:
    edge('SettingsIntegrationPortResolver', a, 'resolves')
# Application -> ports / services
deps = {
 'SyncContributions': ['SettingsRepository','DeveloperRepository','IntegrationPortResolver','ContributionRepository','TicketRepository','SprintRepository','SyncLogRepository','DomainEventBus','AppClock','SourceControlPort','IssueTrackerPort','ContributionAttribution','ContributionLinker'],
 'CloseSprint': ['SprintRepository','TicketRepository','SettingsRepository','DomainEventBus','AppClock','Sprint'],
 'ComputeSprintVelocity': ['SprintRepository','TicketRepository','SettingsRepository','VelocityReportRepository','DomainEventBus','AppClock','VelocityCalculator'],
 'ConfigureIntegration': ['SettingsRepository','SecretStore','DeveloperRepository','IntegrationPortResolver','DomainEventBus','AppClock','SourceControlPort','IssueTrackerPort','Developer'],
 'SetUpJira': ['CliSetupPort','SecretStore','ConfigureIntegration'],
 'ListJiraBoards': ['IntegrationPortResolver','SecretStore','IssueTrackerPort'],
 'VerifyCliSession': ['IntegrationPortResolver','SourceControlPort'],
 'DetectCliTools': ['CliLocatorPort','CliSetupPort','SettingsRepository','DomainEventBus','AppClock'],
 'InstallCliTool': ['CliSetupPort','CliLocatorPort','DomainEventBus','AppClock'],
 'SaveSettings': ['SettingsRepository','DomainEventBus','AppClock','Settings'],
 'LoadSettings': ['SettingsRepository'],
 'ClearLocalCache': ['ContributionRepository','TicketRepository','SprintRepository','SyncLogRepository'],
 'GetIntegrationStatus': ['SettingsRepository','DeveloperRepository','SyncLogRepository','DetectCliTools','SecretStore'],
 'ListSprints': ['SprintResolver'],
 'GetPerformanceOverview': ['SprintRepository','SprintResolver','ContributionRepository','TicketRepository','DeveloperRepository','SyncLogRepository','SettingsRepository','AppClock','SprintScorer','VelocityCalculator'],
 'ListContributions': ['ContributionRepository','SprintResolver','DeveloperRepository','SettingsRepository'],
 'ListTickets': ['TicketRepository','SprintResolver','ContributionRepository','SettingsRepository','CycleTimeCalculator'],
 'GetVelocityHistory': ['SprintRepository','TicketRepository','ContributionRepository','DeveloperRepository','SettingsRepository','VelocityCalculator','Statistics'],
 'ExportSprintReport': ['GetVelocityHistory'],
 'GetReviewMetrics': ['ContributionRepository','SprintRepository','SprintResolver','DeveloperRepository','SettingsRepository','ReviewMetricsCalculator','VelocityCalculator'],
 'GetWorkNetwork': ['TicketRepository','ContributionRepository','SprintResolver','DeveloperRepository','SettingsRepository'],
 'SprintResolver': ['SprintRepository','SettingsRepository','AppClock'],
 'CloudSessionKeeper': ['CloudAccountPort','CloudAccountRepository','SecretStore','AppClock'],
 'SignInToCloud': ['CloudAccountPort','CloudSessionKeeper','PendingMetricsRepository','CloudMetricsRepository','SettingsRepository','DomainEventBus','AppClock'],
 'RegisterCloudAccount': ['CloudAccountPort','SettingsRepository','SignInToCloud'],
 'SignOutOfCloud': ['CloudAccountPort','CloudSessionKeeper','PendingMetricsRepository','CloudMetricsRepository','SettingsRepository','DomainEventBus','AppClock'],
 'SetMetricsSharing': ['CloudSessionKeeper','SettingsRepository','DomainEventBus','AppClock'],
 'CaptureMetrics': ['GetPerformanceOverview','ListContributions','ListTickets','GetVelocityHistory','GetReviewMetrics','SprintResolver','PendingMetricsRepository','CloudMetricsRepository','AppClock'],
 'PublishPendingMetrics': ['MetricsUploadPort','CloudSessionKeeper','PendingMetricsRepository','CloudMetricsRepository','DomainEventBus','AppClock'],
 'PullMetricsFromCloud': ['GetCloudStatus','MetricsDownloadPort','CloudSessionKeeper','CloudMetricsRepository','DomainEventBus','AppClock'],
 'SyncMetricsToCloud': ['GetCloudStatus','CaptureMetrics','PublishPendingMetrics'],
 'GetCloudStatus': ['CloudSessionKeeper','PendingMetricsRepository','SettingsRepository'],
 'CheckForUpdate': ['ReleasePort','PendingUpdateRepository','SettingsRepository','CloudSessionKeeper','DomainEventBus','AppClock','PendingUpdate'],
 'InstallPendingUpdate': ['UpdateInstallerPort','PendingUpdateRepository','DomainEventBus','AppClock'],
 'RegisterUpdateAgent': ['UpdateAgentPort'],
}
for uc, ds in deps.items():
    for d in ds:
        edge(uc, d, 'publishes' if d == 'DomainEventBus' and uc not in ('ListJiraBoards',) else 'calls')
for uc in ['SyncContributions','CloseSprint','ComputeSprintVelocity','ConfigureIntegration','DetectCliTools','InstallCliTool','SaveSettings','SignInToCloud','SignOutOfCloud','SetMetricsSharing','PublishPendingMetrics','PullMetricsFromCloud','CheckForUpdate','InstallPendingUpdate']:
    edge(uc, 'DomainEvent', 'produces')
edge('InMemoryDomainEventBus','DomainEventBus','implements')
for p in ['SourceControlPort','IssueTrackerPort','ContributionRepository','TicketRepository','SprintRepository','DeveloperRepository','SettingsRepository','SyncLogRepository','VelocityReportRepository','SecretStore','CliLocatorPort','CliSetupPort','DomainEventBus','CloudAccountPort','MetricsUploadPort','MetricsDownloadPort','PendingMetricsRepository','CloudAccountRepository','CloudMetricsRepository','ReleasePort','PendingUpdateRepository','UpdateInstallerPort','UpdateAgentPort','DesktopNotifierPort']:
    edge(p, 'DomainError', 'returns Either')
for svc in ['VelocityCalculator','SprintScorer','CycleTimeCalculator','ReviewMetricsCalculator','ContributionAttribution','ContributionLinker','Statistics']:
    pass
edge('VelocityCalculator','Sprint','uses'); edge('VelocityCalculator','Ticket','uses'); edge('SprintScorer','Contribution','uses'); edge('SprintScorer','Ticket','uses')
edge('CycleTimeCalculator','Ticket','uses'); edge('ReviewMetricsCalculator','Contribution','uses'); edge('ContributionAttribution','Contribution','uses'); edge('ContributionLinker','Contribution','uses'); edge('ContributionLinker','Ticket','uses')
# Infrastructure implements ports and talks to systems
impl = {
 'GitHubGraphqlSourceControl': ('SourceControlPort','GitHub'), 'GitHubCliSourceControl': ('SourceControlPort','GitHub'),
 'GitLabRestSourceControl': ('SourceControlPort','GitLab'), 'GitLabCliSourceControl': ('SourceControlPort','GitLab'),
 'JiraRestIssueTracker': ('IssueTrackerPort','Jira'), 'JiraCliIssueTracker': ('IssueTrackerPort','Jira'),
 'SqlDelightContributionRepository': ('ContributionRepository','SQLite'), 'SqlDelightTicketRepository': ('TicketRepository','SQLite'),
 'SqlDelightSprintRepository': ('SprintRepository','SQLite'), 'SqlDelightDeveloperRepository': ('DeveloperRepository','SQLite'),
 'SqlDelightSettingsRepository': ('SettingsRepository','SQLite'), 'SqlDelightSyncLogRepository': ('SyncLogRepository','SQLite'),
 'InMemoryVelocityReportRepository': ('VelocityReportRepository', None),
 'MacOsKeychainSecretStore': ('SecretStore','Keychain'), 'EncryptedFileSecretStore': ('SecretStore', None),
 'PathCliLocator': ('CliLocatorPort', None), 'HomebrewCliSetup': ('CliSetupPort','Homebrew'),
 'SqlDelightPendingMetricsRepository': ('PendingMetricsRepository','SQLite'), 'SqlDelightCloudAccountRepository': ('CloudAccountRepository','SQLite'),
 'SqlDelightCloudMetricsRepository': ('CloudMetricsRepository','SQLite'),
 'KodelineGraphQlCloud': ('CloudAccountPort','Kodeline'),
 'SqlDelightPendingUpdateRepository': ('PendingUpdateRepository','SQLite'),
 'KodelineReleases': ('ReleasePort','Kodeline'),
 'NativeUpdateInstaller': ('UpdateInstallerPort','System'),
 'OsUpdateAgent': ('UpdateAgentPort','System'),
 'NativeDesktopNotifier': ('DesktopNotifierPort','System'),
}
for a, (p, ext) in impl.items():
    edge(a, p, 'implements')
    if ext: edge(a, ext, 'talks to')
edge('KodelineGraphQlCloud','MetricsUploadPort','implements'); edge('KodelineGraphQlCloud','MetricsDownloadPort','implements')
edge('KodelineDatabaseFactory','SQLite','talks to'); edge('KodelineReleases','KodelineGraphQlCloud','uses','anonymous GraphQL call')
for a in ['GitHubCliSourceControl','GitLabCliSourceControl','JiraCliIssueTracker','PathCliLocator','HomebrewCliSetup','MacOsKeychainSecretStore','OsUpdateAgent','NativeDesktopNotifier']:
    edge(a, 'CommandRunner', 'uses')
for a in ['GitHubGraphqlSourceControl','GitHubCliSourceControl','GitLabRestSourceControl','GitLabCliSourceControl','JiraRestIssueTracker','JiraCliIssueTracker','SqlDelightSettingsRepository','SyncContributions','SaveSettings','SyncCoordinator','AppGraph']:
    edge(a, 'KodelineLogger', 'logs')

# Flows
F = []
def flow(id, name, trigger, description, steps):
    F.append(dict(id=id, name=name, trigger=trigger, description=description,
                  steps=[dict(order=i+1, **{'from': s[0], 'to': s[1]}, action=s[2], event=(s[3] if len(s) > 3 else None)) for i, s in enumerate(steps)]))
    for s in steps:
        edge(s[0], s[1], 'publishes' if len(s) > 3 and s[3] else 'calls')

flow('startup', 'Application startup', 'Main.main()', 'Logging config, database open and migrations, Koin graph, scheduler (no sync at startup) and view models.', [
 ('Main','KodelineLogger','read LOG_LEVEL / LOG_FORMAT once'),
 ('Main','AppGraph','AppGraph.start(dataDirectory)'),
 ('AppGraph','KodelineDatabaseFactory','open kodeline.db and migrate'),
 ('KodelineDatabaseFactory','SQLite','PRAGMA user_version: apply the pending migrations'),
 ('AppGraph','ShellPath','resolve the login shell PATH once'),
 ('AppGraph','SyncCoordinator','start(): scheduler only, no cycle at startup'),
 ('AppGraph','UpdateCoordinator','start(): installed builds register the update agent and check for a new version'),
 ('AppGraph','UiViewModels','start() every screen view model'),
 ('Main','KodelineTheme','theme + appearance from ShellViewModel'),
])
flow('sync-cycle', 'Sync cycle (scheduled or manual)', 'SyncCoordinator timer or ShellViewModel.syncNow()', 'Download what the account holds that this desktop lacks, close an ended sprint, sync every enabled source, recompute velocity after Jira, then send what changed.', [
 ('ShellViewModel','SyncCoordinator','syncNow()'),
 ('SyncCoordinator','PullMetricsFromCloud','invoke() before the local cycle; its outcome goes to the cycle\'s log line'),
 ('PullMetricsFromCloud','GetCloudStatus','sending on and signed in?'),
 ('PullMetricsFromCloud','MetricsDownloadPort','latest(token) · fetch(ids, token) in batches of 20'),
 ('MetricsDownloadPort','KodelineGraphQlCloud','latestMetrics · metricsSnapshots'),
 ('PullMetricsFromCloud','CloudMetricsRepository','keep(canonical body + fingerprint)'),
 ('SyncCoordinator','CloseSprint','invoke()'),
 ('CloseSprint','SprintRepository','active()'),
 ('CloseSprint','TicketRepository','bySprint(active) → my done points'),
 ('CloseSprint','Sprint','close(delivered)'),
 ('CloseSprint','SprintRepository','upsertAll([closed])'),
 ('CloseSprint','DomainEventBus','SprintClosed','SprintEvent.SprintClosed'),
 ('SyncCoordinator','SyncContributions','invoke()'),
 ('SyncContributions','SettingsRepository','load()'),
 ('SyncContributions','DeveloperRepository','me()'),
 ('SyncContributions','DomainEventBus','SyncStarted(source, method)','SyncEvent.SyncStarted'),
 ('SyncContributions','IntegrationPortResolver','sourceControl(source, method) / issueTracker(method)'),
 ('IntegrationPortResolver','SettingsIntegrationPortResolver','resolved by the saved access method'),
 ('SyncContributions','SourceControlPort','mergeRequests · commits · reviews'),
 ('SyncContributions','DomainEventBus','SyncProgressed per stage','SyncEvent.SyncProgressed'),
 ('SyncContributions','ContributionAttribution','attribute(contributions, identity, me)'),
 ('SyncContributions','ContributionLinker','link(mergeRequests) by ticket key'),
 ('SyncContributions','ContributionRepository','upsertAll(commits + MRs + reviews)'),
 ('SyncContributions','DomainEventBus','ContributionsRecorded · MergeRequestLinkedToTicket · ReviewRecorded','ContributionEvent'),
 ('SyncContributions','IssueTrackerPort','sprints(board) · tickets(me, window)'),
 ('SyncContributions','SprintRepository','upsertAll(sprints)'),
 ('SyncContributions','TicketRepository','upsertAll(tickets with my roles)'),
 ('SyncContributions','SyncLogRepository','record(SyncLogEntry)'),
 ('SyncContributions','DomainEventBus','SyncCompleted / SyncFailed per source','SyncEvent.SyncCompleted'),
 ('DomainEventBus','SyncCoordinator','SyncCompleted(Jira) → recompute velocity'),
 ('SyncCoordinator','ComputeSprintVelocity','invoke()'),
 ('ComputeSprintVelocity','VelocityCalculator','personal(sprints, tickets) · calculate(lastN)'),
 ('ComputeSprintVelocity','VelocityReportRepository','save(report)'),
 ('ComputeSprintVelocity','DomainEventBus','VelocityRecalculated','SprintEvent.VelocityRecalculated'),
 ('DomainEventBus','ShellViewModel','every event → SyncActivity steps, notifications, sprint reload, data version bump'),
 ('ShellViewModel','SyncActivity','on(event)'),
 ('ShellViewModel','Notifications','syncFailed / cycleFinished'),
 ('SyncCoordinator','SyncMetricsToCloud','invoke() after the local cycle; its outcome goes to SyncReport.cloud'),
 ('SyncMetricsToCloud','GetCloudStatus','sending on and signed in?'),
 ('SyncMetricsToCloud','CaptureMetrics','invoke()'),
 ('CaptureMetrics','GetPerformanceOverview','each module with nothing selected'),
 ('CaptureMetrics','CloudMetricsRepository','held(module, selection): the account\'s latest'),
 ('CaptureMetrics','PendingMetricsRepository','enqueue the bodies that changed, each with a new key'),
 ('SyncMetricsToCloud','PublishPendingMetrics','invoke()'),
 ('PublishPendingMetrics','CloudSessionKeeper','accessToken() · renew() once on a refused token'),
 ('PublishPendingMetrics','MetricsUploadPort','push(capture, token)'),
 ('MetricsUploadPort','KodelineGraphQlCloud','record<Module>Metrics'),
 ('KodelineGraphQlCloud','Kodeline','POST <apiUrl>/graphql'),
 ('PublishPendingMetrics','PendingMetricsRepository','markPushed · remove'),
 ('PublishPendingMetrics','CloudMetricsRepository','keep(capture with the returned id)'),
 ('PublishPendingMetrics','DomainEventBus','MetricsPublished / MetricsDeferred / MetricsRejected / SessionExpired','CloudEvent'),
])
flow('configure-source', 'Configure GitHub or GitLab', 'Settings screen → Configure / Reconfigure → wizard → Test and save', 'Validation through a candidate port (whoAmI() and two days of merge requests), then token to the secret store, settings saved enabled, identity linked. Nothing is written when validation fails.', [
 ('SettingsScreen','SettingsViewModel','openWizard(source) · nextStep() · testAndSave()'),
 ('SettingsViewModel','VerifyCliSession','invoke(source, instanceUrl) on the credentials step, by CLI'),
 ('SettingsViewModel','ConfigureIntegration','invoke(Command(source, method, organisation, instanceUrl, token))'),
 ('ConfigureIntegration','SettingsRepository','load()'),
 ('ConfigureIntegration','IntegrationPortResolver','sourceControl(candidate, token)'),
 ('ConfigureIntegration','SourceControlPort','whoAmI() · mergeRequests(two days)'),
 ('ConfigureIntegration','SecretStore','put(token(source), token)'),
 ('ConfigureIntegration','SettingsRepository','save(configured, enabled = true)'),
 ('ConfigureIntegration','Developer','linkIdentity(identity)'),
 ('ConfigureIntegration','DeveloperRepository','save(me)'),
 ('ConfigureIntegration','DomainEventBus','AccessMethodChanged when the method changed','IntegrationEvent.AccessMethodChanged'),
 ('DomainEventBus','ShellViewModel','refreshSettings()'),
])
flow('configure-jira', 'Configure Jira', 'Settings screen → Configure / Reconfigure → wizard → Board → Test and save', 'Boards listed through an API port built from unsaved credentials; setup configures jira-cli when chosen and runs ConfigureIntegration, which validates the credentials before storing them.', [
 ('SettingsScreen','SettingsViewModel','findJiraBoards() on the board step · testAndSave()'),
 ('SettingsViewModel','ListJiraBoards','invoke(server, login, apiToken)'),
 ('ListJiraBoards','IntegrationPortResolver','issueTracker(API candidate, credentials)'),
 ('ListJiraBoards','IssueTrackerPort','projects() · boards()'),
 ('SettingsViewModel','SetUpJira','invoke(Command(method, server, login, apiToken, board))'),
 ('SetUpJira','CliSetupPort','configureJira(...) when method = Cli'),
 ('SetUpJira','ConfigureIntegration','invoke(Command(Jira, method, projectKey, server, boardId, "login:token"))'),
 ('ConfigureIntegration','IssueTrackerPort','whoAmI()'),
 ('ConfigureIntegration','SecretStore','put(token(Jira), "login:token")'),
 ('ConfigureIntegration','DeveloperRepository','save(me.linkIdentity(identity))'),
 ('ConfigureIntegration','DomainEventBus','AccessMethodChanged when the method changed','IntegrationEvent.AccessMethodChanged'),
])
flow('save-settings', 'Save settings', 'Settings screen → Save changes', 'Metrics, sync, appearance, language, theme and story points field; the SettingsSaved event becomes a notification listing every change.', [
 ('SettingsScreen','SettingsViewModel','save()'),
 ('SettingsViewModel','SaveSettings','invoke(metrics, sync, appearance, language, theme, storyPointsField, updates)'),
 ('SaveSettings','SettingsRepository','load()'),
 ('SaveSettings','Settings','withMetrics · withSync · withAppearance · withLanguage · withTheme · withUpdates'),
 ('SaveSettings','SettingsRepository','save(updated)'),
 ('SaveSettings','DomainEventBus','SettingsSaved(before, after)','SettingsEvent.SettingsSaved'),
 ('DomainEventBus','ShellViewModel','SettingsSaved → settingsChanges(before, after)'),
 ('ShellViewModel','Notifications','settingsSaved(changes)'),
 ('SettingsViewModel','ShellViewModel','refreshSettings(): language, theme, enabled sources'),
 ('ShellViewModel','Strings','language = resolveLanguage(settings.language, system)'),
 ('ShellViewModel','KodelineTheme','theme flow → KodelineTheme(theme, darkTheme)'),
])
flow('install-cli', 'Install a CLI tool', 'Wizard, credentials step → Install (after the user accepts)', 'Homebrew installs the tool, the locator confirms it on the PATH, CliDetected is published.', [
 ('SettingsScreen','SettingsViewModel','confirmInstall(tool)'),
 ('SettingsViewModel','InstallCliTool','invoke(tool)'),
 ('InstallCliTool','CliSetupPort','installer(tool) · install(tool)'),
 ('CliSetupPort','HomebrewCliSetup','brew install'),
 ('HomebrewCliSetup','Homebrew','brew install gh | glab | jira-cli'),
 ('InstallCliTool','CliLocatorPort','locate(tool)'),
 ('InstallCliTool','DomainEventBus','CliDetected(tool)','IntegrationEvent.CliDetected'),
])
flow('overview', 'Overview screen', 'Destination Overview or sprint selection change', 'Scorecard, velocity series, recent activity and commits per repository for the selected sprints.', [
 ('OverviewScreen','OverviewViewModel','state'),
 ('OverviewViewModel','GetPerformanceOverview','invoke(sprintIds)'),
 ('GetPerformanceOverview','SprintResolver','resolve(sprintIds)'),
 ('GetPerformanceOverview','ContributionRepository','inWindow(windows)'),
 ('GetPerformanceOverview','TicketRepository','all()'),
 ('GetPerformanceOverview','SprintScorer','score(selection, contributions, tickets)'),
 ('GetPerformanceOverview','VelocityCalculator','personal · calculate'),
 ('GetPerformanceOverview','SyncLogRepository','latest() for the sync status'),
])
flow('velocity', 'Velocity screen and CSV export', 'Destination Velocity', 'Velocity rows with tickets, merged MRs, reviews and the review-time correlation; export writes a CSV through the native save dialog.', [
 ('VelocityScreen','VelocityViewModel','state / export()'),
 ('VelocityViewModel','GetVelocityHistory','invoke(lastN, sprintIds)'),
 ('GetVelocityHistory','VelocityCalculator','personal · calculate / of'),
 ('GetVelocityHistory','ContributionRepository','inWindow(sprint.window): merged MRs, my reviews'),
 ('GetVelocityHistory','TicketRepository','bySprint(sprint.id): my tickets as rows'),
 ('GetVelocityHistory','Statistics','correlation(review share, delivered)'),
 ('VelocityViewModel','ExportSprintReport','invoke() → CSV'),
 ('ExportSprintReport','GetVelocityHistory','invoke()'),
 ('VelocityViewModel','AwtFileSaver','save(csv)'),
])
flow('tickets', 'Tickets screen', 'Destination Tickets', 'Status tiles, my involvement by role, cycle time and points by type.', [
 ('TicketsScreen','TicketsViewModel','state'),
 ('TicketsViewModel','ListTickets','invoke(sprintIds)'),
 ('ListTickets','SprintResolver','resolve(sprintIds)'),
 ('ListTickets','TicketRepository','inWindow / bySprint'),
 ('ListTickets','ContributionRepository','recent(merge requests) to link MRs by key'),
 ('ListTickets','CycleTimeCalculator','calculate(my tickets)'),
])
flow('reviews', 'Reviews screen', 'Destination Reviews', 'Reviews given and received with first response and review time per sprint.', [
 ('ReviewsScreen','ReviewsViewModel','state'),
 ('ReviewsViewModel','GetReviewMetrics','invoke(sprintIds)'),
 ('GetReviewMetrics','SprintResolver','resolve(sprintIds)'),
 ('GetReviewMetrics','ContributionRepository','inWindow(windows)'),
 ('GetReviewMetrics','ReviewMetricsCalculator','calculate(reviews, mergeRequests, me, sprints)'),
])
flow('network', 'Network screen', 'Destination Network', 'The work network as a graph: kuiver lays it out (hierarchical horizontal or vertical, or force-directed); clicking a node highlights the path from me and everything reached from it; each node collapses or expands what follows from it (or all at once); a search lights up matching tickets and merge requests, expands them into view and centres the first; rearrange resets dragged positions.', [
 ('NetworkScreen','NetworkViewModel','state'),
 ('NetworkViewModel','GetWorkNetwork','invoke(sprintIds)'),
 ('GetWorkNetwork','SprintResolver','resolve(sprintIds)'),
 ('GetWorkNetwork','TicketRepository','bySprint / inWindow (tickets I take part in)'),
 ('GetWorkNetwork','ContributionRepository','recent(my merge requests) + inWindow(reviews I gave)'),
])
flow('contributions', 'Code screen', 'Destination Code', 'My merge requests, commits and reviews with filters, grouped by repository, plus time to merge.', [
 ('ContributionsScreen','ContributionsViewModel','state / setState / toggleSource'),
 ('ContributionsViewModel','ListContributions','invoke(query)'),
 ('ListContributions','SprintResolver','resolve(sprintIds)'),
 ('ListContributions','ContributionRepository','inWindow(windows, filter)'),
])
flow('clear-cache', 'Clear local cache', 'Settings screen → Clear cache', 'Deletes contributions, tickets, sprints and the sync log; no events.', [
 ('SettingsScreen','SettingsViewModel','clearCache()'),
 ('SettingsViewModel','ClearLocalCache','invoke()'),
 ('ClearLocalCache','ContributionRepository','clear()'),
 ('ClearLocalCache','TicketRepository','clear()'),
 ('ClearLocalCache','SprintRepository','clear()'),
 ('ClearLocalCache','SyncLogRepository','clear()'),
])

flow('update-check', 'Check for a new version (app open)', 'UpdateCoordinator.start() in an installed build, then every minute', 'Registers the update agent, checks once (downloading with auto-update on) and offers the pending version to the UI, which notifies once per version with the download link.', [
 ('UpdateCoordinator','RegisterUpdateAgent','invoke(executable)'),
 ('RegisterUpdateAgent','UpdateAgentPort','register: LaunchAgent / scheduled task / systemd timer'),
 ('UpdateCoordinator','CheckForUpdate','invoke(version, platform, downloads)'),
 ('CheckForUpdate','ReleasePort','latest(platform)'),
 ('KodelineReleases','Kodeline','POST <apiUrl>/graphql latestDesktopRelease'),
 ('CheckForUpdate','PendingUpdateRepository','save(PendingUpdate)'),
 ('CheckForUpdate','DomainEventBus','UpdateAvailable, the first time','UpdateEvent.UpdateAvailable'),
 ('CheckForUpdate','CloudSessionKeeper','authorized { accessToken } with auto-update on'),
 ('CheckForUpdate','ReleasePort','link(platform, accessToken): accountDesktopDownload, approved accounts only'),
 ('CheckForUpdate','ReleasePort','download(update, link, updates/X.Y.Z)'),
 ('KodelineReleases','Kodeline','GET <apiUrl>/downloads/X.Y.Z/<file>?expires&signature: size, SHA-256, Ed25519'),
 ('UpdateCoordinator','PendingUpdateRepository','load() every minute (the agent may have found one)'),
 ('ShellViewModel','UpdateCoordinator','available → Notifications.updateAvailable(download page of the landing)'),
])
flow('update-install', 'Install a new version', 'UpdateCoordinator, auto-update on and the installer verified', 'Waits for the sync in progress and holds the next one off, hands the installer to a detached helper and quits; the helper installs and reopens the app.', [
 ('UpdateCoordinator','SyncCoordinator','exclusive { }'),
 ('UpdateCoordinator','InstallPendingUpdate','invoke()'),
 ('InstallPendingUpdate','UpdateInstallerPort','install(installer)'),
 ('NativeUpdateInstaller','System','helper: wait for the PID, hdiutil / msiexec / dpkg, reopen'),
 ('InstallPendingUpdate','DomainEventBus','UpdateInstalling','UpdateEvent.UpdateInstalling'),
 ('UpdateCoordinator','Main','quit() → graph.close(); exitApplication()'),
])
flow('update-agent', 'Update agent', 'OS scheduler: Kodeline --check-updates at login and every 6 hours', 'Checks without a window; the first time a version is seen with the app closed, notifies through the system. Never installs.', [
 ('Main','UpdateAgent','--check-updates'),
 ('UpdateAgent','CheckForUpdate','invoke(version, platform, downloads)'),
 ('UpdateAgent','DesktopNotifierPort','notify(title, text, download link) when app.lock is free'),
 ('NativeDesktopNotifier','System','osascript / notify-send / tray balloon'),
])

ids = {n['id'] for n in N}
bad = [e for e in E if e['from'] not in ids or e['to'] not in ids]
assert not bad, bad

DATA = dict(
    project='Kodeline',
    generatedFrom='git HEAD of lhenriquegomescamilo/performance-tracker, master',
    architecture='Clean Architecture + DDD with ports and adapters. Dependencies point inwards: app -> ui -> application -> domain; infrastructure -> domain; core <- everyone. The only composition root is AppGraph (Koin).',
    layers=[dict(id=i, label=l, color=c) for i, l, c in LAYERS],
    nodes=N, edges=E, flows=F,
)
with open(f'{ROOT}/docs/architecture/architecture.json', 'w') as f:
    json.dump(DATA, f, indent=2, ensure_ascii=False)

# ---------------------------------------------------------------- HTML
HTML = r'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Kodeline · Architecture</title>
<style>
:root{--bg:#f6f7f8;--panel:#ffffff;--ink:#263238;--muted:#546E7A;--line:#CFD8DC;--accent:#00796B;--accent-soft:#B2DFDB;--shadow:0 1px 3px rgba(38,50,56,.12);}
@media (prefers-color-scheme: dark){:root{--bg:#1b1b1f;--panel:#263238;--ink:#ECEFF1;--muted:#B0BEC5;--line:#455A64;--accent:#80CBC4;--accent-soft:#004D40;--shadow:0 1px 3px rgba(0,0,0,.5);}}
*{box-sizing:border-box}
body{margin:0;font:14px/1.45 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,Helvetica,Arial,sans-serif;color:var(--ink);background:var(--bg)}
header{display:flex;flex-wrap:wrap;gap:12px;align-items:center;padding:12px 16px;border-bottom:1px solid var(--line);background:var(--panel)}
header h1{font-size:16px;margin:0 12px 0 0;font-weight:600}
header .sub{color:var(--muted);font-size:12px;flex:1 1 240px}
header input{padding:6px 10px;border:1px solid var(--line);border-radius:8px;background:var(--bg);color:var(--ink);min-width:180px}
header button, .panel button{padding:6px 10px;border:1px solid var(--line);border-radius:8px;background:var(--bg);color:var(--ink);cursor:pointer}
header button:hover{border-color:var(--accent)}
main{display:grid;grid-template-columns:1fr 360px;height:calc(100vh - 57px);min-height:480px}
#canvas{position:relative;overflow:hidden;background:var(--bg)}
#canvas svg{width:100%;height:100%;display:block;cursor:grab}
#canvas svg.dragging{cursor:grabbing}
.panel{border-left:1px solid var(--line);background:var(--panel);overflow:auto;display:flex;flex-direction:column}
.panel h2{font-size:13px;text-transform:uppercase;letter-spacing:.04em;color:var(--muted);margin:14px 16px 8px}
.flows{list-style:none;margin:0;padding:0 8px}
.flows li{padding:8px 10px;border-radius:8px;cursor:pointer;display:flex;gap:8px;align-items:baseline}
.flows li:hover{background:var(--bg)}
.flows li.active{background:var(--accent-soft)}
.flows li .n{color:var(--muted);font-size:11px;min-width:18px}
.steps{list-style:none;margin:0;padding:0 8px 16px}
.steps li{padding:6px 10px;border-radius:8px;cursor:pointer;display:grid;grid-template-columns:22px 1fr;gap:6px;font-size:13px}
.steps li:hover, .steps li.active{background:var(--bg)}
.steps li .n{color:var(--muted);font-size:11px;padding-top:2px}
.steps li .who{font-weight:600}
.steps li .what{color:var(--muted)}
.steps li .ev{display:inline-block;margin-top:2px;padding:1px 6px;border-radius:6px;background:var(--accent-soft);color:var(--ink);font-size:11px}
.desc{margin:0 16px 8px;color:var(--muted);font-size:13px}
.legend{display:flex;flex-wrap:wrap;gap:6px 12px;padding:0 16px 12px;font-size:12px;color:var(--muted)}
.legend span::before{content:"";display:inline-block;width:10px;height:10px;border-radius:3px;margin-right:5px;background:var(--c);vertical-align:-1px}
.node rect{fill:var(--panel);stroke:var(--c);stroke-width:1.5;rx:8;filter:drop-shadow(var(--shadow))}
.node text{font-size:11px;fill:var(--ink);pointer-events:none}
.node .kind{font-size:9px;fill:var(--muted)}
.node.dim{opacity:.18}
.node.hit rect{stroke-width:3}
.node.focus rect{fill:var(--accent-soft)}
.edge{fill:none;stroke:var(--line);stroke-width:1.2;opacity:.75}
.edge.dim{opacity:.06}
.edge.hit{stroke:var(--accent);stroke-width:2.2;opacity:1;stroke-dasharray:6 4;animation:flow 1.2s linear infinite}
.edge.focus{stroke-width:3.5;stroke-dasharray:none}
@keyframes flow{to{stroke-dashoffset:-20}}
.layer-title{font-size:12px;font-weight:600;fill:var(--muted);letter-spacing:.04em}
.layer-band{fill:var(--panel);opacity:.5;rx:12}
#tip{position:absolute;pointer-events:none;max-width:320px;background:var(--panel);color:var(--ink);border:1px solid var(--line);border-radius:10px;padding:10px 12px;box-shadow:0 6px 24px rgba(0,0,0,.18);font-size:12px;display:none;z-index:5}
#tip b{font-size:13px}
#tip .m{color:var(--muted)}
#tip code{font-size:11px;color:var(--muted);word-break:break-all}
.toolbar{position:absolute;left:12px;top:12px;display:flex;gap:6px;z-index:4}
.toolbar button{padding:4px 9px;border:1px solid var(--line);border-radius:8px;background:var(--panel);color:var(--ink);cursor:pointer}
.hint{position:absolute;right:12px;bottom:10px;color:var(--muted);font-size:11px}
@media (max-width: 900px){main{grid-template-columns:1fr;height:auto}#canvas{height:62vh}.panel{border-left:none;border-top:1px solid var(--line);max-height:60vh}}
</style>
</head>
<body>
<header>
  <h1>Kodeline · Architecture</h1>
  <div class="sub" id="subtitle"></div>
  <input id="search" placeholder="Find a component…" aria-label="Find a component">
  <button id="clear">Clear selection</button>
</header>
<main>
  <div id="canvas">
    <div class="toolbar"><button id="zin" title="Zoom in">+</button><button id="zout" title="Zoom out">−</button><button id="fit" title="Fit">Fit</button></div>
    <svg id="svg" xmlns="http://www.w3.org/2000/svg">
      <defs>
        <marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse"><path d="M0 0L10 5L0 10z" fill="context-stroke"/></marker>
      </defs>
      <g id="view"><g id="bands"></g><g id="edges"></g><g id="nodes"></g></g>
    </svg>
    <div id="tip"></div>
    <div class="hint">Drag to pan · wheel to zoom · hover for details · pick a flow on the right</div>
  </div>
  <aside class="panel">
    <h2>Flows</h2>
    <ul class="flows" id="flows"></ul>
    <h2 id="stepsTitle" hidden>Steps</h2>
    <p class="desc" id="flowDesc" hidden></p>
    <ol class="steps" id="steps"></ol>
    <h2>Layers</h2>
    <div class="legend" id="legend"></div>
  </aside>
</main>
<script id="data" type="application/json">__DATA__</script>
<script>
(function(){
const DATA = JSON.parse(document.getElementById('data').textContent);
document.getElementById('subtitle').textContent = DATA.architecture;
const layerOf = Object.fromEntries(DATA.layers.map(l => [l.id, l]));
const nodeById = Object.fromEntries(DATA.nodes.map(n => [n.id, n]));
const svg = document.getElementById('svg'), view = document.getElementById('view');
const gBands = document.getElementById('bands'), gEdges = document.getElementById('edges'), gNodes = document.getElementById('nodes');
const NS = 'http://www.w3.org/2000/svg';
const W = 168, H = 34, COL = 236, ROW = 46, TOP = 56, LEFT = 24;

// ---- layout: one column per layer, nodes stacked in declaration order
const order = DATA.layers.map(l => l.id);
const columns = {}; order.forEach(id => columns[id] = []);
DATA.nodes.forEach(n => columns[n.layer].push(n));
let maxRows = 0;
order.forEach((id, c) => { columns[id].forEach((n, r) => { n.x = LEFT + c * COL; n.y = TOP + r * ROW; }); maxRows = Math.max(maxRows, columns[id].length); });
const totalW = LEFT * 2 + order.length * COL - (COL - W), totalH = TOP + maxRows * ROW + 24;

function el(name, attrs, parent){ const e = document.createElementNS(NS, name); for (const k in attrs) e.setAttribute(k, attrs[k]); if (parent) parent.appendChild(e); return e; }

order.forEach((id, c) => {
  const l = layerOf[id];
  el('rect', {class:'layer-band', x: LEFT + c * COL - 12, y: TOP - 34, width: W + 24, height: totalH - TOP + 24, style:`fill:${l.color};opacity:.06`}, gBands);
  const t = el('text', {class:'layer-title', x: LEFT + c * COL + W / 2, y: TOP - 14, 'text-anchor':'middle'}, gBands); t.textContent = l.label;
});

const edgeEls = {}, nodeEls = {};
function path(a, b){
  const forward = b.x >= a.x;
  const x1 = forward ? a.x + W : a.x, y1 = a.y + H / 2, x2 = forward ? b.x : b.x + W, y2 = b.y + H / 2;
  if (a.x === b.x) { const dx = W + 24; return `M${a.x + W} ${y1} C ${a.x + dx} ${y1}, ${b.x + dx} ${y2}, ${b.x + W} ${y2}`; }
  const dx = Math.max(40, Math.abs(x2 - x1) / 2);
  return `M${x1} ${y1} C ${x1 + (forward ? dx : -dx)} ${y1}, ${x2 - (forward ? dx : -dx)} ${y2}, ${x2} ${y2}`;
}
DATA.edges.forEach(e => {
  const a = nodeById[e.from], b = nodeById[e.to];
  const p = el('path', {class:'edge', d: path(a, b), 'marker-end':'url(#arrow)', 'data-id': e.id}, gEdges);
  const title = el('title', {}, p); title.textContent = `${e.from} → ${e.to} · ${e.kind}${e.label ? ' · ' + e.label : ''}`;
  edgeEls[e.id] = p;
});
const tip = document.getElementById('tip');
DATA.nodes.forEach(n => {
  const g = el('g', {class:'node', transform:`translate(${n.x},${n.y})`, style:`--c:${layerOf[n.layer].color}`, 'data-id': n.id}, gNodes);
  el('rect', {width: W, height: H}, g);
  el('rect', {width: 4, height: H, rx: 2, style:`fill:${layerOf[n.layer].color}`}, g);
  const t = el('text', {x: 12, y: 15}, g); t.textContent = n.label.length > 26 ? n.label.slice(0, 25) + '…' : n.label;
  const k = el('text', {class:'kind', x: 12, y: 27}, g); k.textContent = n.kind + ' · ' + n.module;
  g.addEventListener('mousemove', ev => showTip(n, ev));
  g.addEventListener('mouseleave', () => tip.style.display = 'none');
  g.addEventListener('click', ev => { ev.stopPropagation(); selectNode(n.id); });
  nodeEls[n.id] = g;
});
function showTip(n, ev){
  const rect = svg.getBoundingClientRect();
  tip.innerHTML = `<b>${n.label}</b><br><span class="m">${layerOf[n.layer].label} · ${n.kind}</span><br>${n.description}` + (n.file ? `<br><code>${n.file}</code>` : '');
  tip.style.display = 'block';
  const x = ev.clientX - rect.left + 14, y = ev.clientY - rect.top + 14;
  tip.style.left = Math.min(x, rect.width - tip.offsetWidth - 8) + 'px';
  tip.style.top = Math.min(y, rect.height - tip.offsetHeight - 8) + 'px';
}

// ---- pan & zoom
let scale = 1, tx = 0, ty = 0;
function apply(){ view.setAttribute('transform', `translate(${tx},${ty}) scale(${scale})`); }
function fit(){
  const r = svg.getBoundingClientRect();
  scale = Math.min(r.width / totalW, r.height / totalH, 1.2);
  tx = (r.width - totalW * scale) / 2; ty = (r.height - totalH * scale) / 2; apply();
}
function zoomAt(f, cx, cy){ const r = svg.getBoundingClientRect(); const px = (cx - r.left - tx) / scale, py = (cy - r.top - ty) / scale; scale = Math.max(.2, Math.min(3, scale * f)); tx = cx - r.left - px * scale; ty = cy - r.top - py * scale; apply(); }
svg.addEventListener('wheel', ev => { ev.preventDefault(); zoomAt(ev.deltaY < 0 ? 1.12 : 1 / 1.12, ev.clientX, ev.clientY); }, {passive:false});
let drag = null;
svg.addEventListener('mousedown', ev => { drag = {x: ev.clientX - tx, y: ev.clientY - ty}; svg.classList.add('dragging'); });
window.addEventListener('mousemove', ev => { if (drag) { tx = ev.clientX - drag.x; ty = ev.clientY - drag.y; apply(); } });
window.addEventListener('mouseup', () => { drag = null; svg.classList.remove('dragging'); });
svg.addEventListener('touchstart', ev => { const t = ev.touches[0]; drag = {x: t.clientX - tx, y: t.clientY - ty}; }, {passive:true});
svg.addEventListener('touchmove', ev => { if (drag) { const t = ev.touches[0]; tx = t.clientX - drag.x; ty = t.clientY - drag.y; apply(); } }, {passive:true});
svg.addEventListener('touchend', () => drag = null);
document.getElementById('zin').onclick = () => { const r = svg.getBoundingClientRect(); zoomAt(1.25, r.left + r.width / 2, r.top + r.height / 2); };
document.getElementById('zout').onclick = () => { const r = svg.getBoundingClientRect(); zoomAt(1 / 1.25, r.left + r.width / 2, r.top + r.height / 2); };
document.getElementById('fit').onclick = fit;
window.addEventListener('resize', fit);
svg.addEventListener('click', () => clearSelection());

// ---- highlighting
function setClasses(nodeIds, edgeIds){
  const nAll = nodeIds === null, eAll = edgeIds === null;
  for (const id in nodeEls) { nodeEls[id].classList.toggle('dim', !nAll && !nodeIds.has(id)); nodeEls[id].classList.toggle('hit', !nAll && nodeIds.has(id)); nodeEls[id].classList.remove('focus'); }
  for (const id in edgeEls) { edgeEls[id].classList.toggle('dim', !eAll && !edgeIds.has(id)); edgeEls[id].classList.toggle('hit', !eAll && edgeIds.has(id)); edgeEls[id].classList.remove('focus'); }
}
function edgeIdFor(a, b){ return DATA.edges.find(e => e.from === a && e.to === b)?.id; }
let currentFlow = null;
function selectFlow(flow){
  currentFlow = flow;
  document.querySelectorAll('.flows li').forEach(li => li.classList.toggle('active', li.dataset.id === flow.id));
  const nodes = new Set(), edges = new Set();
  flow.steps.forEach(s => { nodes.add(s.from); nodes.add(s.to); const id = edgeIdFor(s.from, s.to); if (id) edges.add(id); });
  setClasses(nodes, edges);
  document.getElementById('stepsTitle').hidden = false;
  const d = document.getElementById('flowDesc'); d.hidden = false; d.innerHTML = `<b>${flow.name}</b> · trigger: ${flow.trigger}<br>${flow.description}`;
  const ol = document.getElementById('steps'); ol.innerHTML = '';
  flow.steps.forEach(s => {
    const li = document.createElement('li');
    li.innerHTML = `<span class="n">${s.order}</span><span><span class="who">${s.from}</span> → <span class="who">${s.to}</span><br><span class="what">${s.action}</span>${s.event ? `<br><span class="ev">${s.event}</span>` : ''}</span>`;
    li.addEventListener('click', ev => { ev.stopPropagation(); focusStep(s, li); });
    ol.appendChild(li);
  });
}
function focusStep(s, li){
  document.querySelectorAll('.steps li').forEach(x => x.classList.remove('active')); li.classList.add('active');
  for (const id in nodeEls) nodeEls[id].classList.remove('focus');
  for (const id in edgeEls) edgeEls[id].classList.remove('focus');
  nodeEls[s.from].classList.add('focus'); nodeEls[s.to].classList.add('focus');
  const id = edgeIdFor(s.from, s.to); if (id) { edgeEls[id].classList.add('focus'); gEdges.appendChild(edgeEls[id]); }
}
function selectNode(id){
  currentFlow = null; document.querySelectorAll('.flows li').forEach(li => li.classList.remove('active'));
  const nodes = new Set([id]), edges = new Set();
  DATA.edges.forEach(e => { if (e.from === id || e.to === id) { edges.add(e.id); nodes.add(e.from); nodes.add(e.to); } });
  setClasses(nodes, edges); nodeEls[id].classList.add('focus');
  const n = nodeById[id];
  document.getElementById('stepsTitle').hidden = false;
  const d = document.getElementById('flowDesc'); d.hidden = false; d.innerHTML = `<b>${n.label}</b> · ${layerOf[n.layer].label}<br>${n.description}` + (n.file ? `<br><code>${n.file}</code>` : '');
  const ol = document.getElementById('steps'); ol.innerHTML = '';
  DATA.edges.filter(e => e.from === id || e.to === id).forEach(e => {
    const li = document.createElement('li'); li.innerHTML = `<span class="n">·</span><span><span class="who">${e.from}</span> → <span class="who">${e.to}</span><br><span class="what">${e.kind}${e.label ? ' · ' + e.label : ''}</span></span>`; ol.appendChild(li);
  });
  const flows = DATA.flows.filter(f => f.steps.some(s => s.from === id || s.to === id));
  if (flows.length) { const li = document.createElement('li'); li.innerHTML = `<span class="n">in</span><span class="what">${flows.map(f => f.name).join(' · ')}</span>`; ol.appendChild(li); }
}
function clearSelection(){
  currentFlow = null; setClasses(null, null);
  document.querySelectorAll('.flows li').forEach(li => li.classList.remove('active'));
  document.getElementById('stepsTitle').hidden = true; document.getElementById('flowDesc').hidden = true; document.getElementById('steps').innerHTML = '';
  document.getElementById('search').value = '';
}
document.getElementById('clear').onclick = clearSelection;
document.getElementById('search').addEventListener('input', ev => {
  const q = ev.target.value.trim().toLowerCase();
  if (!q) { if (!currentFlow) setClasses(null, null); return; }
  const nodes = new Set(DATA.nodes.filter(n => (n.label + ' ' + n.description + ' ' + n.module).toLowerCase().includes(q)).map(n => n.id));
  setClasses(nodes, new Set());
});

// ---- panels
const ul = document.getElementById('flows');
DATA.flows.forEach((f, i) => { const li = document.createElement('li'); li.dataset.id = f.id; li.innerHTML = `<span class="n">${i + 1}</span><span>${f.name}</span>`; li.addEventListener('click', () => selectFlow(f)); ul.appendChild(li); });
const legend = document.getElementById('legend');
DATA.layers.forEach(l => { const s = document.createElement('span'); s.style.setProperty('--c', l.color); s.textContent = `${l.label} · ${columns[l.id].length}`; legend.appendChild(s); });
fit();
})();
</script>
</body>
</html>
'''
data_json = json.dumps(DATA, ensure_ascii=False).replace('</', '<\\/')
with open(f'{ROOT}/docs/architecture/architecture.html', 'w') as f:
    f.write(HTML.replace('__DATA__', data_json))

# ---------------------------------------------------------------- README links
readme = open(f'{ROOT}/README.md').read()
section = '''## Diagramas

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

'''
marker = '## Builds nativos'
assert readme.count(marker) == 1
if '## Diagramas' in readme:
    readme = re.sub(r'## Diagramas\n.*?(?=## Builds nativos)', section, readme, flags=re.S)
else:
    readme = readme.replace(marker, section + marker)
open(f'{ROOT}/README.md', 'w').write(readme)
print('nodes', len(N), 'edges', len(E), 'flows', len(F), 'missing files', missing)
