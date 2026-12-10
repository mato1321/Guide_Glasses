package com.guideglasses.core.domain.announce

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnnouncementManagerTest {

    /**
     * 假的語音輸出。刻意手動控制「播完」的時機，
     * 才能測到真實世界中「回呼比打斷還晚到」的競態。
     */
    private class FakeAnnouncer : Announcer {

        val spoken = mutableListOf<String>()
        var stopCount = 0
        private var pendingDone: (() -> Unit)? = null

        override var isSpeaking: Boolean = false
            private set

        override fun speak(announcement: Announcement, onDone: () -> Unit) {
            spoken += announcement.text
            isSpeaking = true
            pendingDone = onDone
        }

        override fun stop() {
            stopCount++
            isSpeaking = false
        }

        override fun shutdown() = Unit

        /** 模擬目前這則播報自然播完。 */
        fun finishCurrent() {
            val done = pendingDone ?: return
            pendingDone = null
            isSpeaking = false
            done()
        }

        /**
         * 模擬「已經被打斷、卻延遲送達」的完成回呼。
         * 真實的 TextToSpeech.UtteranceProgressListener 就會這樣。
         */
        fun deliverStaleCallback(done: () -> Unit) = done()

        fun captureCurrentCallback(): (() -> Unit)? = pendingDone
    }

    private fun announcement(
        text: String,
        priority: AnnouncementPriority,
        dedupeKey: String? = null,
        resumable: Boolean = false,
    ) = Announcement(text, priority, dedupeKey, resumable = resumable)

    @Test
    fun `提交後會實際發聲`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.announce(announcement("前方有車", AnnouncementPriority.CRITICAL))

        assertThat(announcer.spoken).containsExactly("前方有車")
    }

    @Test
    fun `危險警示會先讓目前的播報閉嘴再開口`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.announce(announcement("很長的文件內容", AnnouncementPriority.AMBIENT))
        assertThat(announcer.stopCount).isEqualTo(0)

        manager.announce(announcement("停，右方有車", AnnouncementPriority.CRITICAL))

        assertThat(announcer.stopCount).isEqualTo(1)
        assertThat(announcer.spoken).containsExactly("很長的文件內容", "停，右方有車").inOrder()
    }

    @Test
    fun `播完一則會自動接著播佇列中的下一則`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.announce(announcement("第一則", AnnouncementPriority.NAVIGATION))
        manager.announce(announcement("第二則", AnnouncementPriority.NAVIGATION))
        assertThat(announcer.spoken).containsExactly("第一則")

        announcer.finishCurrent()

        assertThat(announcer.spoken).containsExactly("第一則", "第二則").inOrder()
    }

    @Test
    fun `過期的完成回呼不會讓佇列跳號`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        // 長文開始播，抓住它的完成回呼。
        manager.announce(
            announcement("長篇文件", AnnouncementPriority.AMBIENT, resumable = true),
        )
        val staleCallback = announcer.captureCurrentCallback()!!

        // 危險警示把它打斷。
        manager.announce(announcement("危險", AnnouncementPriority.CRITICAL))
        assertThat(announcer.spoken).containsExactly("長篇文件", "危險").inOrder()

        // 長文那則遲來的完成回呼現在才送達 —— 不該推動佇列。
        announcer.deliverStaleCallback(staleCallback)

        assertThat(announcer.spoken).containsExactly("長篇文件", "危險").inOrder()

        // 危險警示自己播完之後，長文才應該續播。
        announcer.finishCurrent()

        assertThat(announcer.spoken)
            .containsExactly("長篇文件", "危險", "長篇文件").inOrder()
    }

    @Test
    fun `說停會清空佇列並靜音`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.announce(announcement("正在播", AnnouncementPriority.AMBIENT))
        manager.announce(announcement("排隊中", AnnouncementPriority.AMBIENT))

        manager.stopAll()

        assertThat(announcer.stopCount).isEqualTo(1)
        assertThat(announcer.spoken).containsExactly("正在播")
    }

    @Test
    fun `說停之後遲來的回呼不會讓被清掉的內容復活`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.announce(announcement("正在播", AnnouncementPriority.AMBIENT))
        manager.announce(announcement("排隊中", AnnouncementPriority.AMBIENT))
        val staleCallback = announcer.captureCurrentCallback()!!

        manager.stopAll()

        announcer.deliverStaleCallback(staleCallback)

        assertThat(announcer.spoken).containsExactly("正在播")
    }

    @Test
    fun `去抖動在管理層一樣生效`() = runTest {
        val announcer = FakeAnnouncer()
        var clock = 0L
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { clock }

        manager.announce(
            announcement("前方是王老師", AnnouncementPriority.USER_RESPONSE, dedupeKey = "face:王老師"),
        )
        announcer.finishCurrent()

        clock = 3_000L
        manager.announce(
            announcement("前方是王老師", AnnouncementPriority.USER_RESPONSE, dedupeKey = "face:王老師"),
        )

        assertThat(announcer.spoken).containsExactly("前方是王老師")
    }

    @Test
    fun `clearAtOrBelow 保留更高優先級且不誤觸靜音`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.announce(announcement("危險警示", AnnouncementPriority.CRITICAL))
        manager.announce(announcement("導航提示", AnnouncementPriority.NAVIGATION))

        manager.clearAtOrBelow(AnnouncementPriority.NAVIGATION)

        // 危險警示還在播，不該被靜音。
        assertThat(announcer.stopCount).isEqualTo(0)

        announcer.finishCurrent()

        // 導航提示已被清掉，不會接著播。
        assertThat(announcer.spoken).containsExactly("危險警示")
    }

    @Test
    fun `聆聽時立刻閉嘴，一般播報先不出聲`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.announce(announcement("公車方案很長的說明", AnnouncementPriority.USER_RESPONSE))
        manager.announce(announcement("排隊中的導航提示", AnnouncementPriority.NAVIGATION))

        manager.pauseForListening()
        assertThat(announcer.stopCount).isEqualTo(1)

        manager.announce(announcement("聆聽中的回答", AnnouncementPriority.USER_RESPONSE))
        manager.announce(announcement("聆聽中的朗讀", AnnouncementPriority.AMBIENT, resumable = true))
        announcer.finishCurrent()

        assertThat(announcer.spoken).containsExactly("公車方案很長的說明")
    }

    @Test
    fun `聆聽中危險警示照常立刻播出（P2）`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.pauseForListening()
        manager.announce(announcement("正前方，就在眼前，行人", AnnouncementPriority.CRITICAL))

        // 沒有任何延遲（虛擬時間沒前進）就已經在播 —— 符合 V6 的 300 ms。
        assertThat(currentTime).isEqualTo(0L)
        assertThat(announcer.spoken).containsExactly("正前方，就在眼前，行人")
    }

    @Test
    fun `聆聽中來危險警示會通知呼叫端，而且在開口之前`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }
        val spokenWhenNotified = mutableListOf<List<String>>()
        manager.onCriticalDuringListening = { spokenWhenNotified += announcer.spoken.toList() }

        manager.announce(announcement("沒在聽時的危險", AnnouncementPriority.CRITICAL))
        announcer.finishCurrent()
        assertThat(spokenWhenNotified).isEmpty()

        manager.pauseForListening()
        manager.announce(announcement("聆聽中的危險", AnnouncementPriority.CRITICAL))

        assertThat(spokenWhenNotified).containsExactly(listOf("沒在聽時的危險"))
        assertThat(announcer.spoken.last()).isEqualTo("聆聽中的危險")
    }

    @Test
    fun `通知裡結束聆聽，存起來的回答排在危險警示後面`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }
        manager.onCriticalDuringListening = { manager.resumeAfterListening() }

        manager.pauseForListening()
        manager.announce(announcement("你問題的回答", AnnouncementPriority.USER_RESPONSE))
        manager.announce(announcement("車子靠近", AnnouncementPriority.CRITICAL))

        assertThat(announcer.spoken).containsExactly("車子靠近")
        announcer.finishCurrent()
        assertThat(announcer.spoken).containsExactly("車子靠近", "你問題的回答").inOrder()
    }

    @Test
    fun `聆聽結束後依優先級補播存起來的播報`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.pauseForListening()
        manager.announce(announcement("朗讀第二段", AnnouncementPriority.AMBIENT, resumable = true))
        manager.announce(announcement("前方路口右轉", AnnouncementPriority.NAVIGATION, resumable = true))
        manager.announce(announcement("你問題的回答", AnnouncementPriority.USER_RESPONSE))
        manager.resumeAfterListening()

        announcer.finishCurrent()
        announcer.finishCurrent()

        assertThat(announcer.spoken)
            .containsExactly("你問題的回答", "前方路口右轉", "朗讀第二段").inOrder()
    }

    @Test
    fun `聆聽中不能續播的狀態播報不補播`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.pauseForListening()
        manager.announce(announcement("前方兩公尺，行人", AnnouncementPriority.NAVIGATION))
        manager.announce(announcement("左前方有椅子", AnnouncementPriority.AMBIENT))
        manager.resumeAfterListening()

        assertThat(announcer.spoken).isEmpty()
    }

    @Test
    fun `聆聽太久，存起來的導航提示過期就丟掉`() = runTest {
        val announcer = FakeAnnouncer()
        var clock = 0L
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { clock }

        manager.pauseForListening()
        manager.announce(announcement("前方路口右轉", AnnouncementPriority.NAVIGATION, resumable = true))
        manager.announce(announcement("你問題的回答", AnnouncementPriority.USER_RESPONSE))
        clock += AnnouncementManager.NAVIGATION_STALE_MILLIS + 1
        manager.resumeAfterListening()
        announcer.finishCurrent()

        assertThat(announcer.spoken).containsExactly("你問題的回答")
    }

    @Test
    fun `聆聽中同一個 dedupeKey 只補播最新一則`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.pauseForListening()
        manager.announce(announcement("還有 50 公尺右轉", AnnouncementPriority.NAVIGATION, "turn", resumable = true))
        manager.announce(announcement("還有 20 公尺右轉", AnnouncementPriority.NAVIGATION, "turn", resumable = true))
        manager.resumeAfterListening()
        announcer.finishCurrent()

        assertThat(announcer.spoken).containsExactly("還有 20 公尺右轉")
    }

    @Test
    fun `聆聽中說停會丟掉存起來的播報`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.pauseForListening()
        manager.announce(announcement("你問題的回答", AnnouncementPriority.USER_RESPONSE))
        manager.stopAll()
        manager.resumeAfterListening()

        assertThat(announcer.spoken).isEmpty()
    }

    @Test
    fun `聆聽結束後新的播報照常`() = runTest {
        val announcer = FakeAnnouncer()
        val manager = AnnouncementManager(announcer, CoroutineScope(UnconfinedTestDispatcher(testScheduler))) { 0L }

        manager.pauseForListening()
        manager.resumeAfterListening()
        manager.announce(announcement("你問題的回答", AnnouncementPriority.USER_RESPONSE))

        assertThat(announcer.spoken).containsExactly("你問題的回答")
    }
}
