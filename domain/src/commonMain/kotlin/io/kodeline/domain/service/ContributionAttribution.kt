package io.kodeline.domain.service

import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.SourceIdentity

// Adapters identify people by their source login. The user's own login (or external id) is
// mapped onto the canonical developer id so metrics work across sources.
object ContributionAttribution {
    fun attribute(contributions: List<Contribution>, identity: SourceIdentity, me: DeveloperId): List<Contribution> =
        contributions.map { attribute(it, identity, me) }

    fun attribute(contribution: Contribution, identity: SourceIdentity, me: DeveloperId): Contribution = when (contribution) {
        is Contribution.Commit -> if (contribution.developerId.isMe(identity)) contribution.authoredBy(me) else contribution
        is Contribution.MergeRequest -> if (contribution.developerId.isMe(identity)) contribution.authoredBy(me) else contribution
        is Contribution.Review -> contribution
            .let { if (it.developerId.isMe(identity)) it.reviewedBy(me) else it }
            .let { if (it.authorOfMergeRequest.isMe(identity)) it.onMergeRequestOf(me) else it }
    }

    private fun DeveloperId.isMe(identity: SourceIdentity) = value == identity.login || value == identity.externalId
}
