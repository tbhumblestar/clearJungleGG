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

    private fun riotTokenFilter() =
        { request: ClientRequest, next: (ClientRequest) -> org.reactivestreams.Publisher<org.springframework.web.reactive.function.client.ClientResponse> ->
            next(ClientRequest.from(request).header("X-Riot-Token", props.apiKey).build())
        }

    @Bean
    @Qualifier("krWebClient")
    fun krWebClient(): WebClient =
        WebClient.builder()
            .baseUrl(props.krBaseUrl)
            .filter { request, next ->
                next.exchange(ClientRequest.from(request).header("X-Riot-Token", props.apiKey).build())
            }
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
