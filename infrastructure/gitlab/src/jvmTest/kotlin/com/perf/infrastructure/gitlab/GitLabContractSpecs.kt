package com.perf.infrastructure.gitlab

import com.perf.domain.model.SourceSystem
import com.perf.testing.SourceControlContract

class GitLabRestSourceControlContractSpec : SourceControlContract(
    SourceSystem.GitLab,
    { GitLabRestSourceControl(GitLabFixtures.restClient(), { "glpat-recorded" }, "kodeline") },
)

class GitLabCliSourceControlContractSpec : SourceControlContract(
    SourceSystem.GitLab,
    { GitLabCliSourceControl(GitLabFixtures.cliRunner(), "kodeline") },
)
