package io.kodeline.infrastructure.gitlab

import io.kodeline.domain.model.SourceSystem
import io.kodeline.testing.SourceControlContract

class GitLabRestSourceControlContractSpec : SourceControlContract(
    SourceSystem.GitLab,
    { GitLabRestSourceControl(GitLabFixtures.restClient(), { "glpat-recorded" }, "kodeline") },
)

class GitLabCliSourceControlContractSpec : SourceControlContract(
    SourceSystem.GitLab,
    { GitLabCliSourceControl(GitLabFixtures.cliRunner(), "kodeline") },
)
