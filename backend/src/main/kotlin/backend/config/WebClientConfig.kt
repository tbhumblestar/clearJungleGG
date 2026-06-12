package backend.config

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.reactive.function.client.ClientRequest
import org.springframework.web.reactive.function.client.ExchangeStrategies
import org.springframework.web.reactive.function.client.WebClient

@Configuration
class WebClientConfig(private val props: RiotApiProperties) {

    private val largeBufferStrategies = ExchangeStrategies.builder()
        .codecs { it.defaultCodecs().maxInMemorySize(5 * 1024 * 1024) }
        .build()

    @Bean
    @Qualifier("krWebClient")
    fun krWebClient(): WebClient =
        WebClient.builder()
            .baseUrl(props.krBaseUrl)
            .filter { request, next ->
                next.exchange(ClientRequest.from(request).header("X-Riot-Token", props.apiKey).build())
            }
            // 그랜드마스터 리그 응답(~700명)이 기본 256KB 버퍼에 근접할 수 있음
            .exchangeStrategies(largeBufferStrategies)
            .build()

    @Bean
    @Qualifier("asiaWebClient")
    fun asiaWebClient(): WebClient =
        WebClient.builder()
            .baseUrl(props.asiaBaseUrl)
            .filter { request, next ->
                next.exchange(ClientRequest.from(request).header("X-Riot-Token", props.apiKey).build())
            }
            .exchangeStrategies(largeBufferStrategies)
            .build()

    @Bean
    @Qualifier("ddragonWebClient")
    fun ddragonWebClient(): WebClient =
        WebClient.builder()
            .baseUrl(props.ddragonBaseUrl)
            .build()
}
