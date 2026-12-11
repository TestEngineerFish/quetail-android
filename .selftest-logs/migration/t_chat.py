T='app/src/main/java/com/geek/umbra/feature/chat/ChatThreadView.kt'
C='app/src/main/java/com/geek/umbra/feature/chat/ChatContactsView.kt'
TABLES={
T:[
('这台手机没有系统语音识别服务','chat_no_speech','This phone has no system speech recognition service'),
('麦克风或语音识别不可用，去系统设置里开一下','chat_mic_unavailable','Microphone or speech recognition unavailable — enable it in system settings'),
('没有存储写入权限，去「设置 › 应用 › ${Brand.productName} › 权限」里开一下','chat_storage_perm','No storage write permission — enable it in Settings › Apps › %1$s › Permissions'),
('说话时间太短，没听清','chat_voice_short','Too short — didn’t catch that'),
('我：${b.text}','chat_a11y_me','Me: %1$s'),
('秘书：${b.text}','chat_a11y_bot','Assistant: %1$s'),
('秘书：','chat_a11y_bot2','Assistant: '),
('秘书：${b.notice.title}。${b.notice.body}','chat_a11y_notice','Assistant: %1$s. %2$s'),
('已开始新会话','chat_new_conv','Started a new conversation'),
('确认清空与秘书的聊天历史？','chat_clear_title2','Clear chat history with the assistant?'),
('清空后移入回收站，保留 30 天，可在电脑端找回（设备会话不受影响）。','chat_clear_body2','It moves to trash for 30 days and can be restored on the computer (device conversations are unaffected).'),
('聊天历史已清空','chat_cleared','Chat history cleared'),
('直接吩咐「$title」做事','chat_ask_directly','Ask “%1$s” to do things directly'),
('${Brand.nickname}在枝头等你','chat_waiting','%1$s is waiting on the branch'),
('秘书派来的活','chat_from_secretary','Work from the assistant'),
('查看任务','chat_view_task','View task'),
('去清理','chat_go_clean','Clean up'),
('切换记录','chat_switch_record','Switch record'),
('说点什么，敲 / 用快捷动作','chat_input_hint','Say something, or type / for quick actions'),
('对「$title」说点什么，敲 / 用快捷动作','chat_input_hint_title','Say something to “%1$s”, or type / for quick actions'),
],
C:[
('登录失效 · 去「我 › 连接」','chatc_expired','Sign-in expired · go to Me › Connection'),
('从联系人移除「${ChatStore.convLabel(conv)}」？','chatc_remove_title','Remove “%1$s” from contacts?'),
('只是从列表里拿掉，设备重新连上会再次出现。','chatc_remove_body','It only leaves the list — it reappears when the device reconnects.'),
('已移除','chatc_removed','Removed'),
]}
