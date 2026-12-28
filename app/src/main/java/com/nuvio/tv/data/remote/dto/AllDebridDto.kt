package com.nuvio.tv.data.remote.dto

import com.squareup.moshi.Json
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonClass
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

@JsonClass(generateAdapter = true)
data class AllDebridEnvelopeDto<T>(
    @Json(name = "status") val status: String? = null,
    @Json(name = "data") val data: T? = null,
    @Json(name = "error") val error: AllDebridErrorDto? = null
)

@JsonClass(generateAdapter = true)
data class AllDebridErrorDto(
    @Json(name = "code") val code: String? = null,
    @Json(name = "message") val message: String? = null
)

@JsonClass(generateAdapter = true)
data class AllDebridPinDto(
    @Json(name = "pin") val pin: String? = null,
    @Json(name = "check") val check: String? = null,
    @Json(name = "expires_in") val expiresIn: Int? = null,
    @Json(name = "user_url") val userUrl: String? = null,
    @Json(name = "base_url") val baseUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class AllDebridPinCheckDto(
    @Json(name = "activated") val activated: Boolean? = null,
    @Json(name = "apikey") val apiKey: String? = null
)

/** Read by [AllDebridMagnetsAdapter]. */
data class AllDebridMagnetsDto(val magnets: List<AllDebridMagnetDto>? = null)

/** AllDebrid sends "magnets" as a list, but for some accounts as an object: magnets under keys, or one magnet by itself. */
private class AllDebridMagnetsAdapter(private val magnet: JsonAdapter<AllDebridMagnetDto>) : JsonAdapter<AllDebridMagnetsDto>() {
    override fun fromJson(reader: JsonReader): AllDebridMagnetsDto? {
        val data = reader.readJsonValue() as? Map<*, *> ?: return null
        val magnets = when (val sent = data["magnets"]) {
            is List<*> -> sent
            is Map<*, *> -> if ("id" in sent) listOf(sent) else sent.values.filterIsInstance<Map<*, *>>()
            else -> return AllDebridMagnetsDto()
        }
        return AllDebridMagnetsDto(magnets.mapNotNull(magnet::fromJsonValue))
    }

    override fun toJson(writer: JsonWriter, value: AllDebridMagnetsDto?) = throw UnsupportedOperationException("Only read")
}

/** A reader for every shape of AllDebrid's magnets. Built anew: added to this Moshi, its general Kotlin rule would come first and win. */
internal fun Moshi.withAllDebridMagnets(): Moshi = Moshi.Builder()
    .add(AllDebridMagnetsDto::class.java, AllDebridMagnetsAdapter(adapter(AllDebridMagnetDto::class.java)))
    .add(KotlinJsonAdapterFactory())
    .build()

@JsonClass(generateAdapter = true)
data class AllDebridMagnetDto(
    /** A number in one answer, text in the other. */
    @Json(name = "id") val id: Any? = null,
    @Json(name = "filename") val filename: String? = null,
    @Json(name = "size") val size: Long? = null,
    @Json(name = "statusCode") val statusCode: Int? = null,
    @Json(name = "files") val files: List<AllDebridFileDto>? = null
)

/** A file (name, size, link) or a folder (name, entries). */
@JsonClass(generateAdapter = true)
data class AllDebridFileDto(
    @Json(name = "n") val name: String? = null,
    @Json(name = "s") val size: Long? = null,
    @Json(name = "l") val link: String? = null,
    @Json(name = "e") val entries: List<AllDebridFileDto>? = null
)

@JsonClass(generateAdapter = true)
data class AllDebridLinksDto(
    @Json(name = "links") val links: List<AllDebridSavedLinkDto>? = null
)

@JsonClass(generateAdapter = true)
data class AllDebridSavedLinkDto(
    @Json(name = "link") val link: String? = null,
    @Json(name = "filename") val filename: String? = null,
    @Json(name = "size") val size: Long? = null
)

@JsonClass(generateAdapter = true)
data class AllDebridUnlockDto(
    @Json(name = "link") val link: String? = null,
    @Json(name = "filename") val filename: String? = null,
    @Json(name = "filesize") val filesize: Long? = null,
    /** Set when the link still has to be made: ask link/delayed for it. */
    @Json(name = "delayed") val delayed: Any? = null
)

@JsonClass(generateAdapter = true)
data class AllDebridDelayedDto(
    /** 1 still being made, 2 ready, 3 failed. */
    @Json(name = "status") val status: Int? = null,
    @Json(name = "link") val link: String? = null
)
