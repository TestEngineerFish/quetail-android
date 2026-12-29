package com.geek.quetail.app

/**
 * 隐私政策同意的纯判据（#57）。提出来单独成对象，是因为同一个判断有两处消费，
 * 而两处读的是**不同的数据源**：
 *
 * - `Prefs.privacyConsented` 读 `StateFlow.value` —— 命令式路径（同意页按钮回调里补跑登录门）用；
 * - `MainActivity` 的组合读 `snapshot.collectAsState()` 订阅出来的快照 —— 重组路径用。
 *
 * 不提成一处，哪天「同意时间必须是正数」这个边界改了，两处只有一处跟着改；
 * 而组合里那处写错的形式（直读 `.value` 不订阅）不报错，只是点了同意界面不动。
 */
object ConsentRules {
    /** 同意时间（秒）算不算「已同意」：没写过（null）或 0 都不算，写进正数才算。 */
    fun consented(atSeconds: Long?): Boolean = (atSeconds ?: 0L) > 0L
}
