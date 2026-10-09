package io.kodeline.infrastructure.persistence

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.AppVersion
import io.kodeline.domain.model.AvailableUpdate
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.Theme
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.CloudSettings
import io.kodeline.domain.model.CodeComment
import io.kodeline.domain.model.CommentId
import io.kodeline.domain.model.CommitSha
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.ContributionFilter
import io.kodeline.domain.model.Developer
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.Language
import io.kodeline.domain.model.LinesChanged
import io.kodeline.domain.model.MergeRequestRef
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.MetricsSettings
import io.kodeline.domain.model.PendingUpdate
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.ReviewOutcome
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SprintState
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.StoryPoints
import io.kodeline.domain.model.SyncLogEntry
import io.kodeline.domain.model.SyncOutcome
import io.kodeline.domain.model.SyncSettings
import io.kodeline.domain.model.Ticket
import io.kodeline.domain.model.TicketComment
import io.kodeline.domain.model.TicketKey
import io.kodeline.domain.model.TicketLink
import io.kodeline.domain.model.TicketRole
import io.kodeline.domain.model.TicketStatus
import io.kodeline.domain.model.TicketType
import io.kodeline.domain.model.UpdateSettings
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.PendingUpdateRepository
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.port.SyncLogRepository
import io.kodeline.domain.port.TicketRepository
import io.kodeline.infrastructure.persistence.db.Mr_comment as MrCommentRecord
import io.kodeline.infrastructure.persistence.db.Mr_file as MrFileRecord
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
import io.kodeline.infrastructure.persistence.db.Contribution as ContributionRecord
import io.kodeline.infrastructure.persistence.db.Sprint as SprintRecord
import io.kodeline.infrastructure.persistence.db.Sync_log as SyncLogRecord
import io.kodeline.infrastructure.persistence.db.Ticket as TicketRecord
import io.kodeline.infrastructure.persistence.db.Ticket_comment as TicketCommentRecord
import io.kodeline.infrastructure.persistence.db.Ticket_link as TicketLinkRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

// Ports are suspend: blocking JDBC work moves onto Dispatchers.IO so the caller's dispatcher
// stays free. Filters that the domain already expresses (ContributionFilter) run in Kotlin
// over the window's rows; a single-user local database stays small enough.

class SqlDelightContributionRepository(private val db: KodelineDatabase) : ContributionRepository {
    private val queries get() = db.contributionQueries

    override suspend fun upsertAll(items: List<Contribution>): Either<PersistenceError, Int> = io {
        db.transaction { items.forEach { upsert(it) } }
        items.size
    }

    override suspend fun inWindow(window: SprintWindow, filter: ContributionFilter): Either<PersistenceError, List<Contribution>> = io {
        val (from, to) = window.epochBounds()
        queries.selectInWindow(from, to).executeAsList().withChildren()
    }.flatMapRows { rows -> rows.map { it.toDomain() } }.map { contributions -> contributions.filter(filter::matches) }

    override suspend fun recent(limit: Int, filter: ContributionFilter): Either<PersistenceError, List<Contribution>> = io {
        queries.selectAllRecentFirst().executeAsList().withChildren()
    }.flatMapRows { rows -> rows.map { it.toDomain() } }.map { contributions -> contributions.filter(filter::matches).take(limit) }

    private class Row(val contribution: ContributionRecord, val comments: List<MrCommentRecord>, val files: List<MrFileRecord>)

    // Two extra queries per chunk of merge requests, never one per row; chunks stay under
    // SQLite's bound-variable limit.
    private fun List<ContributionRecord>.withChildren(): List<Row> {
        val ids = filter { it.kind == "MergeRequest" }.map { it.id }
        val comments = ids.chunked(CHUNK).flatMap { queries.mrCommentsOf(it).executeAsList() }.groupBy { it.contribution_id }
        val files = ids.chunked(CHUNK).flatMap { queries.mrFilesOf(it).executeAsList() }.groupBy { it.contribution_id }
        return map { Row(it, comments[it.id].orEmpty(), files[it.id].orEmpty()) }
    }

    override suspend fun clear(): Either<PersistenceError, Unit> = io { queries.clear() }

    private fun upsert(c: Contribution) {
        when (c) {
            is Contribution.Commit -> queries.upsert(
                id = c.id.value, kind = "Commit", developer_id = c.developerId.value, source = c.source.name, namespace = c.repository.namespace,
                repo_name = c.repository.name, occurred_at = c.occurredAt.toEpoch(), sha = c.sha.value, message = c.message, branch = c.branch,
                lines_added = c.linesChanged.added.toLong(), lines_removed = c.linesChanged.removed.toLong(),
                number = null, title = null, source_branch = null, mr_state = null, opened_at = null, merged_at = null, commits_count = null, review_rounds = null, linked_ticket = null,
                mr_number = null, author_of_mr = null, outcome = null, comments_count = null, requested_at = null, submitted_at = null, files_changed = null,
            )
            is Contribution.MergeRequest -> queries.upsert(
                id = c.id.value, kind = "MergeRequest", developer_id = c.developerId.value, source = c.source.name, namespace = c.repository.namespace,
                repo_name = c.repository.name, occurred_at = c.occurredAt.toEpoch(), sha = null, message = null, branch = null,
                lines_added = c.linesChanged.added.toLong(), lines_removed = c.linesChanged.removed.toLong(),
                number = c.number.toLong(), title = c.title, source_branch = c.sourceBranch, mr_state = c.state.name, opened_at = c.openedAt.toEpoch(),
                merged_at = c.mergedAt?.toEpoch(), commits_count = c.commitsCount.toLong(), review_rounds = c.reviewRounds.toLong(), linked_ticket = c.linkedTicket?.value,
                mr_number = null, author_of_mr = null, outcome = null, comments_count = c.commentsCount.toLong(), requested_at = null, submitted_at = null, files_changed = c.filesChanged.toLong(),
            ).also {
                queries.deleteMrChildren(c.id.value)
                c.comments.forEach { m -> queries.insertMrComment(c.id.value, m.id.value, m.author, m.createdAt.toEpoch(), m.excerpt, m.path, m.url) }
                c.files.forEachIndexed { i, path -> queries.insertMrFile(c.id.value, i.toLong(), path) }
            }
            is Contribution.Review -> queries.upsert(
                id = c.id.value, kind = "Review", developer_id = c.developerId.value, source = c.source.name, namespace = c.repository.namespace,
                repo_name = c.repository.name, occurred_at = c.occurredAt.toEpoch(), sha = null, message = null, branch = null,
                lines_added = null, lines_removed = null,
                number = null, title = null, source_branch = null, mr_state = null, opened_at = null, merged_at = null, commits_count = null, review_rounds = null, linked_ticket = null,
                mr_number = c.mergeRequest.number.toLong(), author_of_mr = c.authorOfMergeRequest.value, outcome = c.outcome.name,
                comments_count = c.commentsCount.toLong(), requested_at = c.requestedAt.toEpoch(), submitted_at = c.submittedAt.toEpoch(), files_changed = null,
            )
        }
    }

    private fun Row.toDomain(): Either<PersistenceError, Contribution> = either { with(contribution) {
        val repository = RepositoryRef(source.toEnum(), namespace, repo_name)
        val developer = DeveloperId(developer_id)
        when (kind) {
            "Commit" -> Contribution.Commit(
                developerId = developer,
                repository = repository,
                occurredAt = occurred_at.toInstant(),
                sha = corruptIfLeft(CommitSha.of(sha ?: raise(PersistenceError.Storage("commit $id without sha"))), "commit $id"),
                message = message.orEmpty(),
                branch = branch.orEmpty(),
                linesChanged = lines(),
            )
            "MergeRequest" -> corruptIfLeft(
                Contribution.MergeRequest.of(
                    developerId = developer,
                    repository = repository,
                    number = (number ?: 0L).toInt(),
                    title = title.orEmpty(),
                    sourceBranch = source_branch.orEmpty(),
                    state = (mr_state ?: MergeRequestState.Open.name).toEnum(),
                    openedAt = (opened_at ?: occurred_at).toInstant(),
                    mergedAt = merged_at?.toInstant(),
                    commitsCount = (commits_count ?: 0L).toInt(),
                    linesChanged = lines(),
                    linkedTicket = linked_ticket?.let { corruptIfLeft(TicketKey.of(it), "merge request $id link") },
                    reviewRounds = (review_rounds ?: 0L).toInt(),
                    filesChanged = (files_changed ?: 0L).toInt(),
                    commentsCount = (comments_count ?: 0L).toInt(),
                    comments = comments.map { CodeComment(CommentId(it.comment_id), it.author, it.created_at.toInstant(), it.excerpt, it.path, it.url) },
                    files = files.map { it.path },
                ),
                "merge request $id",
            )
            "Review" -> corruptIfLeft(
                Contribution.Review.of(
                    developerId = developer,
                    mergeRequest = MergeRequestRef(repository, (mr_number ?: 0L).toInt()),
                    authorOfMergeRequest = DeveloperId(author_of_mr.orEmpty()),
                    outcome = (outcome ?: ReviewOutcome.Commented.name).toEnum(),
                    commentsCount = (comments_count ?: 0L).toInt(),
                    requestedAt = (requested_at ?: occurred_at).toInstant(),
                    submittedAt = (submitted_at ?: occurred_at).toInstant(),
                ),
                "review $id",
            )
            else -> raise(PersistenceError.Storage("unknown contribution kind '$kind' for $id"))
        }
    } }

    private fun ContributionRecord.lines(): LinesChanged =
        LinesChanged.of((lines_added ?: 0L).toInt(), (lines_removed ?: 0L).toInt()).fold({ LinesChanged.None }, { it })

    private companion object {
        const val CHUNK = 500
    }
}

class SqlDelightTicketRepository(private val db: KodelineDatabase) : TicketRepository {
    private val queries get() = db.ticketQueries

    override suspend fun upsertAll(items: List<Ticket>): Either<PersistenceError, Int> = io {
        db.transaction {
            items.forEach {
                queries.upsert(
                    it.key.value, it.summary, it.type.name, it.status.name, it.storyPoints?.value?.toLong(), it.sprintId?.value,
                    it.assignee?.value.orEmpty(), it.createdAt.toEpoch(), it.startedAt?.toEpoch(), it.doneAt?.toEpoch(),
                    it.roles.joinToString(",") { role -> role.name },
                )
                queries.deleteChildren(it.key.value)
                it.comments.forEach { c -> queries.insertComment(it.key.value, c.id.value, c.author, c.createdAt.toEpoch(), c.excerpt) }
                it.links.forEachIndexed { i, l -> queries.insertLink(it.key.value, i.toLong(), l.key.value, l.relation, l.summary) }
            }
        }
        items.size
    }

    override suspend fun find(key: TicketKey): Either<PersistenceError, Ticket?> =
        io { queries.selectByKey(key.value).executeAsList().withChildren() }.flatMapRows { rows -> rows.map { it.toDomain() } }.map { it.firstOrNull() }

    override suspend fun bySprint(sprintId: SprintId): Either<PersistenceError, List<Ticket>> =
        io { queries.selectBySprint(sprintId.value).executeAsList().withChildren() }.flatMapRows { rows -> rows.map { it.toDomain() } }

    override suspend fun inWindow(window: SprintWindow): Either<PersistenceError, List<Ticket>> = io {
        val (from, to) = window.epochBounds()
        queries.selectInWindow(from, to).executeAsList().withChildren()
    }.flatMapRows { rows -> rows.map { it.toDomain() } }

    override suspend fun all(): Either<PersistenceError, List<Ticket>> =
        io { queries.selectAll().executeAsList().withChildren() }.flatMapRows { rows -> rows.map { it.toDomain() } }

    override suspend fun clear(): Either<PersistenceError, Unit> = io { queries.clear() }

    private class Row(val ticket: TicketRecord, val comments: List<TicketCommentRecord>, val links: List<TicketLinkRecord>)

    // Two extra queries for the whole list, never one per ticket.
    private fun List<TicketRecord>.withChildren(): List<Row> {
        if (isEmpty()) return emptyList()
        val keys = map { it.ticket_key }
        val comments = queries.commentsOf(keys).executeAsList().groupBy { it.ticket_key }
        val links = queries.linksOf(keys).executeAsList().groupBy { it.ticket_key }
        return map { Row(it, comments[it.ticket_key].orEmpty(), links[it.ticket_key].orEmpty()) }
    }

    private fun Row.toDomain(): Either<PersistenceError, Ticket> = either {
        with(ticket) {
            corruptIfLeft(
                Ticket.of(
                    key = corruptIfLeft(TicketKey.of(ticket_key), "ticket key $ticket_key"),
                    summary = summary,
                    type = ticket_type.toEnum<TicketType>(),
                    status = status.toEnum<TicketStatus>(),
                    assignee = assignee.takeIf { it.isNotEmpty() }?.let(::DeveloperId),
                    createdAt = created_at.toInstant(),
                    storyPoints = story_points?.let { corruptIfLeft(StoryPoints.of(it.toInt()), "ticket $ticket_key points") },
                    sprintId = sprint_id?.let(::SprintId),
                    startedAt = started_at?.toInstant(),
                    doneAt = done_at?.toInstant(),
                    roles = roles.split(',').filter { it.isNotEmpty() }.map { it.toEnum<TicketRole>() }.toSet(),
                    comments = comments.map { TicketComment(CommentId(it.comment_id), it.author, it.created_at.toInstant(), it.excerpt) },
                    links = links.map { TicketLink(corruptIfLeft(TicketKey.of(it.linked_key), "ticket $ticket_key link ${it.linked_key}"), it.relation, it.summary) },
                ),
                "ticket $ticket_key",
            )
        }
    }
}

class SqlDelightSprintRepository(private val db: KodelineDatabase) : SprintRepository {
    private val queries get() = db.sprintQueries

    override suspend fun upsertAll(items: List<Sprint>): Either<PersistenceError, Int> = io {
        db.transaction {
            items.forEach {
                queries.upsert(
                    it.id.value, it.name, it.window.start.toString(), it.window.end.toString(), it.committed.value.toLong(),
                    it.delivered.value.toLong(), it.state.name, it.ticketKeys.joinToString(",") { key -> key.value },
                )
            }
        }
        items.size
    }

    override suspend fun find(id: SprintId): Either<PersistenceError, Sprint?> =
        io { queries.selectById(id.value).executeAsOneOrNull() }.flatMapRow { it?.toDomain() }

    override suspend fun all(): Either<PersistenceError, List<Sprint>> =
        io { queries.selectAll().executeAsList() }.flatMapRows { rows -> rows.map { it.toDomain() } }

    override suspend fun active(): Either<PersistenceError, Sprint?> =
        io { queries.selectActive().executeAsOneOrNull() }.flatMapRow { it?.toDomain() }

    override suspend fun clear(): Either<PersistenceError, Unit> = io { queries.clear() }

    private fun SprintRecord.toDomain(): Either<PersistenceError, Sprint> = either {
        Sprint(
            id = SprintId(id),
            name = name,
            window = corruptIfLeft(SprintWindow.of(LocalDate.parse(window_start), LocalDate.parse(window_end)), "sprint $id window"),
            committed = corruptIfLeft(StoryPoints.of(committed.toInt()), "sprint $id committed"),
            delivered = corruptIfLeft(StoryPoints.of(delivered.toInt()), "sprint $id delivered"),
            ticketKeys = ticket_keys.split(',').filter { it.isNotBlank() }.map { corruptIfLeft(TicketKey.of(it), "sprint $id ticket $it") }.toSet(),
            state = state.toEnum<SprintState>(),
        )
    }
}

class SqlDelightDeveloperRepository(private val db: KodelineDatabase) : DeveloperRepository {
    private val queries get() = db.developerQueries

    override suspend fun save(developer: Developer): Either<PersistenceError, Unit> = io {
        db.transaction {
            queries.upsertDeveloper(developer.id.value, developer.displayName)
            queries.deleteIdentities(developer.id.value)
            developer.identities.forEach { queries.insertIdentity(developer.id.value, it.source.name, it.externalId, it.login) }
        }
    }

    override suspend fun me(): Either<PersistenceError, Developer?> = io {
        db.transactionWithResult {
            queries.selectDeveloper().executeAsOneOrNull()?.let { row ->
                row to queries.selectIdentities(row.id).executeAsList().map { SourceIdentity(it.source.toEnum(), it.external_id, it.login) }.toSet()
            }
        }
    }.flatMapRow { pair ->
        pair?.let { (row, identities) -> either { corruptIfLeft(Developer.of(DeveloperId(row.id), row.display_name, identities), "developer ${row.id}") } }
    }
}

class SqlDelightSettingsRepository(private val db: KodelineDatabase) : SettingsRepository {
    private val queries get() = db.settingsQueries

    override suspend fun load(): Either<PersistenceError, Settings> = io {
        db.transactionWithResult {
            val row = queries.selectSettings().executeAsOneOrNull()
            val integrations = queries.selectIntegrations().executeAsList().associate { r ->
                val source = r.source.toEnum<SourceSystem>()
                source to IntegrationSettings(
                    source = source,
                    enabled = r.enabled.toBoolean(),
                    accessMethod = r.access_method.toEnum(),
                    organisation = r.organisation,
                    instanceUrl = r.instance_url,
                    boardId = r.board_id?.let(::BoardId),
                    storyPointsField = r.story_points_field,
                    tokenExpiresAt = r.token_expires_at?.toInstant(),
                )
            }
            if (row == null) {
                Settings.Default.copy(integrations = Settings.Default.integrations + integrations)
            } else {
                Settings(
                    integrations = Settings.Default.integrations + integrations,
                    metrics = MetricsSettings(row.sprint_length_days.toInt(), row.count_reviews.toBoolean(), row.link_by_key.toBoolean(), row.count_unpointed.toBoolean(), row.first_response_target_hours.toInt()),
                    sync = SyncSettings(row.frequency_minutes.toInt()),
                    appearance = row.appearance.toEnum<Appearance>(),
                    translucency = row.translucency.toTranslucency(),
                    language = row.language.toEnum<Language>(),
                    theme = row.theme.toEnum<Theme>(),
                    cloud = CloudSettings(row.cloud_send_metrics.toBoolean(), row.cloud_api_url),
                    updates = UpdateSettings(row.updates_auto_install.toBoolean()),
                )
            }
        }
    }

    override suspend fun save(settings: Settings): Either<PersistenceError, Unit> = io {
        db.transaction {
            queries.upsertSettings(
                settings.metrics.sprintLengthDays.toLong(), settings.metrics.countReviewsAsContribution.toDb(), settings.metrics.linkMergeRequestsByKey.toDb(),
                settings.metrics.countUnpointedAsOne.toDb(), settings.metrics.firstResponseTargetHours.toLong(),
                settings.sync.frequencyMinutes.toLong(), settings.appearance.name, settings.language.name, settings.theme.name,
                settings.cloud.sendMetrics.toDb(), settings.cloud.apiUrl, settings.updates.autoInstall.toDb(), settings.translucency.toDb(),
            )
            settings.integrations.values.forEach {
                queries.upsertIntegration(
                    it.source.name, it.enabled.toDb(), it.accessMethod.name, it.organisation, it.instanceUrl, it.boardId?.value, it.storyPointsField, it.tokenExpiresAt?.toEpoch(),
                )
            }
        }
    }
}

class SqlDelightPendingUpdateRepository(private val db: KodelineDatabase) : PendingUpdateRepository {
    private val queries get() = db.updateQueries

    // A version that no longer parses counts as nothing found: the next check finds it again.
    override suspend fun load(): Either<PersistenceError, PendingUpdate?> = io {
        queries.selectPendingUpdate().executeAsOneOrNull()?.let { row ->
            val version = AppVersion.of(row.version).getOrElse { return@let null }
            PendingUpdate(AvailableUpdate(version, row.file_name, row.site, row.size_bytes, row.sha256, row.signature), row.installer)
        }
    }

    override suspend fun save(update: PendingUpdate): Either<PersistenceError, Unit> = io {
        val u = update.update
        queries.upsertPendingUpdate(u.version.value, u.fileName, u.site, u.sizeBytes, u.sha256, u.signature, update.installer)
    }

    override suspend fun clear(): Either<PersistenceError, Unit> = io { queries.clearPendingUpdate() }
}

class SqlDelightSyncLogRepository(private val db: KodelineDatabase) : SyncLogRepository {
    private val queries get() = db.syncLogQueries

    override suspend fun record(entry: SyncLogEntry): Either<PersistenceError, Unit> = io {
        val outcome = entry.outcome
        queries.upsert(
            source = entry.source.name,
            method = entry.method.name,
            started_at = entry.startedAt.toEpoch(),
            finished_at = entry.finishedAt.toEpoch(),
            contributions = (outcome as? SyncOutcome.Completed)?.contributions?.toLong(),
            tickets = (outcome as? SyncOutcome.Completed)?.tickets?.toLong(),
            sprints = (outcome as? SyncOutcome.Completed)?.sprints?.toLong(),
            error = (outcome as? SyncOutcome.Failed)?.let { SyncErrorCodec.encode(it.error) },
        )
    }

    override suspend fun latest(): Either<PersistenceError, Map<SourceSystem, SyncLogEntry>> =
        io { queries.selectAll().executeAsList() }.flatMapRows { rows -> rows.map { it.toDomain() } }.map { entries -> entries.associateBy { it.source } }

    override suspend fun clear(): Either<PersistenceError, Unit> = io { queries.clear() }

    private fun SyncLogRecord.toDomain(): Either<PersistenceError, SyncLogEntry> = either {
        val outcome = when (val encoded = error) {
            null -> SyncOutcome.Completed((contributions ?: 0L).toInt(), (tickets ?: 0L).toInt(), (sprints ?: 0L).toInt())
            else -> SyncOutcome.Failed(SyncErrorCodec.decode(encoded) ?: raise(PersistenceError.Storage("corrupt sync error '$encoded'")))
        }
        SyncLogEntry(source.toEnum(), method.toEnum<AccessMethod>(), started_at.toInstant(), finished_at.toInstant(), outcome)
    }
}

private suspend inline fun <A> io(crossinline block: () -> A): Either<PersistenceError, A> = withContext(Dispatchers.IO) { catching { block() } }

private fun <R, A> Either<PersistenceError, List<R>>.flatMapRows(map: (List<R>) -> List<Either<PersistenceError, A>>): Either<PersistenceError, List<A>> =
    flatMap { rows -> either { map(rows).map { it.bind() } } }

private fun <R, A> Either<PersistenceError, R>.flatMapRow(map: (R) -> Either<PersistenceError, A>?): Either<PersistenceError, A?> =
    flatMap { row -> map(row)?.map { it } ?: Either.Right(null) }

private fun <E, A, B> Either<E, A>.flatMap(f: (A) -> Either<E, B>): Either<E, B> = fold({ Either.Left(it) }, f)
