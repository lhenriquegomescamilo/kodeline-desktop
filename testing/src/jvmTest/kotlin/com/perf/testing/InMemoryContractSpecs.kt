package com.perf.testing

import com.perf.domain.port.memory.InMemoryContributionRepository
import com.perf.domain.port.memory.InMemoryDeveloperRepository
import com.perf.domain.port.memory.InMemorySecretStore
import com.perf.domain.port.memory.InMemorySettingsRepository
import com.perf.domain.port.memory.InMemorySprintRepository
import com.perf.domain.port.memory.InMemorySyncLogRepository
import com.perf.domain.port.memory.InMemoryTicketRepository
import com.perf.domain.port.memory.InMemoryVelocityReportRepository

class InMemoryContributionRepositorySpec : ContributionRepositoryContract({ InMemoryContributionRepository() })
class InMemoryTicketRepositorySpec : TicketRepositoryContract({ InMemoryTicketRepository() })
class InMemorySprintRepositorySpec : SprintRepositoryContract({ InMemorySprintRepository() })
class InMemoryDeveloperRepositorySpec : DeveloperRepositoryContract({ InMemoryDeveloperRepository() })
class InMemorySettingsRepositorySpec : SettingsRepositoryContract({ InMemorySettingsRepository() })
class InMemorySyncLogRepositorySpec : SyncLogRepositoryContract({ InMemorySyncLogRepository() })
class InMemoryVelocityReportRepositorySpec : VelocityReportRepositoryContract({ InMemoryVelocityReportRepository() })
class InMemorySecretStoreSpec : SecretStoreContract({ InMemorySecretStore() })
