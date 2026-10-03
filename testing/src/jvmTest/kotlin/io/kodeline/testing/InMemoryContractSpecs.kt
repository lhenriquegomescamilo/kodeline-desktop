package io.kodeline.testing

import io.kodeline.domain.port.memory.InMemoryCloudAccountRepository
import io.kodeline.domain.port.memory.InMemoryCloudMetricsRepository
import io.kodeline.domain.port.memory.InMemoryContributionRepository
import io.kodeline.domain.port.memory.InMemoryPendingMetricsRepository
import io.kodeline.domain.port.memory.InMemoryPendingUpdateRepository
import io.kodeline.domain.port.memory.InMemoryDeveloperRepository
import io.kodeline.domain.port.memory.InMemorySecretStore
import io.kodeline.domain.port.memory.InMemorySettingsRepository
import io.kodeline.domain.port.memory.InMemorySprintRepository
import io.kodeline.domain.port.memory.InMemorySyncLogRepository
import io.kodeline.domain.port.memory.InMemoryTicketRepository
import io.kodeline.domain.port.memory.InMemoryVelocityReportRepository

class InMemoryContributionRepositorySpec : ContributionRepositoryContract({ InMemoryContributionRepository() })
class InMemoryTicketRepositorySpec : TicketRepositoryContract({ InMemoryTicketRepository() })
class InMemorySprintRepositorySpec : SprintRepositoryContract({ InMemorySprintRepository() })
class InMemoryDeveloperRepositorySpec : DeveloperRepositoryContract({ InMemoryDeveloperRepository() })
class InMemorySettingsRepositorySpec : SettingsRepositoryContract({ InMemorySettingsRepository() })
class InMemorySyncLogRepositorySpec : SyncLogRepositoryContract({ InMemorySyncLogRepository() })
class InMemoryVelocityReportRepositorySpec : VelocityReportRepositoryContract({ InMemoryVelocityReportRepository() })
class InMemorySecretStoreSpec : SecretStoreContract({ InMemorySecretStore() })
class InMemoryPendingMetricsRepositorySpec : PendingMetricsRepositoryContract({ InMemoryPendingMetricsRepository() })
class InMemoryCloudAccountRepositorySpec : CloudAccountRepositoryContract({ InMemoryCloudAccountRepository() })
class InMemoryCloudMetricsRepositorySpec : CloudMetricsRepositoryContract({ InMemoryCloudMetricsRepository() })
class InMemoryPendingUpdateRepositorySpec : PendingUpdateRepositoryContract({ InMemoryPendingUpdateRepository() })
