package io.kodeline.domain.model

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.domain.error.ValidationError

// The "me" of the application: one identity per source system at most.
@ConsistentCopyVisibility
data class Developer private constructor(
    val id: DeveloperId,
    val displayName: String,
    val identities: Set<SourceIdentity>,
) {
    fun identity(source: SourceSystem): SourceIdentity? = identities.firstOrNull { it.source == source }

    // Replaces the identity of the same source, so the invariant always holds.
    fun linkIdentity(identity: SourceIdentity): Developer =
        copy(identities = identities.filterNot { it.source == identity.source }.toSet() + identity)

    fun rename(displayName: String): Developer = copy(displayName = displayName)

    companion object {
        fun of(
            id: DeveloperId,
            displayName: String,
            identities: Set<SourceIdentity> = emptySet(),
        ): Either<ValidationError, Developer> = either {
            val duplicated = identities.groupBy { it.source }.filterValues { it.size > 1 }.keys
            ensure(duplicated.isEmpty()) { ValidationError.Inconsistent("more than one identity for $duplicated") }
            ensure(displayName.isNotBlank()) { ValidationError.InvalidFormat("displayName", displayName) }
            Developer(id, displayName, identities)
        }
    }
}
