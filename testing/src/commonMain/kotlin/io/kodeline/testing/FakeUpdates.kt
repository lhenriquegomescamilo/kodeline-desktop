package io.kodeline.testing

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import io.kodeline.domain.dsl.downloadLink
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.model.AvailableUpdate
import io.kodeline.domain.model.DesktopPlatform
import io.kodeline.domain.model.DownloadLink
import io.kodeline.domain.port.ReleasePort
import io.kodeline.domain.port.UpdateAgentPort
import io.kodeline.domain.port.UpdateInstallerPort

// The server's newest release per platform. A signed link goes to an approved account only, and a
// download lands in "<directory>/<file name>" unless downloadError says otherwise.
class FakeReleases(
    var published: Map<DesktopPlatform, AvailableUpdate> = emptyMap(),
    var approved: Boolean = true,
    var downloadError: UpdateError? = null,
) : ReleasePort {
    // The access token of each link asked for.
    val links = mutableListOf<String>()
    val downloads = mutableListOf<Pair<AvailableUpdate, String>>()

    override suspend fun latest(platform: DesktopPlatform): Either<UpdateError, AvailableUpdate?> = published[platform].right()

    override suspend fun link(platform: DesktopPlatform, accessToken: String): Either<CloudError, DownloadLink?> {
        links += accessToken
        if (!approved) return CloudError.Rejected(ReleasePort.NOT_ALLOWED, "the beta request is not approved").left()
        return published[platform]?.let { downloadLink(it) }.right()
    }

    override suspend fun download(update: AvailableUpdate, link: DownloadLink, directory: String): Either<UpdateError, String> {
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
