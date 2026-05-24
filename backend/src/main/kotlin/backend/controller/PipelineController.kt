package backend.controller

import backend.domain.pipeline.PipelineRunLog
import backend.jpa.PipelineRunLogJpaService
import backend.pipeline.MatchCollectionPipeline
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.web.bind.annotation.*
import java.time.LocalDate

@Tag(name = "Pipeline", description = "데이터 수집 파이프라인 관리")
@RestController
@RequestMapping("/api/v1/admin/pipeline")
class PipelineController(
    private val pipeline: MatchCollectionPipeline,
    private val pipelineRunLogJpaService: PipelineRunLogJpaService
) {

    @Operation(
        summary = "파이프라인 수동 실행",
        description = "지정한 날짜의 천상계 정글 매치 데이터를 수집한다. 챔피언 동기화 → 유저 풀 수집 → 매치 수집 → 타임라인 분석 → 통계 집계 순서로 실행되며, 약 60분 소요."
    )
    @PostMapping("/run")
    suspend fun run(
        @Parameter(description = "수집 대상 날짜 (ISO 형식, 예: 2026-05-23)", example = "2026-05-23")
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate,
        @Parameter(description = "유저 풀 제한 (테스트용, 예: 10명만 수집)", example = "10")
        @RequestParam(required = false) limit: Int? = null
    ): MatchCollectionPipeline.PipelineResult {
        return pipeline.execute(date, limit)
    }

    @Operation(
        summary = "특정 일자 배치 완료 여부 확인",
        description = "해당 날짜의 파이프라인 실행 기록을 조회한다. completed가 true이면 성공적으로 수집 완료된 상태."
    )
    @GetMapping("/status")
    suspend fun status(
        @Parameter(description = "조회 대상 날짜 (ISO 형식)", example = "2026-05-23")
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate
    ): StatusResponse {
        val logs = pipelineRunLogJpaService.findByTargetDate(date)
        val latest = logs.firstOrNull()
        return StatusResponse(
            targetDate = date,
            completed = latest?.status == PipelineRunLog.Status.SUCCESS,
            latestRun = latest?.let { RunSummary.from(it) },
            totalRuns = logs.size
        )
    }

    @Operation(
        summary = "파이프라인 실행 이력 조회",
        description = "최근 파이프라인 실행 기록을 최신순으로 반환한다."
    )
    @GetMapping("/runs")
    suspend fun runs(
        @Parameter(description = "조회 건수 (기본 20)")
        @RequestParam(required = false, defaultValue = "20") limit: Int
    ): List<RunSummary> {
        return pipelineRunLogJpaService.findAll()
            .take(limit)
            .map { RunSummary.from(it) }
    }

    data class StatusResponse(
        val targetDate: LocalDate,
        val completed: Boolean,
        val latestRun: RunSummary?,
        val totalRuns: Int
    )

    data class RunSummary(
        val targetDate: String,
        val status: PipelineRunLog.Status,
        val patchVersion: String,
        val matchCount: Int?,
        val clearRecordCount: Int?,
        val userPoolSize: Int?,
        val startedAt: String,
        val finishedAt: String?,
        val errorMessage: String?
    ) {
        companion object {
            fun from(log: PipelineRunLog) = RunSummary(
                targetDate = log.targetDate.toString(),
                status = log.status,
                patchVersion = log.patchVersion,
                matchCount = log.matchCount,
                clearRecordCount = log.clearRecordCount,
                userPoolSize = log.userPoolSize,
                startedAt = log.startedAt.toString(),
                finishedAt = log.finishedAt?.toString(),
                errorMessage = log.errorMessage
            )
        }
    }
}
