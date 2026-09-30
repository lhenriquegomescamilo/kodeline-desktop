package io.kodeline.app

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

class GitLabHostSpec : BehaviorSpec({
    Given("the GitLab instance in the settings") {
        Then("glab gets its host: gitlab.com when empty, without scheme, path or trailing slash") {
            gitLabHost("") shouldBe "gitlab.com"
            gitLabHost("https://gitlab.example.com/") shouldBe "gitlab.example.com"
            gitLabHost("https://gitlab.example.com:8443/group") shouldBe "gitlab.example.com:8443"
        }
    }
})
