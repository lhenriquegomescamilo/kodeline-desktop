package io.kodeline.infrastructure.persistence

import arrow.core.Either
import io.kodeline.domain.error.PersistenceError
import io.kodeline.infrastructure.persistence.db.KodelineDatabase

// One private connection: the whole database lives and dies with the driver. For specs.
internal expect fun inMemoryDatabase(): Either<PersistenceError, KodelineDatabase>
