# Atualização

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
