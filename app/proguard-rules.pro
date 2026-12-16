# JavaMail 的协议和 MIME 处理器由 META-INF 下的配置按类名加载。
-keep class com.sun.mail.imap.IMAPStore { public <init>(...); }
-keep class com.sun.mail.smtp.SMTPTransport { public <init>(...); }
-keep class com.sun.mail.handlers.** { *; }
-keep class com.sun.mail.imap.IMAPProvider { public <init>(); }
-keep class com.sun.mail.smtp.SMTPProvider { public <init>(); }
-keep class javax.activation.DataHandler { *; }
