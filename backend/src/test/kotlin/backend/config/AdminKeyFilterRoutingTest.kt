package backend.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.MapPropertySource
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.mock.http.server.reactive.MockServerHttpRequest
import org.springframework.mock.http.server.reactive.MockServerHttpResponse
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.reactive.config.EnableWebFlux
import org.springframework.web.server.adapter.ForwardedHeaderTransformer
import org.springframework.web.server.adapter.WebHttpHandlerBuilder
import java.net.URI

/** 필터와 실제 라우터를 함께 태워, 라우터는 찾는데 필터는 놓치는 경로가 없는지 확인한다. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AdminKeyFilterRoutingTest {

    @RestController
    @RequestMapping("/api/v1/admin")
    class ProbeController {
        @GetMapping("/probe")
        fun probe() = REACHED
    }

    @Configuration
    @EnableWebFlux
    class TestConfig {
        @Bean fun probeController() = ProbeController()
        @Bean fun adminKeyFilter() = AdminKeyFilter(adminApiKey = "secret")
        @Bean fun forwardedHeaderTransformer() = ForwardedHeaderTransformer()
    }

    // @Value가 필드에도 적용되어 생성자 인자를 덮으므로, 로컬 환경 변수의 실제 키가 섞이지 않게 고정한다
    private val context = AnnotationConfigApplicationContext().apply {
        environment.propertySources.addFirst(MapPropertySource("test", mapOf("admin.api-key" to "secret")))
        register(TestConfig::class.java)
        refresh()
    }
    private val handler = WebHttpHandlerBuilder.applicationContext(context).build()

    @AfterAll
    fun tearDown() = context.close()

    private fun request(path: String, headers: Map<String, String> = emptyMap()): MockServerHttpResponse {
        val builder = MockServerHttpRequest.method(HttpMethod.GET, URI.create("http://localhost$path"))
        headers.forEach { (name, value) -> builder.header(name, value) }
        return MockServerHttpResponse().also { handler.handle(builder.build(), it).block() }
    }

    @ParameterizedTest
    @MethodSource("adminRequests")
    fun `rejects request routed to admin without key`(path: String, headers: Map<String, String>) {
        assertThat(request(path, headers).statusCode).isEqualTo(HttpStatus.FORBIDDEN)
    }

    /** 위 경로들이 실제로 컨트롤러에 도달하는 경로인지 확인한다. */
    @ParameterizedTest
    @MethodSource("adminRequests")
    fun `reaches admin controller with correct key`(path: String, headers: Map<String, String>) {
        val response = request(path, headers + ("X-Admin-Key" to "secret"))

        assertThat(response.bodyAsString.block()).isEqualTo(REACHED)
    }

    private fun adminRequests() = listOf(
        Arguments.of("/api/v1/admin/probe", emptyMap<String, String>()),
        Arguments.of("/api/v1;x/admin/probe", emptyMap<String, String>()),
        Arguments.of("/api/v1/admin;x/probe", emptyMap<String, String>()),
        Arguments.of("/api/v1/admin/probe;x", emptyMap<String, String>()),
        Arguments.of("/api/v1/%61dmin/probe", emptyMap<String, String>()),
        Arguments.of("/api/v1/admin/probe", mapOf("X-Forwarded-Prefix" to "/foo")),
    )

    private companion object {
        const val REACHED = "REACHED"
    }
}
