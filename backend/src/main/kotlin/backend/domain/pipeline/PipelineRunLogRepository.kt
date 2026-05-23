package backend.domain.pipeline

import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDate

interface PipelineRunLogRepository : JpaRepository<PipelineRunLog, Long> {

    fun findByTargetDateOrderByStartedAtDesc(targetDate: LocalDate): List<PipelineRunLog>

    fun findAllByOrderByStartedAtDesc(): List<PipelineRunLog>
}
