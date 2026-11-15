import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory

object ApiClient {
    private val logger = LoggerFactory.getLogger(ApiClient::class.java)
    private val backendUrl = System.getenv("BACKEND_URL") ?: "http://localhost:8080"
    private val apiKey = System.getenv("VAKHTANGOV_API_KEY") ?: "vakhtangov-secret"
    private const val theatreSlug = "vakhtangov"

    val http = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
    }

    suspend fun getPerformances(telegramId: Long? = null): List<PerformanceDto> {
        val startedAt = System.nanoTime()
        logger.info("GET performances started: theatre=$theatreSlug, hasTelegramId=${telegramId != null}")
        var responseHeadersReceived = false

        return try {
            http.prepareGet("$backendUrl/api/theatres/$theatreSlug/performances") {
                bearerAuth(apiKey)
                header(HttpHeaders.Connection, "close")
                if (telegramId != null) parameter("telegramId", telegramId)
            }.execute { response ->
                responseHeadersReceived = true
                val headersReceivedAt = System.nanoTime()
                val contentLength = response.headers[HttpHeaders.ContentLength] ?: "unknown"
                logger.info(
                    "GET performances response headers received: status=${response.status.value}, contentLength=$contentLength, durationMs=${(headersReceivedAt - startedAt) / 1_000_000}"
                )

                try {
                    val performances = response.body<List<PerformanceDto>>()
                    logger.info(
                        "GET performances response body decoded: count=${performances.size}, bodyDurationMs=${(System.nanoTime() - headersReceivedAt) / 1_000_000}, totalDurationMs=${(System.nanoTime() - startedAt) / 1_000_000}"
                    )
                    performances
                } catch (e: Exception) {
                    logger.warn(
                        "GET performances failed while reading response body: status=${response.status.value}, contentLength=$contentLength, exception=${e::class.simpleName}, bodyDurationMs=${(System.nanoTime() - headersReceivedAt) / 1_000_000}"
                    )
                    throw e
                }
            }
        } catch (e: Exception) {
            if (!responseHeadersReceived) {
                logger.warn(
                    "GET performances failed before response headers: exception=${e::class.simpleName}, durationMs=${(System.nanoTime() - startedAt) / 1_000_000}"
                )
            }
            throw e
        }
    }

    suspend fun syncUser(telegramId: Long, firstName: String, lastName: String?, username: String?) {
        http.post("$backendUrl/api/users/sync") {
            bearerAuth(apiKey)
            contentType(ContentType.Application.Json)
            setBody(SyncUserRequest(telegramId, firstName, lastName, username))
        }
    }

    suspend fun subscribe(telegramId: Long, performanceId: String) {
        http.post("$backendUrl/api/subscriptions") {
            bearerAuth(apiKey)
            contentType(ContentType.Application.Json)
            setBody(SubscriptionRequest(telegramId, performanceId))
        }
    }

    suspend fun unsubscribe(telegramId: Long, performanceId: String) {
        http.delete("$backendUrl/api/subscriptions") {
            bearerAuth(apiKey)
            contentType(ContentType.Application.Json)
            setBody(SubscriptionRequest(telegramId, performanceId))
        }
    }

    suspend fun getUserSubscriptions(telegramId: Long): List<SubscriptionDto> {
        val grouped: List<UserTheatreSubscriptionsDto> = http.get("$backendUrl/api/users/$telegramId/subscriptions") {
            bearerAuth(apiKey)
            parameter("theatre", theatreSlug)
        }.body()
        return grouped.flatMap { it.subscriptions }
    }

    suspend fun getPaidSubscription(telegramId: Long): PaidSubscriptionStatusDto {
        return http.get("$backendUrl/api/users/$telegramId/paid-subscription") {
            bearerAuth(apiKey)
        }.body()
    }

    suspend fun ackNotification(notificationId: String) {
        http.post("$backendUrl/api/notifications/$notificationId/ack") {
            bearerAuth(apiKey)
        }
    }
}
