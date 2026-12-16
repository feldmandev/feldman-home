package com.feldman.ha.widgets

import android.content.Context
import android.util.Log
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import androidx.core.content.edit
import com.feldman.ha.api.getStoredApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/** One service call a widget tap asked for. */
data class WidgetActionRequest(
    val widgetKey: String,
    val appWidgetId: Int?,
    val rowId: String,
    val domain: String,
    val service: String,
    val body: Map<String, Any>,
    val rollbackInt: Int? = null,
    val rollbackString: String? = null
)

/**
 * Sends widget actions.
 *
 * A tap used to start a foreground service, which then waited for a WorkManager job as a
 * backup. Android 12+ refuses to start foreground services from the background on many
 * devices (LineageOS and Samsung among them), and the backup only ran 15 s later, so taps
 * appeared to do nothing. Now the tap's own broadcast sends the call: Glance runs the
 * callback in `goAsync`, which gives ample time for one request. WorkManager is only used
 * to retry when the network is down.
 */
object WidgetActions {
    private const val TAG = "WidgetActions"
    internal const val PREFS_NAME = "widget_action_queue"

    /** Taps on the same row within this window coalesce into one call. */
    private const val SETTLE_MS = 300L
    private const val SEND_TIMEOUT_MS = 8_000L

    /** After a call lands, check the real state at these points (ms). */
    private const val CONFIRM_SYNC_DELAY_MS = 1_200L
    private const val VERIFY_DELAY_SECONDS = 10L

    suspend fun dispatch(context: Context, glanceId: GlanceId, request: WidgetActionRequest) {
        val appCtx = context.applicationContext
        val queueName = queueName(request)
        val payload = toJson(request)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit(commit = true) {
            putString(queueName, payload)
        }

        delay(SETTLE_MS)
        if (readQueued(appCtx, queueName) != payload) {
            // A later tap on the same row replaced this one; that tap sends the final value.
            return
        }

        when (send(appCtx, request)) {
            SendResult.SENT -> {
                clearIfUnchanged(appCtx, queueName, payload)
                afterSent(appCtx, glanceId, request)
            }
            SendResult.RETRY -> scheduleRetry(appCtx, queueName)
            SendResult.FAILED -> clearIfUnchanged(appCtx, queueName, payload)
        }
    }

    enum class SendResult { SENT, RETRY, FAILED }

    suspend fun send(appCtx: Context, request: WidgetActionRequest): SendResult {
        WidgetSyncLogger.log(appCtx, "Action: ${request.domain}.${request.service} for ${request.widgetKey}/${request.rowId}")
        return try {
            val api = getStoredApi(appCtx) ?: throw IllegalStateException("Not signed in to Home Assistant")
            val response = withTimeout(SEND_TIMEOUT_MS) {
                api.callService(request.domain, request.service, request.body)
            }
            if (!response.isSuccessful) {
                val detail = runCatching { response.errorBody()?.string() }.getOrNull()
                    ?.let { extractMessage(it) }
                throw HomeAssistantRejected(response.code(), detail ?: response.message())
            }
            WidgetNetworkGate.reportSuccess()
            SendResult.SENT
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException && retrySafe(request, e)) {
                Log.w(TAG, "Action timed out; retrying when the network allows")
                SendResult.RETRY
            } else if (e is TimeoutCancellationException) {
                fail(appCtx, request, "Home Assistant didn't answer")
                SendResult.FAILED
            } else {
                throw e
            }
        } catch (e: Exception) {
            WidgetNetworkGate.reportFailure(appCtx, e, "widget action ${request.widgetKey}")
            if (WidgetNetworkGate.isNetworkFailure(e) && retrySafe(request, e)) {
                Log.w(TAG, "Action network failure; will retry", e)
                showMessage(appCtx, request, "Waiting for connection")
                SendResult.RETRY
            } else {
                Log.e(TAG, "Action failed", e)
                val message = when (e) {
                    is HomeAssistantRejected -> e.userMessage
                    is IllegalStateException -> e.message ?: "Not signed in"
                    else -> "Couldn't reach Home Assistant"
                }
                fail(appCtx, request, message)
                SendResult.FAILED
            }
        }
    }

    /**
     * A call that may have reached the server is only repeated when repeating is harmless.
     * Setting a value twice is fine; toggling twice undoes the tap.
     */
    private fun retrySafe(request: WidgetActionRequest, error: Throwable): Boolean {
        val neverSent = generateSequence(error) { it.cause }.any {
            it is UnknownHostException || it is ConnectException || it is NoRouteToHostException
        }
        return neverSent || !request.service.contains("toggle")
    }

    private suspend fun afterSent(appCtx: Context, glanceId: GlanceId, request: WidgetActionRequest) {
        // Show what Home Assistant actually did, not only what was tapped. The first check
        // catches fast devices; the delayed one settles transitional states such as
        // "unlocking" once the optimistic window has passed.
        delay(CONFIRM_SYNC_DELAY_MS)
        runCatching {
            syncWidgetStateFromApi(
                appCtx, request.widgetKey, glanceId,
                force = true, respectBackgroundRestriction = false, timeoutMillis = 5_000L
            )
            FactoryGlanceAppWidget(request.widgetKey).update(appCtx, glanceId)
        }
        WidgetVerifyWorker.schedule(appCtx, request.widgetKey, request.appWidgetId, VERIFY_DELAY_SECONDS)
    }

    private suspend fun fail(appCtx: Context, request: WidgetActionRequest, message: String) {
        val appWidgetId = request.appWidgetId ?: return
        val glanceId = runCatching { GlanceAppWidgetManager(appCtx).getGlanceIdBy(appWidgetId) }.getOrNull() ?: return
        val isCounter = WidgetRegistry.spec(request.widgetKey)?.rows
            ?.firstOrNull { it.id == request.rowId } is CounterRowSpec
        updateAppWidgetState(appCtx, CachedPreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply {
                remove(FACT_OPTIMISTIC_ROW)
                remove(FACT_OPTIMISTIC_INT)
                remove(FACT_OPTIMISTIC_STRING)
                remove(FACT_OPTIMISTIC_ROLLBACK_INT)
                remove(FACT_OPTIMISTIC_ROLLBACK_STRING)
                remove(FACT_OPTIMISTIC_AT)
                request.rollbackInt?.let { this[rowKey(request.rowId)] = it }
                request.rollbackString?.let {
                    if (isCounter) this[counterValueKey(request.rowId)] = it
                    else this[rowStringKey(request.rowId)] = it
                }
                this[FACT_ERROR] = message
            }
        }
        FactoryGlanceAppWidget(request.widgetKey).update(appCtx, glanceId)
    }

    private suspend fun showMessage(appCtx: Context, request: WidgetActionRequest, message: String) {
        val appWidgetId = request.appWidgetId ?: return
        val glanceId = runCatching { GlanceAppWidgetManager(appCtx).getGlanceIdBy(appWidgetId) }.getOrNull() ?: return
        setWidgetActionMessage(appCtx, request.widgetKey, glanceId, message)
    }

    suspend fun setWidgetActionMessage(context: Context, widgetKey: String, glanceId: GlanceId, message: String) {
        updateAppWidgetState(context.applicationContext, CachedPreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply { this[FACT_ERROR] = message }
        }
        FactoryGlanceAppWidget(widgetKey).update(context.applicationContext, glanceId)
    }

    private fun scheduleRetry(appCtx: Context, queueName: String) {
        val request = OneTimeWorkRequestBuilder<WidgetActionRetryWorker>()
            .setInputData(workDataOf(WidgetActionRetryWorker.KEY_QUEUE_NAME to queueName))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 5, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appCtx).enqueueUniqueWork(queueName, ExistingWorkPolicy.REPLACE, request)
    }

    private fun queueName(request: WidgetActionRequest): String {
        val suffix = request.rowId.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        return "WidgetAction_${request.appWidgetId ?: request.widgetKey}_$suffix"
    }

    internal fun readQueued(appCtx: Context, queueName: String): String? =
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(queueName, null)

    internal fun clearIfUnchanged(appCtx: Context, queueName: String, payload: String) {
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString(queueName, null) == payload) prefs.edit { remove(queueName) }
    }

    internal fun toJson(request: WidgetActionRequest): String = JSONObject().apply {
        put("widget_key", request.widgetKey)
        put("app_widget_id", request.appWidgetId ?: -1)
        put("row_id", request.rowId)
        put("domain", request.domain)
        put("service", request.service)
        put("body", JSONObject().apply { request.body.forEach { (k, v) -> put(k, v) } }.toString())
        request.rollbackInt?.let { put("rollback_int", it) }
        request.rollbackString?.let { put("rollback_string", it) }
    }.toString()

    internal fun fromJson(raw: String): WidgetActionRequest? = runCatching {
        val json = JSONObject(raw)
        val bodyJson = JSONObject(json.optString("body").ifBlank { "{}" })
        val body = buildMap<String, Any> {
            bodyJson.keys().forEach { key ->
                val value = bodyJson.get(key)
                if (value != JSONObject.NULL) put(key, value)
            }
        }
        WidgetActionRequest(
            widgetKey = json.getString("widget_key"),
            appWidgetId = json.optInt("app_widget_id", -1).takeIf { it > 0 },
            rowId = json.optString("row_id", "unknown"),
            domain = json.getString("domain"),
            service = json.getString("service"),
            body = body,
            rollbackInt = if (json.has("rollback_int")) json.optInt("rollback_int") else null,
            rollbackString = json.optString("rollback_string").takeIf { it.isNotBlank() }
        )
    }.getOrNull()

    /** Home Assistant explains a rejected call in `{"message": "..."}`; show that, briefly. */
    private fun extractMessage(body: String): String? =
        runCatching { JSONObject(body).optString("message") }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: body.takeIf { it.isNotBlank() && it.length < 120 }
}

class HomeAssistantRejected(val code: Int, detail: String?) : IOException("HTTP $code ${detail.orEmpty()}") {
    val userMessage: String = when (code) {
        401, 403 -> "Sign in again in the app"
        404 -> "Not found in Home Assistant"
        else -> detail?.take(80)?.let { "Rejected: $it" } ?: "Rejected by Home Assistant"
    }
}

/** Sends a queued widget action once the network is back. */
class WidgetActionRetryWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        val appCtx = applicationContext
        val queueName = inputData.getString(KEY_QUEUE_NAME) ?: return Result.success()
        val raw = WidgetActions.readQueued(appCtx, queueName) ?: return Result.success()
        val request = WidgetActions.fromJson(raw) ?: run {
            WidgetActions.clearIfUnchanged(appCtx, queueName, raw)
            return Result.success()
        }
        if (runAttemptCount >= MAX_ATTEMPTS) {
            WidgetActions.clearIfUnchanged(appCtx, queueName, raw)
            return Result.failure()
        }
        return when (WidgetActions.send(appCtx, request)) {
            WidgetActions.SendResult.SENT -> {
                WidgetActions.clearIfUnchanged(appCtx, queueName, raw)
                request.appWidgetId?.let { id ->
                    runCatching { GlanceAppWidgetManager(appCtx).getGlanceIdBy(id) }.getOrNull()?.let { glanceId ->
                        updateAppWidgetState(appCtx, CachedPreferencesGlanceStateDefinition, glanceId) { prefs ->
                            prefs.toMutablePreferences().apply { remove(FACT_ERROR) }
                        }
                    }
                }
                WidgetVerifyWorker.schedule(appCtx, request.widgetKey, request.appWidgetId, 2L)
                Result.success()
            }
            WidgetActions.SendResult.RETRY -> Result.retry()
            WidgetActions.SendResult.FAILED -> Result.success()
        }
    }

    companion object {
        const val KEY_QUEUE_NAME = "queue_name"
        private const val MAX_ATTEMPTS = 6
    }
}

/** Pulls a widget's real state a little after an action, so transitional states settle. */
class WidgetVerifyWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        val widgetKey = inputData.getString(KEY_WIDGET_KEY) ?: return Result.success()
        val appWidgetId = inputData.getInt(KEY_APP_WIDGET_ID, -1).takeIf { it > 0 }
        updateFactoryWidgets(applicationContext, widgetKey, appWidgetId, refreshFromApi = true)
        return Result.success()
    }

    companion object {
        private const val KEY_WIDGET_KEY = "widget_key"
        private const val KEY_APP_WIDGET_ID = "app_widget_id"

        fun schedule(context: Context, widgetKey: String, appWidgetId: Int?, delaySeconds: Long) {
            val request = OneTimeWorkRequestBuilder<WidgetVerifyWorker>()
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf(KEY_WIDGET_KEY to widgetKey, KEY_APP_WIDGET_ID to (appWidgetId ?: -1)))
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "WidgetVerify_${appWidgetId ?: widgetKey}",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
