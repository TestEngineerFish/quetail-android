V='app/src/main/java/com/geek/umbra/feature/chat/ChatVoice.kt'
P='app/src/main/java/com/geek/umbra/feature/chat/ChatCapCards.kt'
L='app/src/main/java/com/geek/umbra/feature/chat/LocateCard.kt'
S='app/src/main/java/com/geek/umbra/feature/chat/ChatSlashPanel.kt'
Q='app/src/main/java/com/geek/umbra/feature/chat/QuestionCard.kt'
TABLES={
V:[
('取消','cv_cancel','Cancel'),
('上滑到两边可以取消或转文字','cv_hint','Slide up to either side to cancel or transcribe'),
('转文字','cv_transcribe','Transcribe'),
('松开 取消','cv_release_cancel','Release to cancel'),
('松开 转文字','cv_release_transcribe','Release to transcribe'),
('松开 发送','cv_release_send','Release to send'),
],
P:[
('以后信任它','ccp_trust','Trust it from now on'),
('论坛、网盘、文档站这类谁都能发内容的网站，信任它就等于信任在那里写东西的每一个人。','ccp_trust_hint','Forums, cloud drives, and doc sites where anyone can post — trusting one means trusting everyone who writes there.'),
('展开全文','ccp_expand','Expand full text'),
('收起','ccp_collapse','Collapse'),
('正在撤销','ccp_undoing','Undoing'),
],
L:[
('画箭头','lc_arrow','Draw arrow'),
('已开启','lc_on','On'),
('已关闭','lc_off','Off'),
('缩小','lc_shrink','Shrink'),
('放大','lc_enlarge','Enlarge'),
],
S:[
('没有叫「$query」的动作','csp_no_action','No action called “%1$s”'),
('还没有这个能力。接入 Skill / MCP 之后它会自动出现在这张表里。','csp_no_cap','Not a capability yet. Once a Skill / MCP is connected it appears in this list automatically.'),
('当普通消息发','csp_plain','Send as plain message'),
],
Q:[
('交给：${it.name.ifEmpty { "Bot" }}','qc_assignee','Assigned to: %1$s'),
]}
