package backend.config

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import org.springframework.web.util.pattern.PathPatternParser
import reactor.core.publisher.Mono
import java.security.MessageDigest

@Component
@Order(1)
class AdminKeyFilter(
    @Value("\${admin.api-key:}") private val adminApiKey: String
) : WebFilter {

    private val log = LoggerFactory.getLogger(javaClass)

    // 라우터와 같은 파서로 판정한다
    private val protectedPattern = PathPatternParser.defaultInstance.parse("/api/v1/admin/**")

    init {
        if (adminApiKey.isBlank()) {
            log.warn("ADMIN_API_KEY가 설정되지 않음 — 어드민 API 전체가 403으로 차단됩니다 (fail-close)")
        }
    }

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        if (!protectedPattern.matches(exchange.request.path.pathWithinApplication())) {
            return chain.filter(exchange)
        }

        // 키 미설정 시에도 통과시키지 않는다 (fail-close) — env 누락이 무인증 공개로 이어지면 안 됨
        val providedKey = exchange.request.headers.getFirst("X-Admin-Key")
        val authorized = adminApiKey.isNotBlank() &&
            providedKey != null &&
            MessageDigest.isEqual(providedKey.toByteArray(), adminApiKey.toByteArray())

        if (!authorized) {
            exchange.response.statusCode = HttpStatus.FORBIDDEN
            return exchange.response.setComplete()
        }

        return chain.filter(exchange)
    }
}
