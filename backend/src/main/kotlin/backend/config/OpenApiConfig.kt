package backend.config

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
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

    // Swagger 비활성(프로덕션) 상태에서 루트가 죽은 페이지로 리다이렉트되지 않도록 조건부 등록
    @Bean
    @ConditionalOnProperty(name = ["springdoc.swagger-ui.enabled"], havingValue = "true")
    fun rootRedirect(): RouterFunction<ServerResponse> = router {
        GET("/") {
            ServerResponse.permanentRedirect(URI("/swagger-ui.html")).build()
        }
    }
}
