package backend.jpa

import backend.domain.pipeline.PipelineRunLog
import backend.domain.pipeline.PipelineRunLogRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Service
class PipelineRunLogJpaService(private val repository: PipelineRunLogRepository) {

    @Transactional
    fun save(log: PipelineRunLog): PipelineRunLog = repository.save(log)

    @Transactional(readOnly = true)
    fun findAll(): List<PipelineRunLog> = repository.findAllByOrderByStartedAtDesc()

    @Transactional(readOnly = true)
    fun findByTargetDate(date: LocalDate): List<PipelineRunLog> =
        repository.findByTargetDateOrderByStartedAtDesc(date)
}
