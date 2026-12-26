package com.geek.quetail.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.geek.quetail.R

/** 复用品牌小图，避免应用内加载带启动器裁切留白的自适应图标。旁边的标题提供朗读文本。 */
@Composable
fun QuetailWordmark(size: Dp) {
    Image(
        painter = painterResource(R.drawable.brand_mark),
        contentDescription = null,
        modifier = Modifier.size(size),
    )
}
