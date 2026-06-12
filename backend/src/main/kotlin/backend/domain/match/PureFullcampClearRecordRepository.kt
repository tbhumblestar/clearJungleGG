package backend.domain.match

import org.springframework.data.jpa.repository.JpaRepository

interface PureFullcampClearRecordRepository : JpaRepository<PureFullcampClearRecord, Long> {

    fun findByMatchRecordIdIn(matchRecordIds: Collection<Long>): List<PureFullcampClearRecord>
}
