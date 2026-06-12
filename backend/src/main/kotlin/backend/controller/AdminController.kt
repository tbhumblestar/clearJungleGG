package backend.controller

import backend.config.RiotApiProperties
import backend.riot.RiotApiClient
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.beans.factory.annotation.Value
import org.springframework.web.bind.annotation.*
import java.io.File

@Tag(name = "Admin", description = "서버 관리 (Riot API 키 등)")
@RestController
@RequestMapping("/api/v1/admin")
class AdminController(
    private val riotApiProperties: RiotApiProperties,
    private val riotApiClient: RiotApiClient,
    @Value("\${admin.env-file:/opt/jungleclear/backend.env}") private val envFilePath: String
) {

    companion object {
        // Riot API 키 형식 (RGAPI-xxxx...) — 개행 등 임의 문자가 env 파일에 주입되는 것 방지
        private val KEY_PATTERN = Regex("^[A-Za-z0-9-]+$")
    }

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
        description = "새 키를 검증한 뒤 메모리의 API 키를 교체하고, EC2 환경변수 파일도 함께 업데이트한다. " +
            "검증 실패 시 기존 키를 유지한다. 재시작 없이 즉시 적용."
    )
    @PostMapping("/riot-key")
    suspend fun updateKey(@RequestBody request: UpdateKeyRequest): UpdateKeyResponse {
        val newKey = request.apiKey.trim()
        val oldKey = riotApiProperties.apiKey
        val oldPrefix = oldKey.take(12) + "..."
        val newPrefix = newKey.take(12) + "..."

        if (!KEY_PATTERN.matches(newKey)) {
            return UpdateKeyResponse(
                success = false, oldKeyPrefix = oldPrefix, newKeyPrefix = newPrefix,
                fileUpdated = false, message = "키 형식이 올바르지 않습니다 (영숫자와 하이픈만 허용)"
            )
        }

        // 새 키로 실제 호출이 되는지 검증 후 확정 — 실패하면 기존 키로 롤백
        riotApiProperties.apiKey = newKey
        val valid = try {
            riotApiClient.getChallengerLeague()
            true
        } catch (e: Exception) {
            false
        }
        if (!valid) {
            riotApiProperties.apiKey = oldKey
            return UpdateKeyResponse(
                success = false, oldKeyPrefix = oldPrefix, newKeyPrefix = newPrefix,
                fileUpdated = false, message = "새 키 검증 실패 — 기존 키 유지"
            )
        }

        val fileUpdated = withContext(Dispatchers.IO) {
            val envFile = File(envFilePath)
            val lineRegex = Regex("(?m)^RIOT_API_KEY=.*$")
            if (envFile.exists() && lineRegex.containsMatchIn(envFile.readText())) {
                envFile.writeText(envFile.readText().replace(lineRegex, "RIOT_API_KEY=$newKey"))
                true
            } else {
                false
            }
        }

        return UpdateKeyResponse(
            success = true,
            oldKeyPrefix = oldPrefix,
            newKeyPrefix = newPrefix,
            fileUpdated = fileUpdated,
            message = if (fileUpdated) "메모리 + 파일 모두 업데이트 완료" else "메모리만 업데이트 (환경변수 파일에 RIOT_API_KEY 라인 없음)"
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
