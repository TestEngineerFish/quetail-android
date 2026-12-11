TR='app/src/main/java/com/geek/umbra/feature/vault/VaultTrashViews.kt'
E='app/src/main/java/com/geek/umbra/feature/vault/VaultEditViews.kt'
I='app/src/main/java/com/geek/umbra/feature/vault/VaultInlineEditViews.kt'
C='app/src/main/java/com/geek/umbra/feature/vault/VaultComponents.kt'
A='app/src/main/java/com/geek/umbra/feature/vault/VaultAttachmentPreview.kt'
TABLES={
TR:[
('未知类型','vtrash_unknown_type','Unknown type'),
('今天 $hm','vtrash_today','Today %1$s'),
('昨天 $hm','vtrash_yesterday','Yesterday %1$s'),
('删除的东西在这里保留 $keepDays 天，到期彻底删除。保险箱的条目单独加密，锁着时只能看到条数。','vtrash_intro','Deleted items are kept here for %1$s days, then permanently deleted. Vault entries are encrypted separately — only the count is visible while locked.'),
('回收站是空的','vtrash_empty','Trash is empty'),
('删掉的任务、灵感、提醒会先放进来，保留 $keepDays 天。保险箱的条目也在这里，锁着时只显示条数。','vtrash_empty_hint','Deleted tasks, inspiration, and reminders are kept here for %1$s days. Vault entries are here too — only counts show while locked.'),
('${generic.size} 项','vtrash_count','%1$s items'),
('找回「${it.title}」？','vtrash_restore_title','Restore “%1$s”?'),
('条目会回到原来的位置，统计也会跟着回来。','vtrash_restore_body','The item returns to its original place, and stats come back with it.'),
('找回失败，服务端没有响应','vtrash_restore_fail','Restore failed — no response from the server'),
('已找回「${it.title}」','vtrash_restored','Restored “%1$s”'),
('没找回「${it.title}」：服务端说这一条没能恢复（可能已被彻底删除或过期清掉）','vtrash_restore_rejected','Couldn’t restore “%1$s”: the server says it couldn’t be recovered (maybe permanently deleted or expired)'),
('彻底删除「${it.title}」？','vtrash_purge_title','Permanently delete “%1$s”?'),
('不再进回收站，也没有恢复的路。','vtrash_purge_body','It won’t go to trash and can’t be recovered.'),
('已彻底删除','vtrash_purged','Permanently deleted'),
('$vaultCount 项','vtrash_vault_count','%1$s items'),
('会和它下面的 ${r.descendants} 个节点一起回到原来的位置；原来的上一层不在了就放到最上层。','vtrash_restore_tree','It returns to its original place together with the %1$s nodes under it; if the original parent is gone it goes to the top level.'),
('会回到原来的位置；原来的上一层不在了就放到最上层。','vtrash_restore_pos','It returns to its original place; if the original parent is gone it goes to the top level.'),
('条目会回到保险箱原来的分组。','vtrash_restore_group','The entry returns to its original vault group.'),
('密文与附件一并擦掉，其它设备下次同步后同样消失。没有恢复的路。','vtrash_purge_vault_body','Ciphertext and attachments are wiped too, and disappear from other devices after their next sync. No way back.'),
('${st.trashCount} 项 · 解锁后可查看','vtrash_locked_count','%1$s items · unlock to view'),
('找回会把条目放回原来的位置。彻底删除不进任何地方，也没有恢复的路。','vtrash_footer','Restoring returns items to their original place. Permanent deletion goes nowhere and can’t be undone.'),
('$meta · 还剩 $leftDays 天','vtrash_meta','%1$s · %2$s days left'),
('通用区 $genericCount 项会被彻底删除。保险箱那 $vaultCount 项要解锁后单独清，这里动不了。','vtrash_clear_body_mixed','The %1$s generic items will be permanently deleted. The %2$s vault items must be cleared separately after unlocking — they can’t be touched here.'),
('通用区 $genericCount 项会被彻底删除，没有恢复的路。','vtrash_clear_body','The %1$s generic items will be permanently deleted — no way back.'),
('清空回收站？','vtrash_clear_title','Empty trash?'),
('已清空通用区','vtrash_cleared','Generic section emptied'),
],
E:[
('图片与文件只能在电脑上添加，这里加了也是空的。','vedit_att_note','Images and files can only be added on the computer — adding here leaves them empty.'),
('删除「${existing.title}」？','vedit_delete_title','Delete “%1$s”?'),
('有 $n 个附件，在详情页查看。附件要在电脑上增删。','vedit_atts','%1$s attachments — view them in details. Attachments are managed on the computer.'),
('两步验证密钥','vedit_2fa_key','Two-factor key'),
('这种节点要在电脑上改。','vedit_pc_only','This kind of node must be edited on the computer.'),
('密文格','vedit_secret_cell','Secret cell'),
],
I:[
('点这里填写正文','vinline_tap','Tap here to write'),
],
C:[
('强度 ${PasswordStrength.label(st.level)}','vcomp_strength','Strength %1$s'),
],
A:[
('这个附件的字节只在电脑上，手机上拿不到。请在电脑上管理。','vatt_pc_only','This attachment’s bytes only exist on the computer — the phone can’t reach them. Please manage it there.'),
('应用内暂时不能预览这种类型的附件。为不让明文离开保险箱，这里不提供保存或分享；请在电脑上打开。','vatt_no_preview','This type of attachment can’t be previewed in-app yet. To keep plaintext inside the vault, saving and sharing aren’t offered — please open it on the computer.'),
('这个附件存在本机的字节解不出来，应用内预览不了。请在电脑上打开。','vatt_undecodable','The locally stored bytes of this attachment can’t be decoded for in-app preview. Please open it on the computer.'),
('这个附件暂时打不开：云端字节拉不到或解不开。稍后再试，或在电脑上打开。','vatt_unfetchable','This attachment can’t be opened right now: cloud bytes couldn’t be fetched or decrypted. Try again later, or open it on the computer.'),
('这个图片附件解不出来，应用内预览不了。请在电脑上打开。','vatt_img_fail','This image attachment can’t be decoded for in-app preview. Please open it on the computer.'),
('这个附件不是可读的 UTF-8 文本，应用内预览不了。请在电脑上打开。','vatt_not_text','This attachment isn’t readable UTF-8 text — no in-app preview. Please open it on the computer.'),
('点按打开','vatt_tap_open','Tap to open'),
('复制文件名','vatt_copy_name','Copy filename'),
('只显示开头一部分；完整内容请在电脑上查看。','vatt_truncated','Only the beginning is shown — see the full content on the computer.'),
('应用内预览 · 不保存、不分享到保险箱外','vatt_preview_note','In-app preview · never saved or shared outside the vault'),
('打不开附件','vatt_cant_open','Can’t open attachment'),
]}
