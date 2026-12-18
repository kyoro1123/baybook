package com.example.readio.data.device

import java.io.File

/**
 * What this phone's CPU can do, read once from the kernel.
 *
 * The native libraries are built for ARMv8.6 with dotprod and i8mm. Loading them on a
 * CPU without i8mm would end in SIGILL somewhere deep in a matrix multiply, so the app
 * asks first and says "unsupported" instead.
 */
object DeviceProfile {

    val supportsLocalModels: Boolean by lazy {
        val features = runCatching { File("/proc/cpuinfo").readText() }.getOrDefault("")
        Regex("""\bi8mm\b""").containsMatchIn(features) && Regex("""\basimddp\b""").containsMatchIn(features)
    }

    /**
     * Threads for inference: the performance cores, at most six.
     *
     * Measured on a Snapdragon 8 Elite Gen 5 (6 + 2 big cores): six threads beat eight,
     * because the last two only add contention for the shared caches. A core counts as
     * a performance core when its top clock is at least 75 % of the fastest one's.
     */
    val inferenceThreads: Int by lazy {
        val clocks = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { cpu ->
            runCatching {
                File("/sys/devices/system/cpu/cpu$cpu/cpufreq/cpuinfo_max_freq").readText().trim().toLong()
            }.getOrNull()
        }
        val top = clocks.maxOrNull()
        val big = if (top == null) Runtime.getRuntime().availableProcessors() / 2
        else clocks.count { it >= top * 3 / 4 }
        big.coerceIn(2, 6)
    }
}
