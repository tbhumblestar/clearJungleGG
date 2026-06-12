package backend.pipeline

import backend.domain.pipeline.PipelineRunLog
import backend.jpa.ChampionJpaService
import backend.jpa.PipelineRunLogJpaService
import backend.notification.DiscordNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Component
class MatchCollectionPipeline(
    private val championSyncService: ChampionSyncService,
    private val userPoolCollector: UserPoolCollector,
    private val matchIdCollector: MatchIdCollector,
    private val matchDetailProcessor: MatchDetailProcessor,
    private val timelineAnalyzer: TimelineAnalyzer,
    private val statsAggregator: StatsAggregator,
    private val championJpaService: ChampionJpaService,
    private val pipelineRunLogJpaService: PipelineRunLogJpaService,
    private val discordNotifier: DiscordNotifier
) {
    private val log = LoggerFactory.getLogger(javaClass)

    data class PipelineResult(
        val championSync: ChampionSyncService.SyncResult,
        val userPoolSize: Int,
        val uniqueMatchIds: Int,
        val processResult: MatchDetailProcessor.ProcessResult,
        val timelineResult: TimelineAnalyzer.AnalysisResult,
        val statsResult: StatsAggregator.AggregationResult
    )

    suspend fun execute(
        targetDate: LocalDate,
        userLimit: Int? = null,
        onProgress: ((step: Int, stepName: String, message: String) -> Unit)? = null,
        onLog: ((message: String) -> Unit)? = null
    ): PipelineResult {
        fun progress(step: Int, name: String, msg: String) { onProgress?.invoke(step, name, msg) }
        fun logMsg(msg: String) { onLog?.invoke(msg) }

        val pipelineStart = System.currentTimeMillis()
        log.info("========================================")
        log.info("  Pipeline started for $targetDate")
        log.info("========================================")
        logMsg("🚀 파이프라인 시작 — $targetDate")
        discordNotifier.send("🚀 **파이프라인 시작** — $targetDate")

        // Step 0: 챔피언 동기화 — 메인 try 진입 전이므로 실패 시에도 FAILED 기록을 남긴다
        var runLogOrNull: PipelineRunLog? = null
        val syncResult: ChampionSyncService.SyncResult
        val patchVersion: String
        val championKeyToIdMap: Map<Int, String>
        val championNameNormalizer: Map<String, String>
        var stepStart = System.currentTimeMillis()
        try {
            log.info("[Step0:챔피언 동기화] 시작...")
            logMsg("🔄 [Step0] 챔피언 동기화 시작...")
            discordNotifier.send("🔄 [Step0] 챔피언 동기화 시작...")
            progress(0, "챔피언 동기화", "시작...")
            syncResult = championSyncService.sync()
            patchVersion = syncResult.patchVersion
            log.info("[Step0:챔피언 동기화] 완료 — ${elapsedSec(stepStart)}초 소요")
            logMsg("✅ [Step0] 챔피언 동기화 완료 — ${syncResult.total}개 (패치 $patchVersion), ${elapsedSec(stepStart)}초")
            discordNotifier.send("✅ [Step0] 챔피언 동기화 완료 — ${syncResult.total}개 (패치 $patchVersion), ${elapsedSec(stepStart)}초")
            progress(0, "챔피언 동기화", "완료 — ${syncResult.total}개 (패치 $patchVersion)")

            runLogOrNull = withContext(Dispatchers.IO) {
                pipelineRunLogJpaService.save(PipelineRunLog(targetDate = targetDate, patchVersion = patchVersion))
            }

            val allChampions = withContext(Dispatchers.IO) { championJpaService.findAll() }
            championKeyToIdMap = allChampions.associate { it.key to it.id }
            championNameNormalizer = allChampions.associate { it.id.lowercase() to it.id }
        } catch (e: Exception) {
            withContext(Dispatchers.IO) {
                val failedLog = runLogOrNull ?: PipelineRunLog(targetDate = targetDate, patchVersion = "UNKNOWN")
                failedLog.status = PipelineRunLog.Status.FAILED
                failedLog.errorMessage = e.message?.take(1000)
                failedLog.finishedAt = Instant.now()
                pipelineRunLogJpaService.save(failedLog)
            }
            logMsg("❌ 파이프라인 실패 (Step0) — ${e.message?.take(200)}")
            discordNotifier.send("❌ **파이프라인 실패** — $targetDate (Step0 챔피언 동기화)\n• 에러: ${e.message?.take(200)}")
            throw e
        }
        val runLog = runLogOrNull

        try {
            // Step 1: 유저 풀 수집
            stepStart = System.currentTimeMillis()
            log.info("[Step1:유저 풀 수집] 시작...")
            logMsg("🔄 [Step1] 유저 풀 수집 시작...")
            discordNotifier.send("🔄 [Step1] 유저 풀 수집 시작...")
            progress(1, "유저 풀 수집", "시작...")
            val fullUserPool = userPoolCollector.collect()
            val userPool = if (userLimit != null) fullUserPool.take(userLimit) else fullUserPool
            if (userLimit != null) log.info("[Step1:유저 풀 수집] limit=$userLimit 적용 (전체 ${fullUserPool.size}명 중 ${userPool.size}명)")
            val puuidToTier = userPool.associate { it.puuid to it.tier }
            log.info("[Step1:유저 풀 수집] 완료 — ${elapsedSec(stepStart)}초 소요")
            logMsg("✅ [Step1] 유저 풀 수집 완료 — ${userPool.size}명, ${elapsedSec(stepStart)}초")
            discordNotifier.send("✅ [Step1] 유저 풀 수집 완료 — ${userPool.size}명, ${elapsedSec(stepStart)}초")
            progress(1, "유저 풀 수집", "완료 — ${userPool.size}명")

            // Step 2: 매치 ID 수집
            stepStart = System.currentTimeMillis()
            log.info("[Step2:매치 ID 수집] 시작 — ${userPool.size}명 대상")
            logMsg("🔄 [Step2] 매치 ID 수집 시작 — ${userPool.size}명 대상")
            discordNotifier.send("🔄 [Step2] 매치 ID 수집 시작 — ${userPool.size}명 대상")
            progress(2, "매치 ID 수집", "시작 — ${userPool.size}명 대상")
            val kst = ZoneId.of("Asia/Seoul")
            val startOfDay = targetDate.atStartOfDay(kst).toEpochSecond()
            val endOfDay = targetDate.plusDays(1).atStartOfDay(kst).toEpochSecond() - 1
            val matchIds = matchIdCollector.collect(userPool.map { it.puuid }, startOfDay, endOfDay)
            log.info("[Step2:매치 ID 수집] 완료 — ${elapsedSec(stepStart)}초 소요, 신규 ${matchIds.size}경기")
            logMsg("✅ [Step2] 매치 ID 수집 완료 — 신규 ${matchIds.size}경기, ${elapsedMin(stepStart)}")
            discordNotifier.send("✅ [Step2] 매치 ID 수집 완료 — 신규 ${matchIds.size}경기, ${elapsedMin(stepStart)}")
            progress(2, "매치 ID 수집", "완료 — 신규 ${matchIds.size}경기")

            // Step 3: 매치 상세 처리
            stepStart = System.currentTimeMillis()
            log.info("[Step3:매치 상세 처리] 시작 — ${matchIds.size}경기 대상")
            logMsg("🔄 [Step3] 매치 상세 처리 시작 — ${matchIds.size}경기 대상")
            discordNotifier.send("🔄 [Step3] 매치 상세 처리 시작 — ${matchIds.size}경기 대상")
            progress(3, "매치 상세 처리", "시작 — ${matchIds.size}경기 대상")
            val processResult = matchDetailProcessor.process(matchIds, puuidToTier, championKeyToIdMap, championNameNormalizer)
            log.info("[Step3:매치 상세 처리] 완료 — ${elapsedSec(stepStart)}초 소요")
            logMsg("✅ [Step3] 매치 상세 처리 완료 — 저장 ${processResult.savedCount}건, 리메이크 ${processResult.skippedRemake}, ${elapsedMin(stepStart)}")
            discordNotifier.send("✅ [Step3] 매치 상세 처리 완료 — 저장 ${processResult.savedCount}건, 리메이크 ${processResult.skippedRemake}, ${elapsedMin(stepStart)}")
            progress(3, "매치 상세 처리", "완료 — 저장 ${processResult.savedCount}건")

            // Step 4: 타임라인 분석 — 이전 실행이 중단되어 startPosition이 비어 있는
            // 동일 일자 매치를 복구 대상으로 합류시킨다 (Step 2 중복 제거로 영구 누락되는 것 방지)
            stepStart = System.currentTimeMillis()
            val recovery = matchDetailProcessor.recoverUnanalyzedMappings(
                Instant.ofEpochSecond(startOfDay),
                Instant.ofEpochSecond(endOfDay),
                processResult.junglersByMatch.keys
            )
            if (recovery.junglersByMatch.isNotEmpty()) {
                logMsg("♻️ [Step4] 이전 중단 매치 ${recovery.junglersByMatch.size}건 복구 대상 포함")
                discordNotifier.send("♻️ [Step4] 이전 중단 매치 ${recovery.junglersByMatch.size}건 복구 대상 포함")
            }
            val junglersByMatch = processResult.junglersByMatch + recovery.junglersByMatch
            log.info("[Step4:타임라인 분석] 시작 — ${junglersByMatch.size}경기 대상")
            logMsg("🔄 [Step4] 타임라인 분석 시작 — ${junglersByMatch.size}경기 대상")
            discordNotifier.send("🔄 [Step4] 타임라인 분석 시작 — ${junglersByMatch.size}경기 대상")
            progress(4, "타임라인 분석", "시작 — ${junglersByMatch.size}경기 대상")
            val timelineResult = timelineAnalyzer.analyze(junglersByMatch)
            log.info("[Step4:타임라인 분석] 완료 — ${elapsedSec(stepStart)}초 소요")
            logMsg("✅ [Step4] 타임라인 분석 완료 — 클리어 기록 ${timelineResult.clearRecordsCreated}건, ${elapsedMin(stepStart)}")
            discordNotifier.send("✅ [Step4] 타임라인 분석 완료 — 클리어 기록 ${timelineResult.clearRecordsCreated}건, ${elapsedMin(stepStart)}")
            progress(4, "타임라인 분석", "완료 — 클리어 기록 ${timelineResult.clearRecordsCreated}건")

            // Step 5: 통계 집계
            stepStart = System.currentTimeMillis()
            log.info("[Step5:통계 집계] 시작...")
            logMsg("🔄 [Step5] 통계 집계 시작...")
            discordNotifier.send("🔄 [Step5] 통계 집계 시작...")
            progress(5, "통계 집계", "시작...")
            // 이번 실행에서 데이터가 변경된 패치만 재집계 (전체 재집계는 데이터 증가에 비례해 메모리/시간 낭비)
            val targetPatches = processResult.patchVersions + recovery.patchVersions
            val statsResult = statsAggregator.aggregate(targetPatches)
            log.info("[Step5:통계 집계] 완료 — ${elapsedSec(stepStart)}초 소요")
            logMsg("✅ [Step5] 통계 집계 완료 — 통계 ${statsResult.statsCount}, 상성 ${statsResult.matchupCount}, 클리어 ${statsResult.clearStatsCount}, ${elapsedMin(stepStart)}")
            discordNotifier.send("✅ [Step5] 통계 집계 완료 — 통계 ${statsResult.statsCount}, 상성 ${statsResult.matchupCount}, 클리어 ${statsResult.clearStatsCount}, ${elapsedMin(stepStart)}")
            progress(5, "통계 집계", "완료 — 통계 ${statsResult.statsCount}, 상성 ${statsResult.matchupCount}")

            val totalElapsed = elapsedSec(pipelineStart)
            log.info("========================================")
            log.info("  파이프라인 완료 — 총 ${totalElapsed}초")
            log.info("  매치 기록: ${processResult.savedCount}건")
            log.info("  클리어 기록: ${timelineResult.clearRecordsCreated}건")
            log.info("  챔피언 통계: ${statsResult.statsCount}건")
            log.info("  상성 데이터: ${statsResult.matchupCount}건")
            log.info("  클리어 통계: ${statsResult.clearStatsCount}건")
            log.info("========================================")

            withContext(Dispatchers.IO) {
                runLog.status = PipelineRunLog.Status.SUCCESS
                runLog.userPoolSize = userPool.size
                runLog.matchCount = processResult.savedCount
                runLog.clearRecordCount = timelineResult.clearRecordsCreated
                runLog.finishedAt = Instant.now()
                pipelineRunLogJpaService.save(runLog)
            }

            logMsg("🎉 파이프라인 완료 — $targetDate (패치 $patchVersion), 총 ${totalElapsed / 60}분 ${totalElapsed % 60}초")
            discordNotifier.send(
                "🎉 **파이프라인 완료** — $targetDate (패치 $patchVersion)\n" +
                "• 매치: ${processResult.savedCount}건 / 클리어: ${timelineResult.clearRecordsCreated}건\n" +
                "• 통계: ${statsResult.statsCount} / 상성: ${statsResult.matchupCount} / 클리어통계: ${statsResult.clearStatsCount}\n" +
                "• 총 소요: ${totalElapsed / 60}분 ${totalElapsed % 60}초"
            )

            return PipelineResult(
                championSync = syncResult,
                userPoolSize = userPool.size,
                uniqueMatchIds = matchIds.size,
                processResult = processResult,
                timelineResult = timelineResult,
                statsResult = statsResult
            )
        } catch (e: Exception) {
            withContext(Dispatchers.IO) {
                runLog.status = PipelineRunLog.Status.FAILED
                runLog.errorMessage = e.message?.take(1000)
                runLog.finishedAt = Instant.now()
                pipelineRunLogJpaService.save(runLog)
            }
            logMsg("❌ 파이프라인 실패 — ${e.message?.take(200)}")
            discordNotifier.send(
                "❌ **파이프라인 실패** — $targetDate (패치 $patchVersion)\n" +
                "• 에러: ${e.message?.take(200)}"
            )
            throw e
        }
    }

    private fun elapsedSec(startMs: Long): Long = (System.currentTimeMillis() - startMs) / 1000

    private fun elapsedMin(startMs: Long): String {
        val sec = elapsedSec(startMs)
        return if (sec < 60) "${sec}초" else "${sec / 60}분 ${sec % 60}초"
    }
}
