package io.kodeline.infrastructure.system

enum class OperatingSystem {
    MacOs, Windows, Linux, Other;

    companion object {
        fun current(name: String = System.getProperty("os.name").orEmpty()): OperatingSystem = when {
            name.contains("mac", ignoreCase = true) || name.contains("darwin", ignoreCase = true) -> MacOs
            name.contains("win", ignoreCase = true) -> Windows
            name.contains("nux", ignoreCase = true) || name.contains("nix", ignoreCase = true) -> Linux
            else -> Other
        }
    }
}
