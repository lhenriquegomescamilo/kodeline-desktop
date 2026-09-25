package io.kodeline.domain.model

import kotlin.jvm.JvmInline

@JvmInline
value class DeveloperId(val value: String)

@JvmInline
value class SprintId(val value: String)

@JvmInline
value class BoardId(val value: String)

@JvmInline
value class SecretKey(val value: String) {
    companion object {
        fun token(source: SourceSystem) = SecretKey("${source.name.lowercase()}.token")

        // The Kodeline server's refresh token; the access token is never stored.
        fun kodelineRefreshToken() = SecretKey("kodeline.refresh-token")
    }
}

@JvmInline
value class ContributionId(val value: String) {
    companion object {
        fun commit(repository: RepositoryRef, sha: CommitSha) = ContributionId("${repository.source}:${repository.fullName}:commit:${sha.value}")
        fun mergeRequest(ref: MergeRequestRef) = ContributionId("${ref.repository.source}:${ref.repository.fullName}:mr:${ref.number}")
        fun review(ref: MergeRequestRef, reviewer: DeveloperId, submittedAt: kotlin.time.Instant) =
            ContributionId("${ref.repository.source}:${ref.repository.fullName}:mr:${ref.number}:review:${reviewer.value}:${submittedAt.toEpochMilliseconds()}")
    }
}

@JvmInline
value class CommentId(val value: String)
