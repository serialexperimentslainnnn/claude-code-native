package dev.lain.claudejb.controller.process

class LineBuffer(private val maxLength: Int, private val onOversize: (Int) -> Unit) {

    private val buffer = StringBuilder()

    @Synchronized
    fun feed(text: String): List<String> {
        val lines = ArrayList<String>()
        val scanFrom = buffer.length
        buffer.append(text)
        var start = 0
        var newline = buffer.indexOf("\n", scanFrom)
        while (newline >= 0) {
            lines.add(buffer.substring(start, newline))
            start = newline + 1
            newline = buffer.indexOf("\n", start)
        }
        if (start > 0) buffer.delete(0, start)
        if (buffer.length > maxLength) {
            onOversize(buffer.length)
            buffer.setLength(0)
        }
        return lines
    }
}
