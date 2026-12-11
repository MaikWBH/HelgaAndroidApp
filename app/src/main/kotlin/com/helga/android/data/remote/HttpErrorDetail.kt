package com.helga.android.data.remote

import org.json.JSONObject
import retrofit2.HttpException

/** `detail` aus einer FastAPI-Fehlerantwort (`{"detail": "..."}`), sonst `null`. */
fun httpErrorDetail(e: HttpException): String? = try {
    e.response()?.errorBody()?.string()?.let { JSONObject(it).optString("detail").ifBlank { null } }
} catch (_: Exception) {
    null
}
