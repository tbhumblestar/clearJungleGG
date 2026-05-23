package backend.config

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.reactive.function.server.RouterFunction
import org.springframework.web.reactive.function.server.ServerResponse
import org.springframework.web.reactive.function.server.router
import java.net.URI

@Configuration
class OpenApiConfig {

    @Bean
    fun openAPI(): OpenAPI = OpenAPI()
        .info(
            Info()
                .title("JungleClear.gg API")
                .version("v1")
                .description("천상계 정글 클리어 데이터 수집·서빙 API")
        )

    @Bean
    fun rootRedirect(): RouterFunction<ServerResponse> = router {
        GET("/") {
            ServerResponse.permanentRedirect(URI("/swagger-ui.html")).build()
        }
    }
}
