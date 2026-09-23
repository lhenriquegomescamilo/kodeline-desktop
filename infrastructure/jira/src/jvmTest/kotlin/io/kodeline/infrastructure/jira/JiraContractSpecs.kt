package io.kodeline.infrastructure.jira

import io.kodeline.testing.IssueTrackerContract

class JiraRestIssueTrackerContractSpec : IssueTrackerContract({
    JiraRestIssueTracker(mockJiraHttp(), { "luis@example.com:token" }, "https://kodeline.atlassian.net/")
})

class JiraCliIssueTrackerContractSpec : IssueTrackerContract({ JiraCliIssueTracker(scriptedJiraCli()) })
