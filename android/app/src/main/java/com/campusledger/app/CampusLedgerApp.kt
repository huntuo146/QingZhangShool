package com.campusledger.app

import android.app.Application
import android.content.Context
import com.campusledger.app.core.AppPreferences
import com.campusledger.app.core.AppStrings
import com.campusledger.app.core.SecurePrefs
import com.campusledger.app.data.remote.NetworkClient
import com.campusledger.app.data.repository.AiRepository
import com.campusledger.app.data.repository.AuthRepository
import com.campusledger.app.data.repository.BillRepository
import com.campusledger.app.data.repository.PlanningRepository
import com.campusledger.app.data.repository.SplitRepository

/**
 * 轻量手动依赖容器。
 *
 * 不引入 Hilt / Koin，保持构建与心智负担最小；Task 3 起新增的 Repository、
 * ViewModel 工厂都从这里取依赖。
 */
class AppContainer(context: Context) {

    /** 本地加密存储（Keystore 不可用时自动回退私有 SharedPreferences） */
    val prefs: AppPreferences = SecurePrefs(context.applicationContext ?: context)

    /** 共享 OkHttp / Retrofit 客户端（动态 Base URL + 401 事件） */
    val networkClient: NetworkClient = NetworkClient(prefs)

    /** 认证与服务器配置仓库 */
    val authRepository: AuthRepository = AuthRepository(networkClient.apiService, prefs)

    /** 账单 / 分类 / 预算 / 洞察仓库（含跨页面数据版本信号） */
    val billRepository: BillRepository = BillRepository(networkClient.apiService)

    /** 分账 / OCR 仓库 */
    val splitRepository: SplitRepository = SplitRepository(networkClient.apiService)

    /** AI 消费顾问仓库 */
    val aiRepository: AiRepository = AiRepository(networkClient.apiService)

    /** 周期账单 / 攒钱心愿单 / 期间洞察仓库 */
    val planningRepository: PlanningRepository =
        PlanningRepository(networkClient.apiService, billRepository)
}

/**
 * 应用入口 Application：在 [onCreate] 中初始化唯一依赖容器，
 * Activity 通过 `(application as CampusLedgerApp).container` 获取。
 */
class CampusLedgerApp : Application() {

    lateinit var container: AppContainer

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        AppStrings.init(this, container.prefs)
    }
}
