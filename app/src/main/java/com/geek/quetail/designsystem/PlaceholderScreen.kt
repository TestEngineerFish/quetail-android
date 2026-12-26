package com.geek.quetail.designsystem

import androidx.compose.runtime.Composable
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.app.AppGraph
import com.geek.quetail.navigation.Tab

/** 还没移植的页面。各功能移植完会替换掉对它的调用；全工程不再引用时删掉这个文件。 */
@Composable
fun PlaceholderScreen(title: String) {
    val router = AppGraph.router
    val isRoot = router.stack().isEmpty() && Tab.entries.any { it.root == router.top }
    QuetailScreen(title = title, onBack = if (isRoot) null else ({ router.back() })) {
        item { QuetailEmptyState(QuetailIconPaths.wrench, uiStr(R.string.ph_title), hint = uiStr(R.string.ph_body)) }
    }
}
