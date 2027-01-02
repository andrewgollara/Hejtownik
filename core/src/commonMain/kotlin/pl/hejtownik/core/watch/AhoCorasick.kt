package pl.hejtownik.core.watch

internal class AhoCorasick<T>(patterns: Map<String, List<T>>) {

    private val next = ArrayList<HashMap<Char, Int>>()
    private val fail = ArrayList<Int>()
    private val dict = ArrayList<Int>()
    private val payload = ArrayList<List<T>?>()

    init {
        newNode()
        for ((pattern, items) in patterns) {
            var node = 0
            for (c in pattern) {
                val child = next[node][c]
                node = if (child != null) {
                    child
                } else {
                    val created = newNode()
                    next[node][c] = created
                    created
                }
            }
            payload[node] = items
        }
        val queue = ArrayDeque<Int>()
        for (child in next[0].values) queue.addLast(child)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            for ((c, child) in next[node]) {
                var f = fail[node]
                while (f != 0 && c !in next[f]) f = fail[f]
                val target = next[f][c]
                fail[child] = if (target != null && target != child) target else 0
                dict[child] = if (payload[fail[child]] != null) fail[child] else dict[fail[child]]
                queue.addLast(child)
            }
        }
    }

    private fun newNode(): Int {
        next += HashMap(4)
        fail += 0
        dict += 0
        payload += null
        return next.size - 1
    }

    fun scan(text: String, ops: Ops?, onHit: (T) -> Unit) {
        var state = 0
        var steps = 0L
        var reported: HashSet<Int>? = null
        for (c in text) {
            steps++
            while (state != 0 && c !in next[state]) state = fail[state]
            state = next[state][c] ?: 0
            var node = if (payload[state] != null) state else dict[state]
            while (node != 0) {
                steps++
                val items = payload[node]

                if (items != null && (reported ?: HashSet<Int>().also { reported = it }).add(node)) {
                    steps += items.size
                    items.forEach(onHit)
                }
                node = dict[node]
            }
        }
        ops?.let { it.n += steps }
    }
}
