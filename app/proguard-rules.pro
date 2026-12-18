# Jsoup reaches for a few classes reflectively while selecting nodes.
-keep class org.jsoup.** { *; }
-dontwarn org.jsoup.**

# The voice engine calls back into PcmSink.onPcm by name from C++ (tts_jni.cpp), which
# R8 cannot see. Renamed, every sentence would fail at its first chunk of audio.
-keep interface app.baybook.data.speech.PcmSink { *; }

# Enum names are persisted: Room stores Language by name, and the model downloads are
# tracked in preferences under ModelFile names. Renamed, an update would read nothing back.
-keepclassmembers enum app.baybook.** { *; }
