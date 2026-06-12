package backend.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.mock.http.server.reactive.MockServerHttpRequest
import org.springframework.mock.web.server.MockServerWebExchange
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono

class AdminKeyFilterTest {

    private fun exchange(path: String, key: String? = null): MockServerWebExchange {
        val builder = MockServerHttpRequest.get(path)
        if (key != null) builder.header("X-Admin-Key", key)
        return MockServerWebExchange.from(builder.build())
    }

    private class RecordingChain : WebFilterChain {
        var called = false
        override fun filter(exchange: org.springframework.web.server.ServerWebExchange): Mono<Void> {
            called = true
            return Mono.empty()
        }
    }

    @Test
    fun `passes through unprotected paths without key`() {
        val filter = AdminKeyFilter(adminApiKey = "secret")
        val chain = RecordingChain()

        filter.filter(exchange("/api/v1/champions"), chain).block()

        assertThat(chain.called).isTrue()
    }

    @Test
    fun `passes protected path with correct key`() {
        val filter = AdminKeyFilter(adminApiKey = "secret")
        val chain = RecordingChain()

        filter.filter(exchange("/api/v1/admin/pipeline/run", key = "secret"), chain).block()

        assertThat(chain.called).isTrue()
    }

    @Test
    fun `rejects protected path with wrong key`() {
        val filter = AdminKeyFilter(adminApiKey = "secret")
        val chain = RecordingChain()
        val ex = exchange("/api/v1/admin/pipeline/run", key = "wrong")

        filter.filter(ex, chain).block()

        assertThat(chain.called).isFalse()
        assertThat(ex.response.statusCode).isEqualTo(HttpStatus.FORBIDDEN)
    }

    @Test
    fun `rejects protected path without key header`() {
        val filter = AdminKeyFilter(adminApiKey = "secret")
        val chain = RecordingChain()
        val ex = exchange("/api/v1/admin/pipeline/run")

        filter.filter(ex, chain).block()

        assertThat(chain.called).isFalse()
        assertThat(ex.response.statusCode).isEqualTo(HttpStatus.FORBIDDEN)
    }

    @Test
    fun `fail-close - rejects protected path when admin key is not configured`() {
        val filter = AdminKeyFilter(adminApiKey = "")
        val chain = RecordingChain()
        val ex = exchange("/api/v1/admin/pipeline/run", key = "anything")

        filter.filter(ex, chain).block()

        assertThat(chain.called).isFalse()
        assertThat(ex.response.statusCode).isEqualTo(HttpStatus.FORBIDDEN)
    }

    @Test
    fun `fail-close - unprotected paths still pass when admin key is not configured`() {
        val filter = AdminKeyFilter(adminApiKey = "")
        val chain = RecordingChain()

        filter.filter(exchange("/api/v1/champions"), chain).block()

        assertThat(chain.called).isTrue()
    }
}
