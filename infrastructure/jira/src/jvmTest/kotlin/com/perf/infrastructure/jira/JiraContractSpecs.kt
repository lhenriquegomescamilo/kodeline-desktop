package com.perf.infrastructure.jira

import com.perf.testing.IssueTrackerContract

class JiraRestIssueTrackerContractSpec : IssueTrackerContract({
    JiraRestIssueTracker(mockJiraHttp(), { "luis@example.com:token" }, "https://kodeline.atlassian.net/")
})

class JiraCliIssueTrackerContractSpec : IssueTrackerContract({ JiraCliIssueTracker(scriptedJiraCli()) })
