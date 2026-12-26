package com.gitalive.domain

/**
 * A single label/value pair shown in the system info dialog.
 */
data class SystemInfoItem(val label: String, val value: String)

/**
 * Parses the raw output of the device info probe (`getprop` plus cpuinfo/meminfo/wm queries)
 * into ordered items. Probe output is expected to be `[key]: [value]` property lines followed by
 * marked lines carrying the CPU model, CPU cores, MemTotal kilobytes, wm size and wm density.
 */
object SystemInfoReport {

    const val ANDROID_VERSION = "android_version"
    const val SECURITY_PATCH = "security_patch"
    const val BUILD_NUMBER = "build_number"
    const val BUILD_TYPE = "build_type"
    const val BUILD_FINGERPRINT = "build_fingerprint"
    const val MANUFACTURER = "manufacturer"
    const val BRAND = "brand"
    const val MODEL = "model"
    const val DEVICE = "device"
    const val BOARD = "board"
    const val HARDWARE = "hardware"
    const val CPU_ABI = "cpu_abi"
    const val CPU_MODEL = "cpu_model"
    const val CPU_CORES = "cpu_cores"
    const val TOTAL_MEMORY = "total_memory"
    const val DISPLAY_SIZE = "display_size"
    const val DISPLAY_DENSITY = "display_density"
    const val SERIAL = "serial"
    const val KERNEL_VERSION = "kernel_version"

    /** Presentation order of device properties: (label key, getprop key). */
    val PROPERTY_KEYS: List<Pair<String, String>> = listOf(
        ANDROID_VERSION to "ro.build.version.release",
        SECURITY_PATCH to "ro.build.version.security_patch",
        BUILD_NUMBER to "ro.build.display.id",
        BUILD_TYPE to "ro.build.type",
        BUILD_FINGERPRINT to "ro.build.fingerprint",
        MANUFACTURER to "ro.product.manufacturer",
        BRAND to "ro.product.brand",
        MODEL to "ro.product.model",
        DEVICE to "ro.product.device",
        BOARD to "ro.product.board",
        HARDWARE to "ro.hardware",
        CPU_ABI to "ro.product.cpu.abi",
        SERIAL to "ro.serialno",
        KERNEL_VERSION to "ro.kernel.version",
    )

    private const val CPU_MODEL_MARK = "___CPU_MODEL___"
    private const val CPU_CORES_MARK = "___CPU_CORES___"
    private const val MEM_TOTAL_MARK = "___MEM_TOTAL___"
    private const val WM_SIZE_MARK = "___WM_SIZE___"
    private const val WM_DENSITY_MARK = "___WM_DENSITY___"

    private val propertyLine = Regex("""^\[([^\]]+)]:\s*(.*)$""")

    /**
     * Single shell command collecting every raw value consumed by [parse]. Lines are emitted in a
     * fixed order: properties, CPU model, CPU cores, MemTotal, wm size, wm density.
     */
    fun buildProbeCommand(): String {
        val commands = mutableListOf<String>()
        for ((_, prop) in PROPERTY_KEYS) {
            commands += "echo \"[$prop]: \$(getprop $prop)\""
        }
        commands += "echo \"${CPU_MODEL_MARK}\$(cat /proc/cpuinfo 2>/dev/null | grep -m1 -i 'model name' | cut -d: -f2)\""
        commands += "echo \"${CPU_CORES_MARK}\$(cat /proc/cpuinfo 2>/dev/null | grep -m1 -i 'cpu cores' | cut -d: -f2)\""
        commands += "echo \"${MEM_TOTAL_MARK}\$(cat /proc/meminfo 2>/dev/null | grep -m1 MemTotal | awk '{print \$2}')\""
        commands += "echo \"${WM_SIZE_MARK}\$(wm size 2>/dev/null | tr '\\n' ';')\""
        commands += "echo \"${WM_DENSITY_MARK}\$(wm density 2>/dev/null | tr '\\n' ';')\""
        return commands.joinToString("; ")
    }

    /**
     * Parses probe output into items in a fixed presentation order. Empty values are omitted;
     * [labels] maps each label key to its localized caption.
     */
    fun parse(output: String, labels: (String) -> String): List<SystemInfoItem> {
        val properties = mutableMapOf<String, String>()
        var cpuModel = ""
        var cpuCores = ""
        var memTotalKb = ""
        var wmSizeRaw = ""
        var wmDensityRaw = ""
        for (raw in output.replace("\r", "").split('\n')) {
            val line = raw.trim()
            when {
                line.startsWith(CPU_MODEL_MARK) -> cpuModel = line.removePrefix(CPU_MODEL_MARK).trim()
                line.startsWith(CPU_CORES_MARK) -> cpuCores = line.removePrefix(CPU_CORES_MARK).trim()
                line.startsWith(MEM_TOTAL_MARK) -> memTotalKb = line.removePrefix(MEM_TOTAL_MARK).trim()
                line.startsWith(WM_SIZE_MARK) -> wmSizeRaw = line.removePrefix(WM_SIZE_MARK).trim()
                line.startsWith(WM_DENSITY_MARK) -> wmDensityRaw = line.removePrefix(WM_DENSITY_MARK).trim()
                else -> {
                    val match = propertyLine.find(line) ?: continue
                    val value = match.groupValues[2].trim()
                    if (value.isNotEmpty()) properties[match.groupValues[1]] = value
                }
            }
        }

        val ordered = mutableListOf<Pair<String, String>>()
        for ((labelKey, prop) in PROPERTY_KEYS) {
            val value = properties[prop].orEmpty()
            if (value.isNotEmpty()) ordered += labelKey to value
        }
        if (cpuModel.isNotEmpty()) ordered += CPU_MODEL to cpuModel
        val cores = cpuCores.toIntOrNull() ?: countCoresFromCpuinfo(output)
        if (cores != null && cores > 0) ordered += CPU_CORES to cores.toString()
        val memKb = memTotalKb.toLongOrNull()
        if (memKb != null && memKb > 0) ordered += TOTAL_MEMORY to formatMemory(memKb)
        if (wmSizeRaw.isNotEmpty()) ordered += DISPLAY_SIZE to summarizeWm(wmSizeRaw)
        if (wmDensityRaw.isNotEmpty()) ordered += DISPLAY_DENSITY to summarizeWm(wmDensityRaw)

        return ordered.map { (labelKey, value) -> SystemInfoItem(labels(labelKey), value) }
    }

    private fun countCoresFromCpuinfo(output: String): Int? =
        output.lines().count { it.trimStart().startsWith("processor") }.takeIf { it > 0 }

    /** Converts MemTotal in kilobytes to GB with two decimals, falling back to MB. */
    internal fun formatMemory(kilobytes: Long): String {
        val gib = kilobytes / 1024.0 / 1024.0
        return if (gib >= 1.0) String.format(java.util.Locale.ROOT, "%.2f GB", gib)
        else String.format(java.util.Locale.ROOT, "%.0f MB", kilobytes / 1024.0)
    }

    /** Prefers the Override line (wm size / wm density), otherwise the Physical line. */
    internal fun summarizeWm(raw: String): String {
        val parts = raw.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        val override = parts.firstOrNull { it.contains("Override", ignoreCase = true) }
        val physical = parts.firstOrNull { it.contains("Physical", ignoreCase = true) }
        val chosen = override ?: physical ?: return parts.firstOrNull().orEmpty()
        return chosen.substringAfter(':', chosen).trim()
    }
}
