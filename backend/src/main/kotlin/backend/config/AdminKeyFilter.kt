package backend.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono

@Component
@Order(1)
class AdminKeyFilter(
    @Value("\${admin.api-key:}") private val adminApiKey: String
) : WebFilter {

    private val protectedPrefixes = listOf(
        "/api/v1/admin/",
        "/api/v1/pipeline/run"
    )

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val path = exchange.request.uri.path

        if (adminApiKey.isBlank() || protectedPrefixes.none { path.startsWith(it) }) {
            return chain.filter(exchange)
        }

        val providedKey = exchange.request.headers.getFirst("X-Admin-Key")
        if (providedKey != adminApiKey) {
            exchange.response.statusCode = HttpStatus.FORBIDDEN
            return exchange.response.setComplete()
        }

        return chain.filter(exchange)
    }
}
