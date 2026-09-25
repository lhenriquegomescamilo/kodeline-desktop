package io.kodeline.application.cloud

import io.kodeline.domain.model.CloudSettings
import io.kodeline.domain.model.KodelineServer
import io.kodeline.domain.port.SettingsRepository

// Where the Kodeline server is. A production build compiles it in (`fixed`): nothing in the
// settings moves it and Ajustes does not offer the field. Any other build lets Ajustes change it,
// always within KodelineServer.
class CloudServer(private val fixed: KodelineServer?, private val settingsRepository: SettingsRepository) {
    val editable: Boolean get() = fixed == null

    // The address every call goes to. What the settings hold is checked again by the adapter, so an
    // address stored by an older build that is not a Kodeline server is refused there.
    suspend fun url(): String = fixed?.url ?: settingsRepository.load().getOrNull()?.cloud?.apiUrl ?: CloudSettings.DEFAULT_API_URL
}
