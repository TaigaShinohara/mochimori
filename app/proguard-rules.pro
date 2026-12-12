# MochiMori release shrinking & optimization rules (R8)
# Keep custom View constructors if ever inflated from XML
-keepclasseswithmembers class com.taigashinohara.mochimori.** extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# Preserve enum values() / valueOf() for reflection safety
-keepclassmembers enum com.taigashinohara.mochimori.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
