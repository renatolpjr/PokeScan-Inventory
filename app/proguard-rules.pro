# PokéScan Inventory — regras R8 para o build de release.
# Bibliotecas com regras próprias (consumer rules): Retrofit, OkHttp, kotlinx.serialization,
# Room, Hilt, WorkManager, Coil, ML Kit. Aqui ficam só as que não trazem regras completas.

# MediaPipe Tasks: carrega classes via JNI/reflexão e usa protobuf lite.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
# Anotações de compilação referenciadas pelo MediaPipe/AutoValue.
-dontwarn javax.lang.model.**
-dontwarn com.google.auto.value.**
-dontwarn autovalue.shaded.**

# OpenCV: classes Java chamadas pelo código nativo (JNI).
-keep class org.opencv.** { *; }

# Rotas type-safe da navegação: o nome serializado da classe é a rota.
-keep @kotlinx.serialization.Serializable class br.com.pokescan.inventory.navigation.** { *; }

# DTOs da TCGdex (kotlinx.serialization): mantém nomes para facilitar diagnóstico de crashes.
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
