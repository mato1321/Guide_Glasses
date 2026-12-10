package com.guideglasses.di

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import com.guideglasses.BuildConfig
import com.guideglasses.ai.agent.OfflineLlmIntentGateway
import com.guideglasses.ai.agent.RemoteLlmIntentGateway
import com.guideglasses.ai.speech.AndroidSpeechRecognitionGateway
import com.guideglasses.ai.speech.AndroidTtsAnnouncer
import com.guideglasses.ai.asr.SherpaSpeechRecognitionGateway
import com.guideglasses.ai.asr.SherpaWakeWordDetector
import com.guideglasses.ai.tts.SherpaOfflineTtsAnnouncer
import com.guideglasses.ai.face.MlKitFaceDetector
import com.guideglasses.ai.face.RemoteFaceIdentification
import com.guideglasses.ai.face.TfLiteFaceEmbedder
import com.guideglasses.ai.ocr.MlKitTextRecognizer
import com.guideglasses.glasses.camerax.CameraXFrameSource
import com.guideglasses.glasses.sensors.AndroidMotionSensorGateway
import com.guideglasses.core.common.DispatcherProvider
import com.guideglasses.core.domain.announce.Announcement
import com.guideglasses.di.ApiKeyInterceptor.Companion.withApiKey
import com.guideglasses.di.BackendRedirectInterceptor.Companion.withBackendRedirect
import com.guideglasses.core.domain.announce.AnnouncementManager
import com.guideglasses.core.domain.announce.AnnouncementPriority
import com.guideglasses.core.domain.announce.Announcer
import com.guideglasses.core.domain.announce.FallbackAnnouncer
import com.guideglasses.core.domain.announce.LogOnlyAnnouncer
import com.guideglasses.core.domain.assistant.ConversationHistory
import com.guideglasses.core.domain.assistant.IntentRouter
import com.guideglasses.core.domain.assistant.LlmIntentGateway
import com.guideglasses.core.domain.assistant.LocalCommandMatcher
import com.guideglasses.core.domain.glasses.CameraSelfTestUseCase
import com.guideglasses.core.database.PersonStorageFactory
import com.guideglasses.core.domain.face.FaceDetector
import com.guideglasses.core.domain.face.CompositeFaceIdentification
import com.guideglasses.core.domain.face.FaceEmbedder
import com.guideglasses.core.domain.face.FaceIdentificationStrategy
import com.guideglasses.core.domain.face.OnDeviceFaceIdentification
import com.guideglasses.core.domain.face.IdentifyPersonUseCase
import com.guideglasses.core.domain.face.PersonRepository
import com.guideglasses.core.domain.face.RegisterFaceUseCase
import com.guideglasses.core.domain.face.PhotoSource
import com.guideglasses.core.domain.face.SyncPeopleUseCase
import com.guideglasses.ai.face.HttpPhotoSource
import com.guideglasses.ai.face.OnnxFaceEmbedder
import com.guideglasses.core.domain.translate.TargetLanguage
import com.guideglasses.core.domain.readiness.ReadinessCheckUseCase
import com.guideglasses.core.domain.translate.PrepareLanguagesUseCase
import com.guideglasses.core.domain.translate.TranslateUseCase
import com.guideglasses.core.domain.translate.Translator
import com.guideglasses.ai.translate.MlKitTranslator
import com.guideglasses.core.domain.glasses.FrameSource
import com.guideglasses.core.domain.motion.MotionSensorGateway
import com.guideglasses.core.domain.obstacle.DetectObstaclesUseCase
import com.guideglasses.core.domain.obstacle.ObstacleDetector
import com.guideglasses.core.domain.obstacle.WatchObstaclesUseCase
import com.guideglasses.ai.vision.YoloObstacleDetector
import com.guideglasses.core.domain.obstacle.AutoWatchObstaclesUseCase
import com.guideglasses.core.domain.ocr.ReadTextUseCase
import com.guideglasses.core.domain.ocr.SpeechSegmenter
import com.guideglasses.core.domain.ocr.TextRecognizer
import com.guideglasses.core.domain.speech.SpeechRecognitionGateway
import com.guideglasses.core.domain.speech.WakeWordDetector
import com.guideglasses.core.domain.bus.BusOcrGateway
import com.guideglasses.core.domain.bus.BusPlanningGateway
import com.guideglasses.core.domain.bus.BusStopTarget
import com.guideglasses.core.domain.bus.ConfirmBusUseCase
import com.guideglasses.core.domain.bus.PlanBusRouteUseCase
import com.guideglasses.core.domain.navigation.LocationProvider
import com.guideglasses.core.domain.navigation.NavigateWalkingUseCase
import com.guideglasses.core.domain.navigation.WalkingRouteGateway
import com.guideglasses.ai.navigation.GlassesGpsLocationProvider
import com.guideglasses.ai.navigation.HttpBusOcrGateway
import com.guideglasses.ai.navigation.HttpBusPlanningGateway
import com.guideglasses.ai.navigation.HttpWalkingRouteGateway
import com.guideglasses.ai.navigation.PhoneCompanionLocationProvider
import com.guideglasses.ai.navigation.PhoneHotspotAddress
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AssistantModule {

    /**
     * 播報要活得比任何畫面久 —— 使用者可能在導航途中切到別的 App，
     * 危險警示仍然必須播出來。因此用 application 層級的 scope，
     * 不綁 ViewModel 生命週期。
     */
    @Provides
    @Singleton
    fun provideAnnouncementScope(dispatchers: DispatcherProvider): CoroutineScope =
        CoroutineScope(SupervisorJob() + dispatchers.main)

    /**
     * 語音輸出的候選鏈，依序嘗試直到有一個真的能出聲。
     *
     * | 順位 | 實作 | 什麼時候輪到它 |
     * |---|---|---|
     * | 1 | [AndroidTtsAnnouncer] | 一般 Android 手機。系統引擎最省資源，也支援多語言 |
     * | 2 | [SherpaOfflineTtsAnnouncer] | **Rokid Glasses 走這條**。APK 內建 VITS 模型，只有中文 |
     * | 3 | [LogOnlyAnnouncer] | 前兩個都失敗。**不會有聲音**，只把該唸的話寫進 log |
     *
     * 之所以需要這條鏈，是因為 Rokid Glasses 上 `TextToSpeech` 綁定失敗
     * （`System service is not available!`），系統上唯一的引擎是一個沒有任何
     * 語音來源的第三方 App。同一份 APK 要同時能在手機與眼鏡上跑，就不能寫死。
     *
     * 順序是刻意的：手機上系統引擎既省資源又支援多語言，沒理由背著自己的模型跑；
     * 眼鏡上第 1 順位永遠不可用，自然落到第 2。
     *
     * 見 `docs/DEVICE_FINDINGS.md` §8 與 `ai/ai-tts-offline/README.md`。
     */
    @Provides
    @Singleton
    fun provideAnnouncer(@ApplicationContext context: Context): Announcer =
        FallbackAnnouncer(
            candidates = listOf(
                AndroidTtsAnnouncer(context),
                SherpaOfflineTtsAnnouncer(context) { ok ->
                    Log.i("TtsAnnouncer", if (ok) "離線 TTS 就緒" else "離線 TTS 不可用")
                },
                LogOnlyAnnouncer { announcement ->
                    // 眼鏡上沒有 STT 也沒有 TTS，這行是目前唯一的觀察手段：
                    //   adb logcat -d | grep TtsAnnouncer
                    Log.w("TtsAnnouncer", "無可用語音，本來要唸：${announcement.text}")
                },
            ),
            onFailure = { announcer, error ->
                Log.e("TtsAnnouncer", "${announcer::class.simpleName} 播報失敗", error)
            },
        )

    @Provides
    @Singleton
    fun provideAnnouncementManager(
        announcer: Announcer,
        scope: CoroutineScope,
    ): AnnouncementManager = AnnouncementManager(announcer, scope)

    /**
     * 語音輸入。手機用系統服務，眼鏡用 APK 內建的離線引擎。
     *
     * Rokid Glasses 上**完全沒有任何 `RecognitionService`**
     * （`docs/DEVICE_FINDINGS.md` §3），所以 `SpeechRecognizer` 那條路
     * 在眼鏡上永遠不可用，只能改用內建模型。
     *
     * 這裡在建構時就決定用哪個，而不是像播報那樣每次重挑 ——
     * `SpeechRecognizer.isRecognitionAvailable()` 讀的是系統上有沒有裝
     * 對應服務，那不會在執行期改變。
     */
    @Provides
    @Singleton
    fun provideSpeechGateway(
        @ApplicationContext context: Context,
        announcer: Announcer,
    ): SpeechRecognitionGateway {
        val system = AndroidSpeechRecognitionGateway(context)
        if (system.isAvailable) {
            Log.i("SpeechGateway", "使用系統語音辨識")
            return system
        }

        system.shutdown()
        Log.i("SpeechGateway", "系統沒有語音辨識服務，改用 APK 內建的離線引擎")
        // 把播報狀態接進去 —— 眼鏡的喇叭與麥克風只隔幾公分，
        // 不擋掉播報期間的音訊，助理會聽到自己講的指令詞而自問自答。
        // 預載：說「我要說話」時模型已經在記憶體裡，不必等 6 秒，見 preload。
        return SherpaSpeechRecognitionGateway(context) { announcer.isSpeaking }.also { it.preload() }
    }

    /**
     * 喚醒詞偵測。
     *
     * 與語音辨識分開是刻意的：兩者用不同的模型解決不同的問題 ——
     * 辨識要把任意句子轉成文字，喚醒只要判斷「有沒有出現這個詞」。
     * 後者的模型小得多（4.6MB vs 26MB），才能一直開著而不跟語音合成搶 CPU。
     */
    @Provides
    @Singleton
    fun provideWakeWordDetector(
        @ApplicationContext context: Context,
        announcementManager: AnnouncementManager,
    ): WakeWordDetector = SherpaWakeWordDetector(
        context,
        // 麥克風被靜音時系統不報錯，不說出來使用者只會覺得「講了沒反應」。
        onMicrophoneSilenced = { silenced ->
            if (silenced) {
                announcementManager.announce(
                    Announcement(
                        text = micSilencedMessage(context),
                        priority = AnnouncementPriority.USER_RESPONSE,
                        dedupeKey = "microphone-silenced",
                        dedupeWindowMillis = 60_000L,
                    ),
                )
            }
        },
    )

    /**
     * 麥克風被靜音的兩種原因，要講對，使用者才知道該處理哪一個。
     *
     * 眼鏡實測：背景限制沒解除時（YodaOS 預設每個第三方 App 都是
     * `RUN_ANY_IN_BACKGROUND: ignore`），螢幕一暗前景服務就被降級、
     * 行程失去麥克風能力（procState 10、capability `----`），錄音全被靜音 ——
     * 這時說「其他程式占用」會讓人去找一個不存在的程式。
     */
    private fun micSilencedMessage(context: Context): String {
        val restricted = context.getSystemService(ActivityManager::class.java)
            ?.isBackgroundRestricted ?: false
        return if (restricted) MESSAGE_MIC_BACKGROUND_RESTRICTED else MESSAGE_MIC_SILENCED
    }

    private const val MESSAGE_MIC_SILENCED =
        "麥克風被其他程式占用，現在聽不到語音指令。請關掉其他版本的導盲眼鏡"

    private const val MESSAGE_MIC_BACKGROUND_RESTRICTED =
        "這個版本被系統限制在背景執行，螢幕關閉後聽不到語音指令。請在電腦上解除背景限制"

    /**
     * 未設定 BFF 位址時退回離線閘道。
     *
     * 這是刻意的設計：後端還沒建好時 App 仍然完全可用 ——
     * 本地快捷指令（停 / 前面有什麼 / 這是誰 / 唸給我聽）不需要網路。
     *
     * 設定方式：在 local.properties 或 ~/.gradle/gradle.properties 加入
     *   guideglasses.cloudflare.llmEndpoint=https://your-bff.run.app/route
     */
    @Provides
    @Singleton
    fun provideLlmGateway(backendUrl: BackendUrlOverride): LlmIntentGateway {
        val endpoint = BuildConfig.LLM_ENDPOINT
        return if (endpoint.isBlank()) {
            OfflineLlmIntentGateway()
        } else {
            RemoteLlmIntentGateway(endpoint, RemoteLlmIntentGateway.defaultClient().withApiKey(BuildConfig.API_KEY).withBackendRedirect(backendUrl))
        }
    }

    @Provides
    @Singleton
    fun provideConversationHistory(): ConversationHistory = ConversationHistory()

    @Provides
    @Singleton
    fun provideIntentRouter(
        llmGateway: LlmIntentGateway,
        history: ConversationHistory,
    ): IntentRouter = IntentRouter(LocalCommandMatcher(), llmGateway, history)

    /**
     * 影像來源。
     *
     * Rokid Glasses 執行 Android 12，標準 CameraX 直接可用 —— 不需要 CXR SDK。
     * 同一個實作在手機上也能跑，眼鏡不在手邊照樣能開發。
     */
    @Provides
    @Singleton
    fun provideFrameSource(@ApplicationContext context: Context): FrameSource =
        CameraXFrameSource(context)

    @Provides
    @Singleton
    fun provideCameraSelfTest(frameSource: FrameSource): CameraSelfTestUseCase =
        CameraSelfTestUseCase(frameSource)

    /**
     * 端側 OCR。
     *
     * bundled ML Kit 中文模型隨 APK 安裝，不依賴 Google Play Services ——
     * Rokid Glasses 是否預裝 Play Services 無法確認，這樣最保險。
     */
    @Provides
    @Singleton
    fun provideTextRecognizer(): TextRecognizer = MlKitTextRecognizer()

    @Provides
    @Singleton
    fun provideReadTextUseCase(
        frameSource: FrameSource,
        recognizer: TextRecognizer,
    ): ReadTextUseCase = ReadTextUseCase(
        frameSource = frameSource,
        onDeviceRecognizer = recognizer,
        // 雲端 fallback 需要 BFF，目前不存在。端側結果不佳時會直接沿用，
        // 有東西總比沒有好。
        cloudRecognizer = null,
        segmenter = SpeechSegmenter(),
    )

    // ===== 翻譯 =====

    /**
     * 端側翻譯。
     *
     * 和 OCR 不同，翻譯的語言包**沒有 bundled 版** —— ML Kit 一律在執行期
     * 下載（每種語言約 30MB）。首次使用某語言需要網路，之後完全離線。
     * 只下載使用者實際要的語言，不預先抓十種塞滿 2GB RAM 的裝置。
     */
    @Provides
    @Singleton
    fun provideTranslator(): Translator = MlKitTranslator()

    @Provides
    @Singleton
    fun provideTranslateUseCase(translator: Translator): TranslateUseCase =
        TranslateUseCase(
            translator = translator,
            // 沒有 BFF 時抽不出「翻成日文」的語言參數，但本地已能解析固定說法；
            // 真的都解析不到才用英文 —— 語言包最小，且最可能是溝通對象的語言。
            defaultTarget = TargetLanguage.DEFAULT,
        )

    /**
     * 預先下載語言包。
     *
     * 眼鏡沒有 SIM，出門就沒網路。翻譯的語言包必須事前抓好，
     * 否則到了戶外會發現翻譯不能用。
     */
    @Provides
    @Singleton
    fun providePrepareLanguagesUseCase(translator: Translator): PrepareLanguagesUseCase =
        PrepareLanguagesUseCase(translator)

    // ===== 出門前檢查 =====

    /**
     * 回答「現在拔掉網路，還有哪些功能能用」。
     *
     * 實測最常見的失敗不是程式壞掉，而是忘記同步人臉或下載語言包就出門。
     */
    @Provides
    @Singleton
    fun provideReadinessCheckUseCase(
        embedder: FaceEmbedder,
        people: PersonRepository,
        translator: Translator,
        photoSource: PhotoSource,
    ): ReadinessCheckUseCase = ReadinessCheckUseCase(
        embedder = embedder,
        people = people,
        translator = translator,
        photoSource = photoSource,
    )

    // ===== 人臉辨識 =====

    @Provides
    @Singleton
    fun provideFaceDetector(): FaceDetector = MlKitFaceDetector()

    /**
     * 人臉特徵抽取。
     *
     * **需要模型檔才能運作** —— 見 `ai/ai-face/src/main/assets/README.md`。
     * 沒有模型時兩者的 isAvailable 都是 false，辨識自動退回遠端後端，
     * 其他功能不受影響。
     *
     * ONNX 優先：InsightFace 匯出的 `.onnx` 可以**直接執行不需轉檔**。
     * 轉成 tflite 要做 NCHW→NHWC 重排，弄錯不會報錯只會安靜地認不出人 ——
     * 少一次轉換就少一個出錯的機會。
     */
    @Provides
    @Singleton
    fun provideFaceEmbedder(@ApplicationContext context: Context): FaceEmbedder {
        val onnx = OnnxFaceEmbedder(context)
        return if (onnx.isAvailable) onnx else TfLiteFaceEmbedder(context)
    }

    // ===== 人臉同步 =====

    /**
     * 註冊工具的照片來源。
     *
     * 眼鏡無法自行註冊（語音抽人名需要 BFF），所以人是在瀏覽器上建檔的。
     * 位址設定方式：啟動 `tools/face_enroll_server.py`，它會印出要貼哪一行。
     */
    @Provides
    @Singleton
    fun providePhotoSource(): PhotoSource = HttpPhotoSource(BuildConfig.PHOTO_ENDPOINT)

    @Provides
    @Singleton
    fun provideSyncPeopleUseCase(
        photoSource: PhotoSource,
        detector: FaceDetector,
        embedder: FaceEmbedder,
        repository: PersonRepository,
    ): SyncPeopleUseCase = SyncPeopleUseCase(
        photoSource = photoSource,
        detector = detector,
        embedder = embedder,
        repository = repository,
    )

    /** 人臉資料只存在裝置上，且特徵向量以 Keystore 金鑰加密。 */
    @Provides
    @Singleton
    fun providePersonRepository(@ApplicationContext context: Context): PersonRepository =
        PersonStorageFactory.create(context)

    /**
     * 人臉辨識策略：端側優先，遠端備援。
     *
     * 端側需要 .tflite 模型檔；沒有模型時自動改走遠端（團隊既有的
     * InsightFace 後端），所以**放不放模型都能運作**。
     *
     * 遠端位址設定方式（與 LLM 相同）：在 local.properties 或
     * ~/.gradle/gradle.properties 加入
     *   guideglasses.cloudflare.faceEndpoint=http://192.168.1.100:8000/recognize
     */
    @Provides
    @Singleton
    fun provideFaceIdentification(
        embedder: FaceEmbedder,
        repository: PersonRepository,
        backendUrl: BackendUrlOverride,
    ): FaceIdentificationStrategy = CompositeFaceIdentification(
        listOfNotNull(
            OnDeviceFaceIdentification(embedder, repository),
            BuildConfig.FACE_ENDPOINT
                .takeIf { it.isNotBlank() }
                ?.let { RemoteFaceIdentification(it, RemoteFaceIdentification.defaultClient().withApiKey(BuildConfig.API_KEY).withBackendRedirect(backendUrl)) },
        ),
    )

    @Provides
    @Singleton
    fun provideIdentifyPersonUseCase(
        frameSource: FrameSource,
        detector: FaceDetector,
        identification: FaceIdentificationStrategy,
    ): IdentifyPersonUseCase = IdentifyPersonUseCase(
        frameSource = frameSource,
        detector = detector,
        identification = identification,
    )

    @Provides
    @Singleton
    fun provideRegisterFaceUseCase(
        frameSource: FrameSource,
        detector: FaceDetector,
        embedder: FaceEmbedder,
        repository: PersonRepository,
    ): RegisterFaceUseCase = RegisterFaceUseCase(
        frameSource = frameSource,
        detector = detector,
        embedder = embedder,
        repository = repository,
    )

    // ===== 障礙物偵測 =====

    /**
     * 端側障礙物偵測。
     *
     * 模型是團隊自己訓練的 YOLOv8n-seg（8 類，`data.yaml`），隨 APK 附上於
     * `ai/ai-vision/src/main/assets/obstacle_yolov8.onnx`。沒有模型檔時
     * `isAvailable` 為 false，UseCase 會播報「功能不可用」而不是靜默失敗。
     */
    @Provides
    @Singleton
    fun provideObstacleDetector(@ApplicationContext context: Context): ObstacleDetector =
        YoloObstacleDetector(context)

    @Provides
    @Singleton
    fun provideDetectObstaclesUseCase(
        frameSource: FrameSource,
        detector: ObstacleDetector,
    ): DetectObstaclesUseCase = DetectObstaclesUseCase(
        frameSource = frameSource,
        detector = detector,
    )

    /**
     * 持續障礙物偵測。
     *
     * 與 [DetectObstaclesUseCase]（問一次拍一張）共用同一個 [ObstacleDetector]
     * 與 [FrameSource]，差別只在它用串流、開著就一直跑。相機串流只綁定一次，
     * 所以不會每次都付冷啟動的成本（見 `docs/DEVICE_FINDINGS.md` §18 的 930ms）。
     */
    @Provides
    @Singleton
    fun provideWatchObstaclesUseCase(
        frameSource: FrameSource,
        detector: ObstacleDetector,
    ): WatchObstaclesUseCase = WatchObstaclesUseCase(
        frameSource = frameSource,
        detector = detector,
    )

    @Provides
    @Singleton
    fun provideAutoWatchObstaclesUseCase(
        motionSensors: MotionSensorGateway,
        watchObstacles: WatchObstaclesUseCase,
    ): AutoWatchObstaclesUseCase = AutoWatchObstaclesUseCase(
        motionSensors = motionSensors,
        watchObstacles = watchObstacles,
    )


    // ===== 導航／公車 =====

    /**
     * 定位來源：裝置本身有 GPS 就直接用，沒有才退回手機 companion 轉傳。
     *
     * 眼鏡實測沒有 GPS（`docs/DEVICE_FINDINGS.md` A10），目前一定會落到
     * [PhoneCompanionLocationProvider]；但在一般手機上單機測試、或未來
     * 換到有 GPS 的裝置時，[GlassesGpsLocationProvider.isAvailable] 會是
     * true，完全不需要另外裝手機 companion —— 這正是把「有沒有 GPS」
     * 從架構問題降級成 DI 綁定的目的，見 `core-domain/navigation/LocationProvider.kt`。
     */
    @Provides
    @Singleton
    fun provideLocationProvider(@ApplicationContext context: Context, backendUrl: BackendUrlOverride): LocationProvider {
        val onDevice = GlassesGpsLocationProvider(context)
        if (onDevice.isAvailable) return onDevice

        // 先直接問手機（眼鏡連著手機熱點時，預設閘道就是手機），失敗才經由後端。
        val hotspot = PhoneHotspotAddress(context)
        return PhoneCompanionLocationProvider(
            endpoint = BuildConfig.BUS_API_ENDPOINT,
            client = PhoneCompanionLocationProvider.defaultClient().withApiKey(BuildConfig.API_KEY).withBackendRedirect(backendUrl),
            directEndpoint = {
                BuildConfig.PHONE_LOCATION_ENDPOINT.ifBlank {
                    hotspot.gatewayHost()?.let { "http://$it:${BuildConfig.PHONE_DIRECT_PORT}" }.orEmpty()
                }
            },
            // 手機的直連伺服器與後端用同一把金鑰。
            directClient = PhoneCompanionLocationProvider.directDefaultClient().withApiKey(BuildConfig.API_KEY),
            onSourceChanged = { source -> Log.i("PhoneLocation", "定位來源：$source") },
            // 手機上改了後端網址（通道換了），眼鏡直連時跟著換，見 BackendUrlOverride。
            onBackendUrl = { url -> if (backendUrl.set(url)) Log.i("BackendUrl", "已從手機同步後端網址：$url") },
        )
    }

    /**
     * 公車路線／到站查詢，沿用團隊自己的 Flask/FastAPI 後端（`remote/`）。
     * 留空時 [PlanBusRouteUseCase] 會回報功能不可用，其他功能不受影響。
     */
    @Provides
    @Singleton
    fun provideBusPlanningGateway(backendUrl: BackendUrlOverride): BusPlanningGateway =
        HttpBusPlanningGateway(BuildConfig.BUS_API_ENDPOINT, HttpBusPlanningGateway.defaultClient().withApiKey(BuildConfig.API_KEY).withBackendRedirect(backendUrl))

    /** 公車車頭 OCR 確認，走同一個後端的 `/bus-ocr`。 */
    @Provides
    @Singleton
    fun provideBusOcrGateway(backendUrl: BackendUrlOverride): BusOcrGateway =
        HttpBusOcrGateway(
            "${BuildConfig.BUS_API_ENDPOINT}/bus-ocr",
            HttpBusOcrGateway.defaultClient().withApiKey(BuildConfig.API_KEY).withBackendRedirect(backendUrl),
        )

    @Provides
    @Singleton
    fun providePlanBusRouteUseCase(
        locationProvider: LocationProvider,
        planningGateway: BusPlanningGateway,
    ): PlanBusRouteUseCase = PlanBusRouteUseCase(
        locationProvider = locationProvider,
        planningGateway = planningGateway,
        destination = BusStopTarget(
            latitude = BuildConfig.BUS_DESTINATION_LAT.toDouble(),
            longitude = BuildConfig.BUS_DESTINATION_LNG.toDouble(),
            label = BuildConfig.BUS_DESTINATION_LABEL,
        ),
    )

    @Provides
    @Singleton
    fun provideConfirmBusUseCase(
        frameSource: FrameSource,
        ocrGateway: BusOcrGateway,
    ): ConfirmBusUseCase = ConfirmBusUseCase(
        frameSource = frameSource,
        ocrGateway = ocrGateway,
    )

    /**
     * 即時步行導航（逐步轉彎指示），打後端 `/walking-route`。
     * 跟公車查詢共用同一個後端位址。
     */
    @Provides
    @Singleton
    fun provideWalkingRouteGateway(backendUrl: BackendUrlOverride): WalkingRouteGateway =
        HttpWalkingRouteGateway(BuildConfig.BUS_API_ENDPOINT, HttpWalkingRouteGateway.defaultClient().withApiKey(BuildConfig.API_KEY).withBackendRedirect(backendUrl))

    @Provides
    @Singleton
    fun provideNavigateWalkingUseCase(
        locationProvider: LocationProvider,
        walkingRouteGateway: WalkingRouteGateway,
    ): NavigateWalkingUseCase = NavigateWalkingUseCase(
        locationProvider = locationProvider,
        walkingRouteGateway = walkingRouteGateway,
    )

    /**
     * 動作感測。
     *
     * 眼鏡沒有 GPS，IMU 因此是唯一能感知「使用者在做什麼」的東西 ——
     * 相機模式自動切換（省電）、方位修正、步態導航輔助都靠它。
     * 實際能力以裝置回報為準，可用語音指令「測試感測器」確認。
     */
    @Provides
    @Singleton
    fun provideMotionSensorGateway(
        @ApplicationContext context: Context,
    ): MotionSensorGateway = AndroidMotionSensorGateway(context)

    /**
     * 執行期換後端網址（見 BackendUrlOverride）。所有打後端的閘道共用同一份，
     * 從手機同步或用 adb 改了之後，下一個請求就送到新網址，不必重新建置。
     */
    @Provides
    @Singleton
    fun provideBackendUrlOverride(@ApplicationContext context: Context): BackendUrlOverride =
        BackendUrlOverride(context, BuildConfig.BUS_API_ENDPOINT)
}
