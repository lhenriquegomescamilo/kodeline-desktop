package io.kodeline.application.cloud

import io.kodeline.domain.model.IdempotencyKey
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
