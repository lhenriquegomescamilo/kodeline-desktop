# Definições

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
