# Jsoup reaches for a few classes reflectively while selecting nodes.
-keep class org.jsoup.** { *; }
-dontwarn org.jsoup.**

# Enum names are persisted — themes and translation mode in DataStore, job phase in the
# synthesis table — and are read back with valueOf. Renaming them would make a release
# build unable to read what a previous run wrote.
-keepclassmembers enum com.example.readio.** { *; }

# WorkManager stores the worker's class name as a string and instantiates it by name,
# which R8 cannot see as a use.
-keep class com.example.readio.data.queue.SynthesisWorker { *; }

# kotlinx.serialization keeps each generated serializer on the class's companion; the
# link from the class to it is not visible to R8.
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    public static **$* Companion;
}
