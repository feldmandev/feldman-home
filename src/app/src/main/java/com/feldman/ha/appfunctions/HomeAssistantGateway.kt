package com.feldman.ha.appfunctions

import android.content.Context
import androidx.appfunctions.AppFunctionAppUnknownException
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionNotSupportedException
import com.feldman.ha.api.HomeAssistantApi
import com.feldman.ha.api.getStoredApi
import com.feldman.ha.data.HAEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/**
 * App Control's door to Home Assistant: the app's own signed-in client ([getStoredApi]), with
 * every failure turned into an AppFunction exception whose message never carries the server
 * address or a token.
 */
class HomeAssistantGateway(private val context: Context) {

    private fun api(): HomeAssistantApi = getStoredApi(context)
        ?: throw AppFunctionNotSupportedException(
            "Feldman Home is not signed in to Home Assistant. Open the app and connect a server first."
        )

    suspend fun <T> call(what: String, block: suspend (HomeAssistantApi) -> T): T {
        val api = api()
        return withContext(Dispatchers.IO) {
            try {
                block(api)
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                throw httpFailure(what, e.code(), runCatching { e.response()?.errorBody()?.string() }.getOrNull())
            } catch (e: androidx.appfunctions.AppFunctionException) {
                throw e
            } catch (e: Exception) {
                throw AppFunctionAppUnknownException(
                    "Could not $what: Home Assistant is unreachable (${e.javaClass.simpleName})."
                )
            }
        }
    }

    suspend fun states(): List<HAEntity> = call("read entity states") { it.getStates() }

    suspend fun state(entityId: String): HAEntity = try {
        call("read $entityId") { it.getState(entityId) }
    } catch (e: AppFunctionElementNotFoundException) {
        throw AppFunctionElementNotFoundException("No entity $entityId. Use listEntities to find entity ids.")
    }

    /**
     * Every area with its entities; empty when the server does not allow templates (they need an
     * admin user). Not being signed in still fails, like every other call.
     */
    suspend fun areas(): List<HaArea> {
        api()
        return areasOrEmpty()
    }

    private suspend fun areasOrEmpty(): List<HaArea> = try {
        call("read areas") { api ->
            HaEntityMapper.parseAreas(api.renderTemplate(mapOf("template" to HaEntityMapper.AREAS_TEMPLATE)).string())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    suspend fun callService(domain: String, service: String, body: Map<String, Any>) {
        call("call $domain.$service") { api ->
            val response = api.callService(domain, service, body)
            if (!response.isSuccessful) {
                throw httpFailure(
                    "call $domain.$service",
                    response.code(),
                    runCatching { response.errorBody()?.string() }.getOrNull()
                )
            }
        }
    }

    private fun httpFailure(what: String, code: Int, body: String?): Exception {
        val detail = body?.replace(Regex("\\s+"), " ")?.trim()?.take(300)?.takeIf { it.isNotBlank() }
        val suffix = detail?.let { ": $it" }.orEmpty()
        return when (code) {
            400 -> AppFunctionInvalidArgumentException("Home Assistant rejected the request to $what (400)$suffix")
            401, 403 -> AppFunctionAppUnknownException(
                "Home Assistant refused the request to $what ($code). Sign in again in Feldman Home."
            )
            404 -> AppFunctionElementNotFoundException("Home Assistant has nothing for the request to $what (404)$suffix")
            else -> AppFunctionAppUnknownException("Home Assistant failed to $what ($code)$suffix")
        }
    }
}
