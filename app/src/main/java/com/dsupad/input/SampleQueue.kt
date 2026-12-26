package com.dsupad.input

/**
 * Hands sensor readings from one thread to another in order. Every reading counts, because the game adds up rotation
 * from them. If the reader stalls, the oldest go first: late motion is worse than lost motion.
 */
class SampleQueue<T>(private val capacity: Int) {
    private val lock = Object()
    private val items = ArrayDeque<T>(capacity)

    fun put(item: T) = synchronized(lock) {
        if (items.size == capacity) items.removeFirst()
        items.addLast(item)
        lock.notifyAll()
    }

    /** The oldest reading, waiting for one up to [timeoutMs]; null if none came. */
    fun take(timeoutMs: Long): T? = synchronized(lock) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (items.isEmpty()) {
            val left = (deadline - System.nanoTime()) / 1_000_000
            if (left <= 0) break
            lock.wait(left)
        }
        items.removeFirstOrNull()
    }

    fun clear() = synchronized(lock) { items.clear() }
}
