package backend.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "riot")
class RiotApiProperties(
    apiKey: String,
    val krBaseUrl: String = "https://kr.api.riotgames.com",
    val asiaBaseUrl: String = "https://asia.api.riotgames.com",
    val ddragonBaseUrl: String = "https://ddragon.leagueoflegends.com"
) {
    // 어드민 API가 런타임에 교체하고 Netty 스레드들이 읽으므로 가시성 보장 필요
    @Volatile
    var apiKey: String = apiKey
}
