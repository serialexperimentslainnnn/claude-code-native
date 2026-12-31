package dev.lain.claudejb.model.protocol.acp

class AcpEstimate {

    private var reasoningChars = 0
    private var reported = 0

    fun thought(piece: String, out: MutableList<String>) {
        reasoningChars += piece.length
        if (tokens(reasoningChars) - reported >= STEP) report(out)
    }

    fun report(out: MutableList<String>) {
        val now = tokens(reasoningChars)
        if (now == 0) return
        reported = now
        out += HostLines.thinkingTokens(now)
    }

    fun reset() {
        reasoningChars = 0
        reported = 0
    }

    companion object {
        private const val CHARS_PER_TOKEN = 4
        private const val STEP = 20

        fun tokens(chars: Int): Int = (chars + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN
    }
}
