package io.kodeline.testing

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.model.AvailableUpdate
import io.kodeline.domain.model.DesktopPlatform
import io.kodeline.domain.port.ReleasePort
import io.kodeline.domain.port.UpdateAgentPort
import io.kodeline.domain.port.UpdateInstallerPort

// The server's newest release per platform; a download lands in "<directory>/<file name>" unless
// downloadError says otherwise.
class FakeReleases(
    var published: Map<DesktopPlatform, AvailableUpdate> = emptyMap(),
    var downloadError: UpdateError? = null,
) : ReleasePort {
    val downloads = mutableListOf<Pair<AvailableUpdate, String>>()

    override suspend fun latest(platform: DesktopPlatform): Either<UpdateError, AvailableUpdate?> = published[platform].right()

    override suspend fun download(update: AvailableUpdate, directory: String): Either<UpdateError, String> {
        downloads += update to directory
        return downloadError?.left() ?: "$directory/${update.fileName}".right()
    }
}

class FakeUpdateInstaller(var error: UpdateError? = null) : UpdateInstallerPort {
    val installed = mutableListOf<String>()

    override suspend fun install(installer: String): Either<UpdateError, Unit> = error?.left() ?: run { installed += installer; Unit.right() }
}

class FakeUpdateAgent : UpdateAgentPort {
    val registered = mutableListOf<String>()

    override suspend fun register(executable: String): Either<UpdateError, Unit> { registered += executable; return Unit.right() }
}
