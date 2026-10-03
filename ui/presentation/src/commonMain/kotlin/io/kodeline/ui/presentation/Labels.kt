package io.kodeline.ui.presentation

import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.Language
import io.kodeline.domain.model.Theme
import io.kodeline.domain.model.TicketRole
import io.kodeline.domain.model.TicketStatus
import io.kodeline.domain.model.TicketType

// Enum values as the user reads them, in the current language.
fun statusLabel(status: TicketStatus) = when (status) {
    TicketStatus.ToDo -> Strings.statusToDo
    TicketStatus.InProgress -> Strings.statusInProgress
    TicketStatus.InReview -> Strings.statusInReview
    TicketStatus.Done -> Strings.statusDone
}

fun typeLabel(type: TicketType) = when (type) {
    TicketType.Story -> Strings.typeStory
    TicketType.Task -> Strings.typeTask
    TicketType.Bug -> Strings.typeBug
}

fun roleLabel(role: TicketRole) = when (role) {
    TicketRole.Assignee -> Strings.roleAssignee
    TicketRole.Reporter -> Strings.roleReporter
    TicketRole.Commenter -> Strings.roleCommenter
}

fun themeName(theme: Theme): String = when (theme) {
    Theme.Default -> Strings.themeDefault
    Theme.Teal -> Strings.themeTeal
    Theme.Red -> Strings.themeRed
    Theme.DeepOrange -> Strings.themeDeepOrange
    Theme.BlueGray -> Strings.themeBlueGray
    Theme.Purple -> Strings.themePurple
}

fun appearanceName(appearance: Appearance): String = when (appearance) {
    Appearance.System -> Strings.appearanceSystem
    Appearance.Light -> Strings.appearanceLight
    Appearance.Dark -> Strings.appearanceDark
}

fun languageName(language: Language): String = when (language) {
    Language.System -> Strings.languageSystem
    Language.Portuguese -> Strings.languagePortuguese
    Language.English -> Strings.languageEnglish
}

fun accessMethodName(method: AccessMethod): String = when (method) {
    AccessMethod.Api -> "API"
    AccessMethod.Cli -> "CLI"
}

fun yesNo(value: Boolean): String = if (value) Strings.yes else Strings.no
