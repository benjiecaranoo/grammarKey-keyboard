package com.mcode.grammarkey.version

/**
 * The version of the app, split into the part a human reads ("1.0.0") and the
 * build stamp that makes every release unique ("20261226-090507Z").
 *
 * The stamp sorts chronologically as text, so comparing two versions is just a
 * string comparison - no date parsing, no timezone surprises.
 */
data class VersionInfo(
    val base: String,
    val build: String
) {
    /** "1.0.0 · build 20261226-090507Z" */
    val display: String
        get() = if (build.isEmpty()) base else "$base · build $build"

    /** True when this version is newer than [other]. */
    fun isNewerThan(other: VersionInfo): Boolean {
        if (build.isNotEmpty() && other.build.isNotEmpty()) {
            return build > other.build
        }
        return compareBase(base, other.base) > 0
    }

    companion object {
        private const val SEPARATOR = "-build-"

        /** Parses a version name such as "1.0.0-build-20261226-090507Z". */
        fun parse(versionName: String): VersionInfo {
            val trimmed = versionName.trim()
            val index = trimmed.indexOf(SEPARATOR)
            if (index < 0) return VersionInfo(trimmed, "")
            val base = trimmed.substring(0, index)
            val build = trimmed.substring(index + SEPARATOR.length).trim()
            return VersionInfo(base.ifEmpty { trimmed }, build)
        }

        /** Compares two version names. */
        fun isNewer(candidate: String, current: String): Boolean =
            parse(candidate).isNewerThan(parse(current))

        /** Compares "1.2.3" style versions part by part. */
        fun compareBase(a: String, b: String): Int {
            val left = a.split('.')
            val right = b.split('.')
            for (i in 0 until maxOf(left.size, right.size)) {
                val l = left.getOrNull(i)?.toIntOrNull() ?: 0
                val r = right.getOrNull(i)?.toIntOrNull() ?: 0
                if (l != r) return l.compareTo(r)
            }
            return 0
        }
    }
}
