package backend.notification

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono

@Component
class DiscordNotifier(
    @Value("\${discord.webhook-url:}") private val webhookUrl: String
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val webClient = WebClient.create()

    fun send(message: String) {
        if (webhookUrl.isBlank()) return

        webClient.post()
            .uri(webhookUrl)
            .bodyValue(mapOf("content" to message))
            .retrieve()
            .toBodilessEntity()
            .doOnError { e -> log.warn("[Discord] 알림 전송 실패: ${e.message}") }
            .onErrorResume { Mono.empty() }
            .subscribe()
    }
}
