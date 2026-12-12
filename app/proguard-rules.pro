# Model sınıfları JSON ile saklanır; alan adları korunmalı.
-keepattributes *Annotation*, InnerClasses, Signature
-keep class com.finanskokpit.data.model.** { *; }
-keepclassmembers class com.finanskokpit.data.model.** {
    *** Companion;
}
-dontnote kotlinx.serialization.**
