package backend.notification

import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient

@Component
class DiscordNotifier(
    @Value("\${discord.webhook-url:}") private val webhookUrl: String
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val webClient = WebClient.create()

    suspend fun send(message: String) {
        if (webhookUrl.isBlank()) return

        try {
            webClient.post()
                .uri(webhookUrl)
                .bodyValue(mapOf("content" to message))
                .retrieve()
                .toBodilessEntity()
                .awaitSingleOrNull()
        } catch (e: Exception) {
            log.warn("[Discord] 알림 전송 실패: ${e.message}")
        }
    }
}
