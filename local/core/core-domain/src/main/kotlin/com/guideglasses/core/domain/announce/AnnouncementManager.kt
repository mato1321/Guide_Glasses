package com.guideglasses.core.domain.announce

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 全系統唯一的語音出口。
 *
 * 六個功能都會想說話，但使用者只有一雙耳朵。所有播報一律經過這裡排序，
 * 任何模組都不該自己持有 TextToSpeech 或 MediaPlayer —— 那正是舊專案
 * 三套播放器互相蓋台的成因。
 *
 * 純 Kotlin，時鐘由建構子注入，因此可完整以單元測試驗證。
 */
class AnnouncementManager(
    private val announcer: Announcer,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {

    private val queue = AnnouncementQueue()
    private val mutex = Mutex()

    /**
     * 目前這則播報的識別序號。
     *
     * [Announcer] 的完成回呼可能在該則播報早已被打斷之後才姍姍來遲。
     * 若不比對序號就直接取下一則，會造成佇列跳號 —— 使用者會漏聽一則訊息，
     * 而那則可能正是危險警示。
     */
    private var speakingToken: Long = 0L

    /** 使用者正在說話，見 [pauseForListening]。 */
    @Volatile
    private var listening = false

    /**
     * 聆聽期間送來、先存起來的一般播報，聆聽結束後補播。見 [holdWhileListening]。
     * 只在 [mutex] 內存取。
     */
    private val heldWhileListening = mutableListOf<HeldAnnouncement>()

    /**
     * 聆聽中來了危險警示時呼叫（在警示開始播之前）。
     *
     * 播報期間的聲音辨識會整段丟掉，危險警示一播，使用者那句話本來就聽不完整了；
     * 所以呼叫端（助理）應該藉這個機會結束這次聆聽、回到待命，
     * 而不是讓使用者講完後才聽到「聽不懂，請再說一次」。
     *
     * 在 [scope] 裡、[mutex] 外呼叫，可以在裡面呼叫 [resumeAfterListening]。
     */
    @Volatile
    var onCriticalDuringListening: (() -> Unit)? = null

    /** 提交一則播報。呼叫端不需等待，實際播報在 [scope] 中進行。 */
    fun announce(announcement: Announcement) {
        scope.launch { submit(announcement) }
    }

    /**
     * 使用者說了「我要說話」：立刻閉嘴、清空佇列，進入聆聽，直到 [resumeAfterListening]。
     *
     * 語音辨識在播報的那幾秒會把收到的聲音整段丟掉（不然會聽到自己），
     * 所以聆聽中只要有一句播報，使用者的話就被切成兩半。實機上持續偵測每 3–5 秒
     * 一句「就在眼前，行人」，辨識結果只剩「政策」（偵測）—— 一直「聽不懂，請再說一次」。
     *
     * 聆聽中送來的播報：
     * - **危險警示（[AnnouncementPriority.CRITICAL]）照常立刻播**，並通知
     *   [onCriticalDuringListening]。安全永遠比聽清楚重要（VOICE_FIRST_DESIGN P2、V6）。
     * - 其他播報先存起來，聆聽結束後依優先級補播；會過時的內容丟掉，見 [holdWhileListening]。
     */
    fun pauseForListening() {
        listening = true
        stopAll()
    }

    /** 聆聽結束（辨識完、失敗或取消），補播聆聽中存起來的播報，之後恢復正常。 */
    fun resumeAfterListening() {
        listening = false
        scope.launch { replayHeld() }
    }

    /** 使用者說「停」。清空佇列並立即靜音。 */
    fun stopAll() {
        scope.launch {
            mutex.withLock {
                queue.clear()
                heldWhileListening.clear()
                speakingToken++
            }
            announcer.stop()
        }
    }

    /**
     * 清除某個優先級以下的播報，保留更緊急的內容。
     * 例如導航結束時清掉導航提示，但正在播的危險警示要留著。
     */
    fun clearAtOrBelow(priority: AnnouncementPriority) {
        scope.launch {
            val stillSpeaking = mutex.withLock {
                val hadCurrent = queue.currentAnnouncement
                queue.clearAtOrBelow(priority)
                heldWhileListening.removeAll { it.announcement.priority.ordinal >= priority.ordinal }
                val kept = queue.currentAnnouncement
                if (hadCurrent != null && kept == null) speakingToken++
                kept != null
            }
            if (!stillSpeaking) announcer.stop()
        }
    }

    private suspend fun submit(announcement: Announcement) {
        if (listening) {
            if (announcement.priority != AnnouncementPriority.CRITICAL) {
                mutex.withLock { holdWhileListening(announcement) }
                return
            }
            // 危險警示插隊：先讓呼叫端結束聆聽，再照常播。
            onCriticalDuringListening?.invoke()
        }
        play(announcement)
    }

    /**
     * 聆聽中的一般播報要不要留到聽完再補播：
     * - [AnnouncementPriority.USER_RESPONSE]：使用者在等的答案，一定留。
     * - 其他：只留 [Announcement.resumable] 的（轉彎指示、長文朗讀）。不能續播的
     *   多半是持續偵測這類「當下狀態」，聽完再講已經過時。
     * - 同一個 dedupeKey 只留最新一則。
     *
     * 呼叫時必須持有 [mutex]。
     */
    private fun holdWhileListening(announcement: Announcement) {
        val keep = announcement.priority == AnnouncementPriority.USER_RESPONSE || announcement.resumable
        if (!keep) return
        announcement.dedupeKey?.let { key ->
            heldWhileListening.removeAll { it.announcement.dedupeKey == key }
        }
        if (heldWhileListening.size >= MAX_HELD) heldWhileListening.removeAt(0)
        heldWhileListening += HeldAnnouncement(announcement, now())
    }

    private suspend fun replayHeld() {
        val toReplay = mutex.withLock {
            if (listening) return@withLock emptyList()
            val nowMillis = now()
            val fresh = heldWhileListening.filter { held ->
                held.announcement.priority != AnnouncementPriority.NAVIGATION ||
                    nowMillis - held.heldAtMillis <= NAVIGATION_STALE_MILLIS
            }
            heldWhileListening.clear()
            // 依優先級補播；同級維持原本先後順序（sortedBy 是穩定排序）。
            fresh.sortedBy { it.announcement.priority.ordinal }.map { it.announcement }
        }
        toReplay.forEach { play(it) }
    }

    private suspend fun play(announcement: Announcement) {
        val started = mutex.withLock {
            when (val outcome = queue.submit(announcement, now())) {
                is AnnouncementQueue.SubmitOutcome.Speaking -> {
                    speakingToken++
                    outcome
                }

                AnnouncementQueue.SubmitOutcome.Queued,
                AnnouncementQueue.SubmitOutcome.Suppressed,
                -> null
            }
        } ?: return

        // 有東西被打斷時先讓 announcer 閉嘴，避免兩句話疊在一起。
        if (started.interrupted != null) {
            announcer.stop()
        }
        speakNow(started.announcement, speakingToken)
    }

    private fun speakNow(announcement: Announcement, token: Long) {
        announcer.speak(announcement) {
            scope.launch { onSpeakFinished(token) }
        }
    }

    private suspend fun onSpeakFinished(token: Long) {
        val next = mutex.withLock {
            // 這則早就被打斷了，它的完成回呼不該推動佇列。
            if (token != speakingToken) return@withLock null
            queue.onCompleted()?.also { speakingToken++ }
        } ?: return

        speakNow(next, speakingToken)
    }

    private data class HeldAnnouncement(val announcement: Announcement, val heldAtMillis: Long)

    companion object {
        /** 聆聽中存起來的導航提示超過這個時間就不補播 —— 位置已經變了。 */
        const val NAVIGATION_STALE_MILLIS: Long = 10_000L

        /** 最多存幾則，避免異常長的聆聽累積一大串。 */
        const val MAX_HELD: Int = 8
    }
}
