package backend.pipeline

import backend.riot.dto.*
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class TimelineAnalyzerTest {

    private val analyzer = TimelineAnalyzer(
        riotApiClient = io.mockk.mockk(),
        jungleMatchRecordJpaService = io.mockk.mockk(),
        pureFullcampClearRecordJpaService = io.mockk.mockk()
    )

    @Test
    fun `classifyCamp returns BLUE_BUFF for blue side near blue buff coordinates`() {
        val result = analyzer.classifyCamp(3800, 7900, "BLUE")
        assertThat(result).isEqualTo("BLUE_BUFF")
    }

    @Test
    fun `classifyCamp returns RED_BUFF for blue side near red buff coordinates`() {
        val result = analyzer.classifyCamp(7500, 3900, "BLUE")
        assertThat(result).isEqualTo("RED_BUFF")
    }

    @Test
    fun `classifyCamp returns RED_BUFF for red side near red buff coordinates`() {
        val result = analyzer.classifyCamp(7500, 10800, "RED")
        assertThat(result).isEqualTo("RED_BUFF")
    }

    @Test
    fun `findLevel4Timestamp extracts correct timestamp`() {
        val timeline = createTimeline(
            events = listOf(
                TimelineEventDto(type = "LEVEL_UP", timestamp = 120000, participantId = 1, level = 2),
                TimelineEventDto(type = "LEVEL_UP", timestamp = 150000, participantId = 1, level = 3),
                TimelineEventDto(type = "LEVEL_UP", timestamp = 185000, participantId = 1, level = 4)
            )
        )

        val result = analyzer.findLevel4Timestamp(timeline, 1)
        assertThat(result).isEqualTo(185000L)
    }

    @Test
    fun `findLevel4Timestamp returns null when level 4 not reached`() {
        val timeline = createTimeline(
            events = listOf(
                TimelineEventDto(type = "LEVEL_UP", timestamp = 120000, participantId = 1, level = 2),
                TimelineEventDto(type = "LEVEL_UP", timestamp = 150000, participantId = 1, level = 3)
            )
        )

        val result = analyzer.findLevel4Timestamp(timeline, 1)
        assertThat(result).isNull()
    }

    @Test
    fun `checkPurity returns true for clean clear`() {
        val timeline = createTimelineWithFrames(
            events = listOf(
                TimelineEventDto(type = "LEVEL_UP", timestamp = 185000, participantId = 1, level = 4)
            ),
            participantFrames = mapOf("1" to ParticipantFrameDto(
                participantId = 1, minionsKilled = 0,
                damageStats = DamageStatsDto(totalDamageDoneToChampions = 0)
            ))
        )

        assertThat(analyzer.checkPurity(timeline, 1, 185000)).isTrue()
    }

    @Test
    fun `checkPurity fails when involved in champion kill before level 4`() {
        val timeline = createTimeline(
            events = listOf(
                TimelineEventDto(type = "CHAMPION_KILL", timestamp = 100000, killerId = 1, victimId = 5)
            )
        )

        assertThat(analyzer.checkPurity(timeline, 1, 185000)).isFalse()
    }

    @Test
    fun `checkPurity fails when died before level 4`() {
        val timeline = createTimeline(
            events = listOf(
                TimelineEventDto(type = "CHAMPION_KILL", timestamp = 100000, killerId = 5, victimId = 1)
            )
        )

        assertThat(analyzer.checkPurity(timeline, 1, 185000)).isFalse()
    }

    @Test
    fun `checkPurity fails when assisted kill before level 4`() {
        val timeline = createTimeline(
            events = listOf(
                TimelineEventDto(type = "CHAMPION_KILL", timestamp = 100000, killerId = 3, victimId = 5, assistingParticipantIds = listOf(1))
            )
        )

        assertThat(analyzer.checkPurity(timeline, 1, 185000)).isFalse()
    }

    @Test
    fun `checkPurity fails when minions killed before level 4`() {
        val timeline = createTimelineWithFrames(
            events = emptyList(),
            participantFrames = mapOf("1" to ParticipantFrameDto(
                participantId = 1, minionsKilled = 3,
                damageStats = DamageStatsDto(totalDamageDoneToChampions = 0)
            ))
        )

        assertThat(analyzer.checkPurity(timeline, 1, 185000)).isFalse()
    }

    @Test
    fun `checkPurity fails when kill occurs at exact level 4 timestamp`() {
        // 킬 경험치로 4레벨을 찍은 경우 — 킬 이벤트와 LEVEL_UP이 같은 timestamp
        val timeline = createTimeline(
            events = listOf(
                TimelineEventDto(type = "CHAMPION_KILL", timestamp = 185000, killerId = 1, victimId = 5)
            )
        )

        assertThat(analyzer.checkPurity(timeline, 1, 185000)).isFalse()
    }

    @Test
    fun `checkPurity fails when contamination only appears in frame after level 4`() {
        // 직전 프레임(120000)은 깨끗하지만 직후 프레임(200000) 누적 스냅샷에 미니언 킬이 기록된 경우
        // — 직전 프레임 방식이면 통과시키던 오염 데이터 (회귀 방지)
        val cleanFrame = mapOf("1" to ParticipantFrameDto(
            participantId = 1, minionsKilled = 0,
            damageStats = DamageStatsDto(totalDamageDoneToChampions = 0)
        ))
        val dirtyFrame = mapOf("1" to ParticipantFrameDto(
            participantId = 1, minionsKilled = 2,
            damageStats = DamageStatsDto(totalDamageDoneToChampions = 0)
        ))
        val timeline = MatchTimelineDto(
            metadata = TimelineMetadataDto(matchId = "KR_1"),
            info = TimelineInfoDto(
                frames = listOf(
                    TimelineFrameDto(timestamp = 0, events = emptyList(), participantFrames = emptyMap()),
                    TimelineFrameDto(timestamp = 120000, events = emptyList(), participantFrames = cleanFrame),
                    TimelineFrameDto(timestamp = 200000, events = emptyList(), participantFrames = dirtyFrame)
                )
            )
        )

        assertThat(analyzer.checkPurity(timeline, 1, 185000)).isFalse()
    }

    @Test
    fun `checkPurity uses last frame when no frame exists after level 4`() {
        // 4레벨 직후 프레임이 없으면(마지막 프레임 이후 달성) 마지막 프레임으로 검사
        val dirtyFrame = mapOf("1" to ParticipantFrameDto(
            participantId = 1, minionsKilled = 1,
            damageStats = DamageStatsDto(totalDamageDoneToChampions = 0)
        ))
        val timeline = MatchTimelineDto(
            metadata = TimelineMetadataDto(matchId = "KR_1"),
            info = TimelineInfoDto(
                frames = listOf(
                    TimelineFrameDto(timestamp = 0, events = emptyList(), participantFrames = emptyMap()),
                    TimelineFrameDto(timestamp = 120000, events = emptyList(), participantFrames = dirtyFrame)
                )
            )
        )

        assertThat(analyzer.checkPurity(timeline, 1, 185000)).isFalse()
    }

    @Test
    fun `checkPurity fails when champion damage dealt before level 4`() {
        val timeline = createTimelineWithFrames(
            events = emptyList(),
            participantFrames = mapOf("1" to ParticipantFrameDto(
                participantId = 1, minionsKilled = 0,
                damageStats = DamageStatsDto(totalDamageDoneToChampions = 150)
            ))
        )

        assertThat(analyzer.checkPurity(timeline, 1, 185000)).isFalse()
    }

    private fun createTimeline(events: List<TimelineEventDto>): MatchTimelineDto =
        MatchTimelineDto(
            metadata = TimelineMetadataDto(matchId = "KR_1"),
            info = TimelineInfoDto(
                frames = listOf(
                    TimelineFrameDto(timestamp = 0, events = events, participantFrames = emptyMap())
                )
            )
        )

    // 미니언/딜 검사는 4레벨 직후 프레임(누적 스냅샷)을 보므로,
    // 검사 대상 participantFrames는 level4Timestamp(185000) 이후 첫 프레임(200000)에 배치한다
    private fun createTimelineWithFrames(
        events: List<TimelineEventDto>,
        participantFrames: Map<String, ParticipantFrameDto>
    ): MatchTimelineDto =
        MatchTimelineDto(
            metadata = TimelineMetadataDto(matchId = "KR_1"),
            info = TimelineInfoDto(
                frames = listOf(
                    TimelineFrameDto(timestamp = 0, events = emptyList(), participantFrames = emptyMap()),
                    TimelineFrameDto(timestamp = 60000, events = events, participantFrames = emptyMap()),
                    TimelineFrameDto(timestamp = 120000, events = emptyList(), participantFrames = emptyMap()),
                    TimelineFrameDto(timestamp = 200000, events = emptyList(), participantFrames = participantFrames)
                )
            )
        )
}
