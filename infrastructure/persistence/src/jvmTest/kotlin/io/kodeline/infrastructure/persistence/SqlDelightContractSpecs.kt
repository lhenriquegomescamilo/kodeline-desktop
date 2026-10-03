package io.kodeline.infrastructure.persistence

import arrow.core.getOrElse
import io.kodeline.infrastructure.persistence.db.KodelineDatabase
import io.kodeline.testing.CloudAccountRepositoryContract
import io.kodeline.testing.CloudMetricsRepositoryContract
import io.kodeline.testing.ContributionRepositoryContract
import io.kodeline.testing.PendingMetricsRepositoryContract
import io.kodeline.testing.PendingUpdateRepositoryContract
import io.kodeline.testing.DeveloperRepositoryContract
import io.kodeline.testing.SettingsRepositoryContract
import io.kodeline.testing.SprintRepositoryContract
import io.kodeline.testing.SyncLogRepositoryContract
import io.kodeline.testing.TicketRepositoryContract

private fun freshDatabase(): KodelineDatabase = KodelineDatabaseFactory.inMemory().getOrElse { error(it.message) }

// The same contracts the in-memory fakes pass, over a fresh SQLite database per scenario.
class SqlDelightContributionRepositorySpec : ContributionRepositoryContract({ SqlDelightContributionRepository(freshDatabase()) })
class SqlDelightTicketRepositorySpec : TicketRepositoryContract({ SqlDelightTicketRepository(freshDatabase()) })
class SqlDelightSprintRepositorySpec : SprintRepositoryContract({ SqlDelightSprintRepository(freshDatabase()) })
class SqlDelightDeveloperRepositorySpec : DeveloperRepositoryContract({ SqlDelightDeveloperRepository(freshDatabase()) })
class SqlDelightSettingsRepositorySpec : SettingsRepositoryContract({ SqlDelightSettingsRepository(freshDatabase()) })
class SqlDelightSyncLogRepositorySpec : SyncLogRepositoryContract({ SqlDelightSyncLogRepository(freshDatabase()) })
class SqlDelightPendingMetricsRepositorySpec : PendingMetricsRepositoryContract({ SqlDelightPendingMetricsRepository(freshDatabase()) })
class SqlDelightCloudAccountRepositorySpec : CloudAccountRepositoryContract({ SqlDelightCloudAccountRepository(freshDatabase()) })
class SqlDelightCloudMetricsRepositorySpec : CloudMetricsRepositoryContract({ SqlDelightCloudMetricsRepository(freshDatabase()) })
class SqlDelightPendingUpdateRepositorySpec : PendingUpdateRepositoryContract({ SqlDelightPendingUpdateRepository(freshDatabase()) })
