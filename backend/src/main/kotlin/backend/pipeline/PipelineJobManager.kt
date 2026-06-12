package backend.pipeline

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference

@Component
class PipelineJobManager(
    private val pipeline: MatchCollectionPipeline
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val currentJob = AtomicReference<PipelineJob?>(null)
    private val queue = ConcurrentLinkedQueue<PipelineJob>()

    // submit/완료 처리의 check-then-act(큐 크기, 중복 날짜, 다음 작업 승격)를 원자적으로 묶는다
    private val lock = Any()

    companion object {
        const val MAX_QUEUE_SIZE = 5
    }

    fun submit(targetDate: LocalDate): PipelineJob = synchronized(lock) {
        val totalPending = queue.size + (if (currentJob.get() != null) 1 else 0)
        if (totalPending >= MAX_QUEUE_SIZE) {
            throw QueueFullException("대기 큐가 가득 찼습니다 (최대 ${MAX_QUEUE_SIZE}개)")
        }

        if (currentJob.get()?.targetDate == targetDate || queue.any { it.targetDate == targetDate }) {
            throw DuplicateDateException("$targetDate 는 이미 실행 중이거나 대기 중입니다")
        }

        val job = PipelineJob(
            jobId = UUID.randomUUID().toString().take(8),
            targetDate = targetDate
        )

        if (currentJob.compareAndSet(null, job)) {
            startJob(job)
        } else {
            job.status = JobStatus.QUEUED
            queue.add(job)
            log.info("[JobManager] 큐에 추가: ${job.jobId} ($targetDate), 대기 ${queue.size}개")
        }

        job
    }

    fun getCurrentJob(): PipelineJob? = currentJob.get()

    fun getQueue(): List<PipelineJob> = queue.toList()

    fun updateProgress(step: Int, stepName: String, message: String) {
        currentJob.get()?.let {
            it.currentStep = step
            it.stepName = stepName
            it.progress = message
        }
    }

    fun addLog(message: String) {
        currentJob.get()?.lastLog = message
    }

    private fun startJob(job: PipelineJob) {
        job.status = JobStatus.RUNNING
        job.startedAt = Instant.now()
        log.info("[JobManager] 실행 시작: ${job.jobId} (${job.targetDate})")

        scope.launch {
            try {
                pipeline.execute(
                    job.targetDate,
                    onProgress = { step, name, msg -> updateProgress(step, name, msg) },
                    onLog = { msg -> addLog(msg) }
                )
                job.status = JobStatus.SUCCESS
            } catch (e: Exception) {
                job.status = JobStatus.FAILED
                job.progress = e.message?.take(200)
                log.error("[JobManager] 실행 실패: ${job.jobId}", e)
            } finally {
                job.finishedAt = Instant.now()
                finishAndStartNext()
            }
        }
    }

    private fun finishAndStartNext() {
        synchronized(lock) {
            currentJob.set(null)
            val next = queue.poll() ?: return
            currentJob.set(next)
            startJob(next)
        }
    }

    class QueueFullException(message: String) : RuntimeException(message)
    class DuplicateDateException(message: String) : RuntimeException(message)
}

enum class JobStatus { QUEUED, RUNNING, SUCCESS, FAILED }

// 파이프라인 코루틴이 쓰고 HTTP 핸들러 스레드가 읽으므로 가변 필드는 @Volatile로 가시성을 보장한다
class PipelineJob(
    val jobId: String,
    val targetDate: LocalDate
) {
    @Volatile var status: JobStatus = JobStatus.RUNNING
    @Volatile var currentStep: Int? = null
    @Volatile var stepName: String? = null
    @Volatile var progress: String? = null
    @Volatile var lastLog: String? = null
    val createdAt: Instant = Instant.now()
    @Volatile var startedAt: Instant? = Instant.now()
    @Volatile var finishedAt: Instant? = null
}
