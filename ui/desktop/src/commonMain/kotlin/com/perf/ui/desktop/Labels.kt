package com.perf.ui.desktop

import com.perf.domain.model.TicketRole
import com.perf.domain.model.TicketStatus
import com.perf.domain.model.TicketType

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
