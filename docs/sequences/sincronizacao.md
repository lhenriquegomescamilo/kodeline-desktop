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
- `ShellViewModel`: alimenta a `SyncActivity` (passos, progresso por fonte), a central de notificações (`SyncFailed` → card de erro, fim do ciclo → card Info), recarrega as sprints e faz *bump* da versão dos dados para os ecrãs recarregarem.

## Consultas do domínio (sem eventos)

`GetPerformanceOverview` (`SprintScorer`, `VelocityCalculator`), `ListContributions`, `GetReviewMetrics`
(`ReviewMetricsCalculator`) e `GetWorkNetwork` (rede eu → sprints → tickets → MRs / PRs → comentários,
caminhos e alcance por BFS do kotlin-graphs) leem o que a sincronização escreveu.
