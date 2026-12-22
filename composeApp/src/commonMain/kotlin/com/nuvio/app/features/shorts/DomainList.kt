package com.nuvio.app.features.shorts

/**
 * A big list of web addresses (one per line, "#" for notes, each also covering everything under it), the kind VPNs and
 * DNS blockers use. Kept as sorted 64-bit fingerprints: 80,000 addresses take well under 1 MB.
 */
class DomainList private constructor(private val marks: LongArray) {
    val size: Int get() = marks.size

    /** True for a listed address and for anything under it ("a.b.bad.com" when "bad.com" is listed). */
    fun covers(host: String): Boolean {
        var at = host.trim('.').lowercase()
        while ('.' in at) {
            if (has(mark(at))) return true
            at = at.substringAfter('.')
        }
        return false
    }

    private fun has(m: Long): Boolean {
        var low = 0
        var high = marks.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            when {
                marks[mid] < m -> low = mid + 1
                marks[mid] > m -> high = mid - 1
                else -> return true
            }
        }
        return false
    }

    companion object {
        fun of(lines: Sequence<String>): DomainList {
            var marks = LongArray(4_096)
            var n = 0
            lines.forEach { raw ->
                val d = raw.trim().lowercase()
                if (d.length !in 4..253 || d[0] == '#' || '.' !in d || d.any { !(it.isLetterOrDigit() || it == '.' || it == '-' || it == '_') }) return@forEach
                if (n == marks.size) marks = marks.copyOf(n * 2)
                marks[n++] = mark(d)
            }
            return DomainList(marks.copyOf(n).also { it.sort() })
        }

        /** FNV-1a, 64-bit. */
        private fun mark(s: String): Long {
            var h = -3750763034362895579L
            for (c in s) h = (h xor c.code.toLong()) * 1099511628211L
            return h
        }
    }
}
