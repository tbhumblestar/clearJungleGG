package backend.domain.pipeline

import jakarta.persistence.*
import java.time.Instant
import java.time.LocalDate

@Entity
@Table(name = "pipeline_run_log")
class PipelineRunLog(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,

    @Column(name = "target_date", nullable = false)
    val targetDate: LocalDate,

    @Column(name = "patch_version", length = 20, nullable = false)
    val patchVersion: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 10, nullable = false)
    var status: Status = Status.RUNNING,

    @Column(name = "match_count")
    var matchCount: Int? = null,

    @Column(name = "clear_record_count")
    var clearRecordCount: Int? = null,

    @Column(name = "user_pool_size")
    var userPoolSize: Int? = null,

    @Column(name = "error_message", columnDefinition = "text")
    var errorMessage: String? = null,

    @Column(name = "started_at", nullable = false)
    val startedAt: Instant = Instant.now(),

    @Column(name = "finished_at")
    var finishedAt: Instant? = null
) {
    enum class Status { RUNNING, SUCCESS, FAILED }
}
