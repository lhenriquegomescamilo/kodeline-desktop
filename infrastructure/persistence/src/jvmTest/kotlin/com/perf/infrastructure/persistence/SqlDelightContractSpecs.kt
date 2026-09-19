package com.perf.infrastructure.persistence

import arrow.core.getOrElse
import com.perf.infrastructure.persistence.db.PerfDatabase
import com.perf.testing.ContributionRepositoryContract
import com.perf.testing.DeveloperRepositoryContract
import com.perf.testing.SettingsRepositoryContract
import com.perf.testing.SprintRepositoryContract
import com.perf.testing.SyncLogRepositoryContract
import com.perf.testing.TicketRepositoryContract

private fun freshDatabase(): PerfDatabase = PerfDatabaseFactory.inMemory().getOrElse { error(it.message) }

// The same contracts the in-memory fakes pass, over a fresh SQLite database per scenario.
class SqlDelightContributionRepositorySpec : ContributionRepositoryContract({ SqlDelightContributionRepository(freshDatabase()) })
class SqlDelightTicketRepositorySpec : TicketRepositoryContract({ SqlDelightTicketRepository(freshDatabase()) })
class SqlDelightSprintRepositorySpec : SprintRepositoryContract({ SqlDelightSprintRepository(freshDatabase()) })
class SqlDelightDeveloperRepositorySpec : DeveloperRepositoryContract({ SqlDelightDeveloperRepository(freshDatabase()) })
class SqlDelightSettingsRepositorySpec : SettingsRepositoryContract({ SqlDelightSettingsRepository(freshDatabase()) })
class SqlDelightSyncLogRepositorySpec : SyncLogRepositoryContract({ SqlDelightSyncLogRepository(freshDatabase()) })
