// 「/」快捷输入的浮层面板与前缀芯片（iOS: Features/Chat/SlashPanel.swift 的 SlashPanelView / SlashChipView）。
//
// 输入框以「/」开头时浮在输入条上方：分组渲染、整卡最大高 296 可滚、行高 ≥56，底部脚注写清共几个动作。
// 空态给一句话 +「当普通消息发」出口（不写「暂无数据」）。iOS 是玻璃底 + 模态阴影；Android 用 card 底 + 阴影。
package com.geek.quetail.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.geek.quetail.R
import com.geek.quetail.app.uiStr
import com.geek.quetail.designsystem.QuetailDimens
import com.geek.quetail.designsystem.QuetailIcon
import com.geek.quetail.designsystem.QuetailIconPaths
import com.geek.quetail.designsystem.QuetailTheme
import com.geek.quetail.designsystem.QuetailType

@Composable
fun SlashPanel(query: String, onPick: (SlashAction) -> Unit, onSendPlain: () -> Unit, modifier: Modifier = Modifier) {
    val c = QuetailTheme.colors
    val groups = SlashCatalog.filtered(query)
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.fillMaxWidth().shadow(24.dp, shape).clip(shape).background(c.card).border(QuetailDimens.borderW, c.border, shape)) {
        Column(Modifier.heightIn(max = 296.dp).verticalScroll(rememberScrollState())) {
            if (groups.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(uiStr(R.string.csp_no_action, query), color = c.text, style = TextStyle(fontSize = 15.sp, fontWeight = QuetailType.weight560))
                    Text(uiStr(R.string.csp_no_cap), color = c.muted, style = TextStyle(fontSize = 12.5.sp, lineHeight = 20.sp))
                    Box(Modifier.padding(top = 2.dp).clickable(role = Role.Button, onClick = onSendPlain).padding(vertical = 11.dp)) {
                        Text(uiStr(R.string.csp_plain), color = c.orangeText, style = TextStyle(fontSize = 15.sp, fontWeight = QuetailType.weight560))
                    }
                }
            } else groups.forEach { g ->
                Text(g.name, color = c.faint, style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.06.em), modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 3.dp))
                g.items.forEachIndexed { i, a ->
                    if (i > 0) Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(QuetailDimens.borderW).background(c.borderSoft))
                    Row(
                        Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).clickable { onPick(a) }.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QuetailIcon(a.icon, c.muted, size = 19.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(a.label, color = c.text, style = TextStyle(fontSize = 15.5.sp, fontWeight = QuetailType.weight560))
                            Text(a.desc, color = c.faint, style = TextStyle(fontSize = 12.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        a.tag?.let {
                            Text(it, color = c.faint, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.5.sp),
                                modifier = Modifier.border(QuetailDimens.borderW, c.border, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 2.dp))
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(QuetailDimens.borderW).background(c.borderSoft))
        Text(uiStr(R.string.csp_hint2, SlashCatalog.total), color = c.muted, style = TextStyle(fontSize = 11.sp),
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 9.dp, bottom = 10.dp))
    }
}

/** 输入框左侧的动作芯片：orange 描边 + orange-soft 底，图标 + 动作名 + 弱化的 ×；整枚就是删除按钮（热区撑到 44）。 */
@Composable
fun SlashChip(action: SlashAction, onDelete: () -> Unit) {
    val c = QuetailTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.heightIn(min = QuetailDimens.tapMin).clickable(role = Role.Button, onClick = onDelete), contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(26.dp).clip(shape).background(c.orangeSoft).border(QuetailDimens.borderW, c.orange, shape).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            QuetailIcon(action.icon, c.orangeText, size = 13.dp)
            Text(action.label, color = c.orangeText, style = TextStyle(fontSize = 13.sp, fontWeight = QuetailType.weight560))
            QuetailIcon(QuetailIconPaths.x, c.orangeText, Modifier.alpha(0.75f), size = 12.dp, strokeWidth = 2.2f)
        }
    }
}
