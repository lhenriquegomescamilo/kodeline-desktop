package io.kodeline.ui.presentation

import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem

// What changed between two settings, one line per value, in the current language. Secrets
// live in the keychain and never appear here.
fun settingsChanges(before: Settings, after: Settings): List<String> = buildList {
    fun <T> changed(label: String, old: T, new: T, show: (T) -> String = { it.toString() }) {
        if (old != new) add("$label: ${show(old)} → ${show(new)}")
    }
    changed(Strings.sprintLength, before.metrics.sprintLengthDays, after.metrics.sprintLengthDays)
    changed(Strings.countReviews, before.metrics.countReviewsAsContribution, after.metrics.countReviewsAsContribution, ::yesNo)
    changed(Strings.linkByKey, before.metrics.linkMergeRequestsByKey, after.metrics.linkMergeRequestsByKey, ::yesNo)
    changed(Strings.countUnpointed, before.metrics.countUnpointedAsOne, after.metrics.countUnpointedAsOne, ::yesNo)
    changed(Strings.firstResponseTarget, before.metrics.firstResponseTargetHours, after.metrics.firstResponseTargetHours)
    changed(Strings.frequency, before.sync.frequencyMinutes, after.sync.frequencyMinutes) { if (it == 0) Strings.manualOnly else Strings.everyNMinutes.replace("%d", Format.int(it)) }
    changed(Strings.appearance, before.appearance, after.appearance, ::appearanceName)
    changed(Strings.translucency, before.translucency.enabled, after.translucency.enabled, ::yesNo)
    changed(Strings.transparencyLevel, before.translucency.transparency, after.translucency.transparency) { "${Format.int(it)}%" }
    changed(Strings.blurLevel, before.translucency.blur, after.translucency.blur) { "${Format.int(it)}%" }
    changed(Strings.languageLabel, before.language, after.language, ::languageName)
    changed(Strings.themeLabel, before.theme, after.theme, ::themeName)
    changed(Strings.cloudSendMetrics, before.cloud.sendMetrics, after.cloud.sendMetrics, ::yesNo)
    changed(Strings.cloudServer, before.cloud.apiUrl, after.cloud.apiUrl)
    changed(Strings.autoUpdate, before.updates.autoInstall, after.updates.autoInstall, ::yesNo)
    SourceSystem.entries.forEach { source ->
        val old = before.integration(source)
        val new = after.integration(source)
        val name = Format.source(source)
        changed("$name · ${Strings.enabledLabel}", old.enabled, new.enabled, ::yesNo)
        changed("$name · ${Strings.accessMethod}", old.accessMethod, new.accessMethod, ::accessMethodName)
        changed("$name · ${Strings.organisation}", old.organisation, new.organisation) { it.ifBlank { "—" } }
        changed("$name · ${Strings.instanceUrl}", old.instanceUrl, new.instanceUrl) { it.ifBlank { "—" } }
        if (source == SourceSystem.Jira) {
            changed("$name · ${Strings.board}", old.boardId?.value, new.boardId?.value) { it ?: "—" }
            changed("$name · ${Strings.storyPointsField}", old.storyPointsField, new.storyPointsField)
        }
    }
}
