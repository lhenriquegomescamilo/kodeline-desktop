package io.kodeline.infrastructure.github

import io.kodeline.domain.model.SourceSystem
import io.kodeline.testing.SourceControlContract

class GitHubGraphqlSourceControlContractSpec : SourceControlContract(
    SourceSystem.GitHub,
    { GitHubGraphqlSourceControl(Fixtures.mockHttp(), { "ghp_test" }, "kodeline") },
)

class GitHubCliSourceControlContractSpec : SourceControlContract(
    SourceSystem.GitHub,
    { GitHubCliSourceControl(Fixtures.scriptedGh(), "kodeline") },
)
