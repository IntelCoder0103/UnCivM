package com.unciv.ui.screens

/**
 * How far the game's start has got, for the start screen's bar: each part (the images, the rules, the menu) has a
 * weight, its rough share of the waiting, and a number of steps. Parts may be added and advanced from any thread.
 */
class LoadingProgress {
    private class Part(val weight: Float, val steps: Int) {
        var done = 0
    }

    private val parts = LinkedHashMap<String, Part>()

    @Synchronized
    fun expect(name: String, weight: Float, steps: Int) {
        parts[name] = Part(weight, steps.coerceAtLeast(1))
    }

    @Synchronized
    fun advance(name: String, steps: Int = 1) {
        val part = parts[name] ?: return
        part.done = (part.done + steps).coerceAtMost(part.steps)
    }

    @Synchronized
    fun finish(name: String) {
        val part = parts[name] ?: return
        part.done = part.steps
    }

    /** 0 to 1 */
    val fraction: Float
        @Synchronized get() {
            val total = parts.values.sumOf { it.weight.toDouble() }
            if (total <= 0.0) return 0f
            return (parts.values.sumOf { it.weight.toDouble() * it.done / it.steps } / total).toFloat()
        }
}
