# Sprints e velocidade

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
