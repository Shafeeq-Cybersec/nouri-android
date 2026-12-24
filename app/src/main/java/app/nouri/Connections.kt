package app.nouri

import org.json.JSONArray
import org.json.JSONObject

internal enum class ModelUse(val title: String, val off: String) {
    Coach("Coach", "Offline coach"),
    Scan("Food scanning", "No provider"),
}

internal val ModelSession.supportsScans: Boolean
    get() = !provider.textOnly(model)

// A provider owns one credential and its exact endpoint. Unassigned uses stay off, even
// when another provider is available. ModelSession deliberately has identity equality.
internal data class Connections(
    val sessions: Map<Provider, ModelSession> = emptyMap(),
    val coach: Provider? = null,
    val scan: Provider? = null,
) {
    init {
        require(sessions.all { (provider, session) -> session.provider == provider })
        require(coach == null || coach in sessions)
        require(scan == null || sessions[scan]?.supportsScans == true)
    }

    operator fun get(use: ModelUse): ModelSession? =
        sessions[if (use == ModelUse.Coach) coach else scan]

    fun assign(use: ModelUse, provider: Provider?): Connections =
        when (use) {
            ModelUse.Coach -> copy(coach = provider)
            ModelUse.Scan -> copy(scan = provider)
        }

    fun without(provider: Provider): Connections =
        Connections(
            sessions - provider,
            coach?.takeUnless { it == provider },
            scan?.takeUnless { it == provider },
        )

    fun with(session: ModelSession, forCoach: Boolean, forScan: Boolean): Connections {
        val rest = without(session.provider)
        return Connections(
            rest.sessions + (session.provider to session),
            if (forCoach) session.provider else rest.coach,
            if (forScan) session.provider else rest.scan,
        )
    }

    // Only called inside ConnectionVault, immediately before encryption.
    fun encode(): ByteArray {
        val records = JSONArray()
        sessions.values.forEach {
            records.put(
                JSONObject()
                    .put("provider", it.provider.name)
                    .put("endpoint", it.endpoint)
                    .put("model", it.model)
                    .apply {
                        if (it.provider == Provider.Gemini && it.model !in GeminiModels.presets)
                            put("customModel", true)
                    }
                    .put("token", it.token)
            )
        }
        return JSONObject()
            .put("version", 2)
            .put("connections", records)
            .put("coach", coach?.name.orEmpty())
            .put("scan", scan?.name.orEmpty())
            .toString()
            .toByteArray()
    }

    companion object {
        private fun readSession(obj: JSONObject): ModelSession {
            val provider = Provider.valueOf(obj.getString("provider"))
            val endpoint = obj.getString("endpoint")
            val model = obj.getString("model")
            // Earlier releases saved the selected model separately from the profile hint.
            // Never change a custom endpoint or a deliberately entered model on reload.
            val selected = if (provider == Provider.Gemini && endpoint == provider.endpoint &&
                !obj.optBoolean("customModel")) GeminiModels.restore(model) else model
            return ModelSession(provider, endpoint, selected, obj.getString("token"))
        }

        fun decode(bytes: ByteArray): Connections {
            val obj = JSONObject(bytes.toString(Charsets.UTF_8))
            if (!obj.has("version")) {
                // 0.18 stored one authenticated connection shared by both features.
                val session = readSession(obj)
                return Connections().with(session, true, session.supportsScans)
            }
            require(obj.getInt("version") == 2)
            val records = obj.getJSONArray("connections")
            require(records.length() in 1..Provider.entries.size)
            val sessions =
                (0 until records.length())
                    .map { readSession(records.getJSONObject(it)) }
                    .associateBy { it.provider }
            require(sessions.size == records.length())
            fun choice(name: String) =
                obj.getString(name).takeIf { it.isNotEmpty() }?.let { Provider.valueOf(it) }
            return Connections(sessions, choice("coach"), choice("scan"))
        }
    }
}
