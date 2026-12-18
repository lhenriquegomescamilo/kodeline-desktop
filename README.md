# Kodeline

Desktop application (macOS, Windows, Linux) that shows your individual performance based on the
work you already do: code on GitHub and GitLab, Jira tickets and velocity per sprint.
Your data stays on your computer.

Website: [kodeline.io](https://kodeline.io)

![Kodeline overview](docs/screenshots/overview.png)

## What it shows

| Code | Tickets |
|---|---|
| ![Code contributions](docs/screenshots/code.png) | ![Jira tickets](docs/screenshots/tickets.png) |
| **Velocity** | **Reviews** |
| ![Velocity per sprint](docs/screenshots/velocity.png) | ![Code reviews](docs/screenshots/reviews.png) |
| **Work network** | **Dark theme** |
| ![Work network](docs/screenshots/network.png) | ![Overview in the dark theme](docs/screenshots/overview-dark.png) |

## How it works

- Each source is read through its API with a token or through the already authenticated CLI (`gh`,
  `glab`, [`jira`](https://github.com/ankitpokhrel/jira-cli)), whichever you choose in Settings.
- Everything is stored locally in SQLite (`~/.kodeline/kodeline.db`). Tokens go to the Keychain
  (macOS) or to an encrypted file (Windows, Linux).
- Syncing is manual or scheduled. The interface is available in Portuguese and English, with a
  light or dark theme.

## Running

Requirement: JDK 21.

```
./gradlew :app:run     # opens the window (JVM, on any system)
macos/build.sh         # native macOS app in macos/build/Kodeline.app (Apple silicon, Xcode)
```

## Installers

```
macos/build.sh --release X.Y.Z                    # macos/build/Kodeline-X.Y.Z.dmg
./gradlew :app:packageDistributionForCurrentOS    # .msi or .deb in app/build/compose/binaries
```

Each system only builds its own format. On Linux, the `.deb` needs `fakeroot`. The macOS app is
ad hoc signed, without notarization: Gatekeeper shows a warning the first time you open it.

## Development

Kotlin Multiplatform and Compose Multiplatform, with DDD and Clean Architecture (ports & adapters),
Arrow `Either`, Kotest and Konsist.

- Project rules and code map: [CONTRIBUTING.md](CONTRIBUTING.md)
- Tests: `./gradlew jvmTest :konsist-test:test`, plus `./gradlew macosArm64Test` on a Mac
- Decisions: [docs/adr](docs/adr); sequence diagrams: [docs/sequences](docs/sequences);
  architecture map: [docs/architecture](docs/architecture)

## License

[Apache License 2.0](LICENSE).
