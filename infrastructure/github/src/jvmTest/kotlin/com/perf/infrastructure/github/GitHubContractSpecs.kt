package com.perf.infrastructure.github

import com.perf.domain.model.SourceSystem
import com.perf.testing.SourceControlContract

class GitHubGraphqlSourceControlContractSpec : SourceControlContract(
    SourceSystem.GitHub,
    { GitHubGraphqlSourceControl(Fixtures.mockHttp(), { "ghp_test" }, "kodeline") },
)

class GitHubCliSourceControlContractSpec : SourceControlContract(
    SourceSystem.GitHub,
    { GitHubCliSourceControl(Fixtures.scriptedGh(), "kodeline") },
)
