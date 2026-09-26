package io.kodeline.application.cloud

import io.kodeline.domain.model.IdempotencyKey
import io.kodeline.domain.model.MetricsModule
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

// The contract's JSON. The optional fields default to null and are left out when null, so the
// server receives exactly the schema's fields.
internal val contractJson = Json { encodeDefaults = false }

// FNV-1a over the UTF-8 bytes, 64 bits: enough to tell whether a capture changed since the last
// one. Not a security hash, and it does not need to be.
internal fun fingerprint(text: String): String {
    var hash = FNV_OFFSET
    text.encodeToByteArray().forEach { byte -> hash = (hash xor (byte.toLong() and 0xff)) * FNV_PRIME }
    return hash.toULong().toString(16)
}

private const val FNV_OFFSET = -0x340d631b7bdddcdbL
private const val FNV_PRIME = 0x100000001b3L

// 44 characters; the server accepts 16 to 64.
@OptIn(ExperimentalUuidApi::class)
internal fun newIdempotencyKey(): IdempotencyKey = IdempotencyKey("desktop-${Uuid.random()}")

// Per module, every field of its contract body as a GraphQL selection: what a download asks for,
// so the answer decodes into the same classes a capture is encoded from.
val metricsSelections: Map<MetricsModule, String> = MetricsModule.entries.associateWith { selectionOf(bodySerializer(it).descriptor) }

// A body downloaded from the server, encoded the way this desktop encodes its own captures, so its
// fingerprint compares with theirs. Throws when the body does not fit the contract.
internal fun canonicalBody(module: MetricsModule, raw: String): String {
    @Suppress("UNCHECKED_CAST")
    val serializer = bodySerializer(module) as KSerializer<Any>
    return contractJson.encodeToString(serializer, contractJson.decodeFromString(serializer, raw))
}

private fun bodySerializer(module: MetricsModule): KSerializer<*> = when (module) {
    MetricsModule.Overview -> OverviewMetrics.serializer()
    MetricsModule.Contributions -> ContributionMetrics.serializer()
    MetricsModule.Tickets -> TicketMetrics.serializer()
    MetricsModule.Velocity -> VelocityMetrics.serializer()
    MetricsModule.Reviews -> ReviewMetrics.serializer()
}

private fun selectionOf(descriptor: SerialDescriptor): String = (0 until descriptor.elementsCount).joinToString(" ") { index ->
    val element = descriptor.getElementDescriptor(index).let { if (it.kind == StructureKind.LIST) it.getElementDescriptor(0) else it }
    val name = descriptor.getElementName(index)
    if (element.kind == StructureKind.CLASS) "$name { ${selectionOf(element)} }" else name
}
