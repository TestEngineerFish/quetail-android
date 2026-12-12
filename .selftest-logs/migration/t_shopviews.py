F='app/src/main/java/com/geek/umbra/feature/account/ShopViews.kt'
TABLES={F:[
('用支付宝付 ${PayRules.amountText(p.price_cents)} 买「${p.name}」？','sv_alipay_q','Pay %1$s via Alipay for “%2$s”?'),
('会跳到支付宝付款，付完回到这里自动更新。','sv_alipay_hint','You’ll jump to Alipay to pay — come back here and it updates automatically.'),
('去支付','sv_pay','Go pay'),
('服务端没给出支付地址','sv_no_url','The server didn’t give a payment URL'),
('用 $charged 积分买「${p.name}」？','sv_credits_q','Spend %1$s credits on “%2$s”?'),
('会员价（原价 ${p.price_points} 积分）。','sv_member_price','Member price (original %1$s credits).'),
('买','sv_buy','Buy'),
('没买成，稍后再试','sv_buy_fail','Purchase failed — try again later'),
('${z.monthValue}月${z.dayOfMonth}日 %02d:%02d','sv_time','%1$s/%2$s %3$s'),
('使用「${i.name}」？','sv_use_q','Use “%1$s”?'),
('已使用「${i.name}」，额度已更新','sv_used','“%1$s” used — quota updated'),
('没用成，稍后再试','sv_use_fail','Couldn’t use it — try again later'),
]}
