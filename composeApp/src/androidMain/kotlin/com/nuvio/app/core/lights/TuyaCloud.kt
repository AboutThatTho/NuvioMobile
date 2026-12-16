package com.nuvio.app.core.lights

import android.util.Log
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private const val TAG = "NuvioLights"

/**
 * The user's own Tuya developer project (Access ID + Secret, with their Smart Life account linked
 * to it): used once to list their lights and each light's local key, so Nuvio can then talk to the
 * lights directly over the home Wi-Fi. Nothing goes through Tuya's cloud while lights follow the picture.
 */
internal object TuyaCloud {
    enum class Region(val label: String, val host: String) {
        WesternAmerica("Western America", "openapi.tuyaus.com"),
        EasternAmerica("Eastern America", "openapi-ueaz.tuyaus.com"),
        CentralEurope("Central Europe", "openapi.tuyaeu.com"),
        WesternEurope("Western Europe", "openapi-weaz.tuyaeu.com"),
        India("India", "openapi.tuyain.com"),
        China("China", "openapi.tuyacn.com"),
    }

    data class Device(
        val id: String,
        val name: String,
        val localKey: String,
        val category: String,
        val product: String,
        /** Data point numbers by function code (switch_led, work_mode, bright_value_v2, colour_data_v2, control_data…). */
        val dps: Map<String, Int>,
    )

    class CloudError(message: String) : IOException(message)

    private const val EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

    fun devices(region: Region, accessId: String, secret: String): List<Device> {
        val token = call(region, accessId, secret, null, "/v1.0/token?grant_type=1").getJSONObject("result").getString("access_token")
        val raw = mutableListOf<JSONObject>()
        // Devices of the linked Smart Life account, a page at a time.
        try {
            var lastRow = ""
            var pages = 0
            while (pages++ < 20) {
                val path = if (lastRow.isBlank()) "/v1.0/iot-01/associated-users/devices?size=50"
                else "/v1.0/iot-01/associated-users/devices?last_row_key=$lastRow&size=50"
                val result = call(region, accessId, secret, token, path).getJSONObject("result")
                val list = result.optJSONArray("devices")
                for (i in 0 until (list?.length() ?: 0)) raw += list!!.getJSONObject(i)
                lastRow = result.optString("last_row_key")
                if (!result.optBoolean("has_more") || lastRow.isBlank()) break
            }
        } catch (error: CloudError) {
            Log.i(TAG, "Tuya: associated-users list failed (${error.message}); trying the project's device list")
            val result = call(region, accessId, secret, token, "/v2.0/cloud/thing/device?page_size=20").opt("result")
            val list = (result as? org.json.JSONArray) ?: (result as? JSONObject)?.optJSONArray("list")
            for (i in 0 until (list?.length() ?: 0)) raw += list!!.getJSONObject(i)
        }
        return raw.distinctBy { it.optString("id") }.mapNotNull { device ->
            val id = device.optString("id").ifBlank { return@mapNotNull null }
            var key = device.optString("local_key")
            if (key.isBlank()) {
                key = runCatching { call(region, accessId, secret, token, "/v1.0/devices/$id").getJSONObject("result").optString("local_key") }.getOrDefault("")
            }
            if (key.isBlank()) return@mapNotNull null
            val dps = runCatching {
                val spec = call(region, accessId, secret, token, "/v1.1/devices/$id/specifications").getJSONObject("result")
                val map = mutableMapOf<String, Int>()
                for (field in listOf("functions", "status")) {
                    val array = spec.optJSONArray(field) ?: continue
                    for (i in 0 until array.length()) {
                        val item = array.getJSONObject(i)
                        val dp = item.optInt("dp_id", -1)
                        if (dp > 0) map[item.optString("code")] = dp
                    }
                }
                map
            }.getOrDefault(emptyMap())
            Device(
                id = id,
                name = device.optString("name").ifBlank { device.optString("product_name", id) },
                localKey = key,
                category = device.optString("category"),
                product = device.optString("product_name"),
                dps = dps,
            )
        }.also { Log.i(TAG, "Tuya: ${it.size} devices with keys") }
    }

    private fun call(region: Region, accessId: String, secret: String, token: String?, pathAndQuery: String): JSONObject {
        val t = System.currentTimeMillis().toString()
        val nonce = UUID.randomUUID().toString()
        val stringToSign = "GET\n$EMPTY_SHA256\n\n${canonical(pathAndQuery)}"
        val sign = hmac(secret, accessId + (token ?: "") + t + nonce + stringToSign)
        val connection = URL("https://${region.host}$pathAndQuery").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("client_id", accessId)
            connection.setRequestProperty("sign", sign)
            connection.setRequestProperty("t", t)
            connection.setRequestProperty("nonce", nonce)
            connection.setRequestProperty("sign_method", "HMAC-SHA256")
            if (token != null) connection.setRequestProperty("access_token", token)
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.readText().orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse { throw CloudError("Tuya answered HTTP $code") }
            if (!json.optBoolean("success")) {
                val message = json.optString("msg").ifBlank { "error ${json.optInt("code")}" }
                throw CloudError("${json.optInt("code")}: $message")
            }
            return json
        } finally {
            connection.disconnect()
        }
    }

    /** The path with its query parameters sorted, as Tuya signs it. */
    private fun canonical(pathAndQuery: String): String {
        val path = pathAndQuery.substringBefore('?')
        val query = pathAndQuery.substringAfter('?', "")
        if (query.isBlank()) return path
        return path + "?" + query.split('&').filter { it.isNotBlank() }.sortedBy { it.substringBefore('=') }.joinToString("&")
    }

    private fun hmac(secret: String, text: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(), "HmacSHA256"))
        return mac.doFinal(text.toByteArray()).joinToString("") { "%02X".format(it) }
    }

    @Suppress("unused")
    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
