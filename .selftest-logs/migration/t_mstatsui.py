S='app/src/main/java/com/geek/umbra/feature/money/MoneyStatsBiz.kt'
U='app/src/main/java/com/geek/umbra/feature/money/MoneyUi.kt'
L='app/src/main/java/com/geek/umbra/feature/money/MoneyLedgerSwitch.kt'
TABLES={
S:[
('成本','msb_cost','Cost'),
('这个月花了 ${MoneyFmt.yuan(st.expense)}，其中 ${MoneyFmt.yuan(notCost)} 无票不可扣，没进成本。','msb_cost_part','%1$s spent this month, of which %2$s is non-deductible without receipt — not counted as cost.'),
('这个月花的 ${MoneyFmt.yuan(st.expense)} 全部进了成本。','msb_cost_all','All of the %1$s spent this month counted as cost.'),
('收入','msb_income','Income'),
('利润','msb_profit','Profit'),
('按科目','msb_by_subject','By subject'),
('这个月还没有成本','msb_no_cost','No cost this month yet'),
('利润 = 收入 − 成本，是税口径的算法，和「收入 − 支出」不一样。','msb_profit_hint','Profit = income − cost, calculated by tax rules — different from “income − expense”.'),
('成本排除票据状态为「无票不可扣」的那几笔；','msb_cost_hint','Cost excludes entries whose receipt status is “non-deductible without receipt”;'),
('待补票的仍算成本 —— 它是票还没拿到，不是这笔不能扣。','msb_cost_hint2','Pending-receipt entries still count as cost — the receipt just hasn’t arrived; it’s not that they can’t be deducted.'),
],
U:[
('这个功能要登录${Brand.productName}账号','mui_login','This feature requires a %1$s account sign-in'),
('它的数据在服务器上：聊天、任务、记账、灵感、知识库、设备都是。提醒、保险箱、常用语这些本机功能照常用，要用这些就登录一下。','mui_login_hint','Its data lives on the server: chat, tasks, money, inspiration, knowledge, devices. Local features like reminders, vault, and phrases work as usual — sign in to use these.'),
('去登录','mui_go_login','Go sign in'),
],
L:[
('当前账本：${value.displayName}','mls_current','Current ledger: %1$s'),
('切换账本，当前是${ledger.displayName}','mls_switch','Switch ledger — currently %1$s'),
]}
