package ru.attendance.tracker.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.attendance.tracker.BuildConfig
import ru.attendance.tracker.api.ApiAttendanceRepository
import ru.attendance.tracker.api.RiskCacheStore

internal data class RepositoryConfig(
    val source: String,
    val apiUrl: String,
) {
    val isApi: Boolean get() = source == "api"
}

internal object RepositorySettings {
    private const val PREFS_NAME = "attendance_settings"
    private const val KEY_SOURCE = "source"
    private const val KEY_API_URL = "api_url"

    fun load(context: Context): RepositoryConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val source = prefs.getString(KEY_SOURCE, BuildConfig.ATTENDANCE_SOURCE)
            ?.takeIf { it == "api" || it == "demo" } ?: BuildConfig.ATTENDANCE_SOURCE
        val apiUrl = prefs.getString(KEY_API_URL, BuildConfig.ATTENDANCE_API_URL)
            ?.takeIf { it.isNotBlank() } ?: BuildConfig.ATTENDANCE_API_URL
        return RepositoryConfig(source, apiUrl)
    }

    fun save(context: Context, config: RepositoryConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SOURCE, config.source)
            .putString(KEY_API_URL, config.apiUrl.trim())
            .apply()
    }
}

private class PrefsRiskCacheStore(private val prefs: SharedPreferences) : RiskCacheStore {
    @Synchronized
    override fun read(groupId: Int): List<Prediction> {
        val raw = prefs.getString("risk_group_$groupId", null) ?: return emptyList()
        return runCatching {
            JSONArray(raw).objects().map(JournalJson::readPrediction)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    override fun write(groupId: Int, predictions: List<Prediction>) {
        val serialized = JSONArray(predictions.map(JournalJson::prediction)).toString()
        prefs.edit().putString("risk_group_$groupId", serialized).apply()
    }
}

internal suspend fun openRepository(
    context: Context,
    config: RepositoryConfig = RepositorySettings.load(context),
): AttendanceRepository = withContext(Dispatchers.IO) {
    if (config.isApi) {
        val cachePrefs = context.getSharedPreferences("attendance_risk_cache", Context.MODE_PRIVATE)
        ApiAttendanceRepository(
            baseUrl = config.apiUrl,
            allowHttp = BuildConfig.ALLOW_HTTP,
            riskCache = PrefsRiskCacheStore(cachePrefs),
        )
    } else {
        val storage = context.getSharedPreferences("attendance_demo", Context.MODE_PRIVATE)
        val initial = storage.getString("journal", null)?.let {
            runCatching { JournalJson.read(JSONObject(it)) }.getOrNull()
        } ?: DemoData.initialJournal()
        LocalAttendanceRepository(initial) { journal ->
            checkJournal(
                storage.edit().putString("journal", JournalJson.write(journal).toString()).commit(),
                "Не удалось сохранить изменения на устройстве",
            )
        }
    }
}
