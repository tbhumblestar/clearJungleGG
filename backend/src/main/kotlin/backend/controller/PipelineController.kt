package backend.controller

import backend.domain.pipeline.PipelineRunLog
import backend.jpa.PipelineRunLogJpaService
import backend.pipeline.MatchCollectionPipeline
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.web.bind.annotation.*
import java.time.LocalDate

@RestController
@RequestMapping("/api/v1/pipeline")
class PipelineController(
    private val pipeline: MatchCollectionPipeline,
    private val pipelineRunLogJpaService: PipelineRunLogJpaService
) {

    @PostMapping("/run")
    suspend fun run(
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) date: LocalDate,
        @RequestParam(required = false) limit: Int? = null
    ): MatchCollectionPipeline.PipelineResult {
        return pipeline.execute(date, limit)
    }

    @GetMapping("/status")
    suspend fun status(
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

    data class StatusResponse(
        val targetDate: LocalDate,
        val completed: Boolean,
        val latestRun: RunSummary?,
        val totalRuns: Int
    )

    data class RunSummary(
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
