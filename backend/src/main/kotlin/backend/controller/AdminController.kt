package backend.controller

import backend.config.RiotApiProperties
import backend.riot.RiotApiClient
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.*
import java.io.File

@Tag(name = "Admin", description = "서버 관리 (Riot API 키 등)")
@RestController
@RequestMapping("/api/v1/admin")
class AdminController(
    private val riotApiProperties: RiotApiProperties,
    private val riotApiClient: RiotApiClient
) {

    @Operation(
        summary = "Riot API 키 유효성 검증",
        description = "현재 설정된 Riot API 키로 챌린저 리그 조회를 시도하여 키가 유효한지 확인한다. 401이면 키가 만료된 상태."
    )
    @GetMapping("/riot-key/validate")
    suspend fun validateKey(): KeyValidationResponse {
        return try {
            val league = riotApiClient.getChallengerLeague()
            KeyValidationResponse(
                valid = true,
                keyPrefix = riotApiProperties.apiKey.take(12) + "...",
                message = "API 키 유효 (챌린저 ${league.entries.size}명 조회 성공)"
            )
        } catch (e: Exception) {
            KeyValidationResponse(
                valid = false,
                keyPrefix = riotApiProperties.apiKey.take(12) + "...",
                message = "API 키 무효: ${e.message}"
            )
        }
    }

    @Operation(
        summary = "Riot API 키 교체",
        description = "메모리의 API 키를 즉시 교체하고, EC2 환경변수 파일(/opt/jungleclear/backend.env)도 함께 업데이트한다. 재시작 없이 즉시 적용."
    )
    @PostMapping("/riot-key")
    suspend fun updateKey(@RequestBody request: UpdateKeyRequest): UpdateKeyResponse {
        val oldPrefix = riotApiProperties.apiKey.take(12) + "..."

        riotApiProperties.apiKey = request.apiKey

        val envFile = File("/opt/jungleclear/backend.env")
        val fileUpdated = if (envFile.exists()) {
            val content = envFile.readText()
            val updated = content.replace(Regex("RIOT_API_KEY=.*"), "RIOT_API_KEY=${request.apiKey}")
            envFile.writeText(updated)
            true
        } else {
            false
        }

        return UpdateKeyResponse(
            success = true,
            oldKeyPrefix = oldPrefix,
            newKeyPrefix = request.apiKey.take(12) + "...",
            fileUpdated = fileUpdated,
            message = if (fileUpdated) "메모리 + 파일 모두 업데이트 완료" else "메모리만 업데이트 (환경변수 파일 없음)"
        )
    }

    data class KeyValidationResponse(val valid: Boolean, val keyPrefix: String, val message: String)
    data class UpdateKeyRequest(val apiKey: String)
    data class UpdateKeyResponse(
        val success: Boolean,
        val oldKeyPrefix: String,
        val newKeyPrefix: String,
        val fileUpdated: Boolean,
        val message: String
    )
}
