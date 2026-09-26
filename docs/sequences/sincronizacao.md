# Sincronização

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
