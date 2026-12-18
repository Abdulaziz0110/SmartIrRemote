package com.smartir.remote.data

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

/**
 * The only JSON configuration of the app: tolerant when reading, compact when writing. Default and
 * null values are left out, because tens of thousands of commands are stored in the database.
 */
@OptIn(ExperimentalSerializationApi::class)
val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
    explicitNulls = false
}
