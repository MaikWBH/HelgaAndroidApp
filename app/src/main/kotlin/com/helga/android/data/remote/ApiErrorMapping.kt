package com.helga.android.data.remote

import org.json.JSONObject
import retrofit2.HttpException

/** Extrahiert das `detail`-Feld aus einer FastAPI-Fehlerantwort, z. B. `{"detail": "..."}`. */
fun extractErrorDetail(body: String): String? = try {
    JSONObject(body).optString("detail").ifBlank { null }
} catch (_: Exception) {
    null
}

/** `detail` aus einer FastAPI-Fehlerantwort, sonst `null`. */
fun httpErrorDetail(e: HttpException): String? = try {
    e.response()?.errorBody()?.string()?.let(::extractErrorDetail)
} catch (_: Exception) {
    null
}
