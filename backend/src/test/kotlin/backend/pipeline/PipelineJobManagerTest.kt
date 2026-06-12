package backend.pipeline

import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.LocalDate

class PipelineJobManagerTest {

    private fun createManager(executeBody: suspend () -> Unit): PipelineJobManager {
        val pipeline = mockk<MatchCollectionPipeline>()
        coEvery { pipeline.execute(any(), any(), any(), any()) } coAnswers {
            executeBody()
            mockk(relaxed = true)
        }
        return PipelineJobManager(pipeline)
    }

    private fun awaitUntil(timeoutMs: Long = 5000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(20)
        }
        throw AssertionError("조건이 ${timeoutMs}ms 안에 충족되지 않음")
    }

    @Test
    fun `submit throws QueueFullException when queue is full`() {
        val gate = CompletableDeferred<Unit>()
        val manager = createManager { gate.await() }

        // 실행 중 1 + 대기 4 = MAX_QUEUE_SIZE(5)
        repeat(PipelineJobManager.MAX_QUEUE_SIZE) { i ->
            manager.submit(LocalDate.of(2026, 6, 1).plusDays(i.toLong()))
        }

        assertThatThrownBy { manager.submit(LocalDate.of(2026, 6, 10)) }
            .isInstanceOf(PipelineJobManager.QueueFullException::class.java)

        gate.complete(Unit)
    }

    @Test
    fun `submit throws DuplicateDateException for running date`() {
        val gate = CompletableDeferred<Unit>()
        val manager = createManager { gate.await() }
        val date = LocalDate.of(2026, 6, 1)

        manager.submit(date)

        assertThatThrownBy { manager.submit(date) }
            .isInstanceOf(PipelineJobManager.DuplicateDateException::class.java)

        gate.complete(Unit)
    }

    @Test
    fun `submit throws DuplicateDateException for queued date`() {
        val gate = CompletableDeferred<Unit>()
        val manager = createManager { gate.await() }
        val queuedDate = LocalDate.of(2026, 6, 2)

        manager.submit(LocalDate.of(2026, 6, 1)) // 실행 중
        manager.submit(queuedDate)               // 큐에 대기

        assertThatThrownBy { manager.submit(queuedDate) }
            .isInstanceOf(PipelineJobManager.DuplicateDateException::class.java)

        gate.complete(Unit)
    }

    @Test
    fun `queued job starts automatically after current job completes`() {
        val manager = createManager { }

        val job1 = manager.submit(LocalDate.of(2026, 6, 1))
        val job2 = manager.submit(LocalDate.of(2026, 6, 2))

        awaitUntil {
            job1.status == JobStatus.SUCCESS &&
                job2.status == JobStatus.SUCCESS &&
                manager.getCurrentJob() == null &&
                manager.getQueue().isEmpty()
        }
    }

    @Test
    fun `failed job is marked FAILED and next job still runs`() {
        var first = true
        val manager = createManager {
            if (first) {
                first = false
                throw RuntimeException("step failure")
            }
        }

        val job1 = manager.submit(LocalDate.of(2026, 6, 1))
        val job2 = manager.submit(LocalDate.of(2026, 6, 2))

        awaitUntil {
            job1.status == JobStatus.FAILED && job2.status == JobStatus.SUCCESS
        }
        assertThat(job1.progress).contains("step failure")
        assertThat(job1.finishedAt).isNotNull()
    }
}
