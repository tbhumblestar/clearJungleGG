package backend.controller

import backend.domain.pipeline.PipelineRunLog
import backend.jpa.PipelineRunLogJpaService
import backend.pipeline.JobStatus
import backend.pipeline.PipelineJob
import backend.pipeline.PipelineJobManager
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate

@Tag(name = "Pipeline", description = "데이터 수집 파이프라인 관리")
@RestController
@RequestMapping("/api/v1/admin/pipeline")
class PipelineController(
    private val jobManager: PipelineJobManager,
    private val pipelineRunLogJpaService: PipelineRunLogJpaService
) {

    @Operation(
        summary = "파이프라인 수동 실행 (비동기)",
        description = "지정한 날짜의 파이프라인을 백그라운드로 실행하고 즉시 Job 정보를 반환한다."
    )
    @PostMapping("/run")
    fun run(
        @Parameter(description = "수집 대상 날짜 (ISO 형식, 예: 2026-05-23)", example = "2026-05-23")
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate
    ): JobResponse {
        try {
            val job = jobManager.submit(date)
            return JobResponse.from(job)
        } catch (e: PipelineJobManager.QueueFullException) {
            throw ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, e.message)
        } catch (e: PipelineJobManager.DuplicateDateException) {
            throw ResponseStatusException(HttpStatus.CONFLICT, e.message)
        }
    }

    @Operation(summary = "현재 실행 중인 Job 상태 조회")
    @GetMapping("/job/current")
    fun currentJob(): JobResponse? {
        val job = jobManager.getCurrentJob() ?: return null
        return JobResponse.from(job)
    }

    @Operation(summary = "대기 중인 Job 큐 조회")
    @GetMapping("/job/queue")
    fun jobQueue(): List<JobResponse> {
        return jobManager.getQueue().map { JobResponse.from(it) }
    }

    @Operation(
        summary = "특정 일자 배치 완료 여부 확인",
        description = "해당 날짜의 파이프라인 실행 기록을 조회한다."
    )
    @GetMapping("/status")
    suspend fun status(
        @Parameter(description = "조회 대상 날짜 (ISO 형식)", example = "2026-05-23")
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate
    ): StatusResponse {
        // 블로킹 JPA는 이벤트 루프에서 직접 호출하지 않는다 (4_BACKEND_IMPLEMENTATION 규칙 1)
        val logs = withContext(Dispatchers.IO) { pipelineRunLogJpaService.findByTargetDate(date) }
        val latest = logs.firstOrNull()
        return StatusResponse(
            targetDate = date,
            // 한 번이라도 성공했으면 해당 일자 데이터는 적재된 것 — 이후 재실행 실패가 성공을 가리지 않게 함
            completed = logs.any { it.status == PipelineRunLog.Status.SUCCESS },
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
        return withContext(Dispatchers.IO) { pipelineRunLogJpaService.findAll() }
            .take(limit)
            .map { RunSummary.from(it) }
    }

    data class JobResponse(
        val jobId: String,
        val targetDate: String,
        val status: JobStatus,
        val currentStep: Int?,
        val stepName: String?,
        val progress: String?,
        val lastLog: String?,
        val createdAt: String,
        val startedAt: String?,
        val finishedAt: String?
    ) {
        companion object {
            fun from(job: PipelineJob) = JobResponse(
                jobId = job.jobId,
                targetDate = job.targetDate.toString(),
                status = job.status,
                currentStep = job.currentStep,
                stepName = job.stepName,
                progress = job.progress,
                lastLog = job.lastLog,
                createdAt = job.createdAt.toString(),
                startedAt = job.startedAt?.toString(),
                finishedAt = job.finishedAt?.toString()
            )
        }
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
