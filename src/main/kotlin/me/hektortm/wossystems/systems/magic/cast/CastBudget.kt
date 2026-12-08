package me.hektortm.wossystems.systems.magic.cast

import me.hektortm.wossystems.systems.magic.model.SpellCatalog

/**
 * What one cast may still do, shared by all its nodes, also inside Cast spell (more-nodes
 * spec §3.4): node runs, items + falling blocks, displays, fake blocks and fragments. The Cast spell
 * nesting depth is not here: it belongs to each nested run, so a delayed node deep inside
 * one still counts its depth. Main thread only.
 */
class CastBudget(private val limits: SpellCatalog.Limits) {

    private var runs = 0
    private var items = 0
    private var displays = 0
    private var fakeBlocks = 0
    private var fragments = 0
    private var over = false

    /** One more node run; false once `max_runs` are used. */
    fun run(): Boolean {
        if (runs >= limits.maxRuns) return false
        runs++
        return true
    }

    /** Takes as many of `n` items as still fit and returns that count. */
    fun itemsTaken(n: Int): Int {
        val take = maxOf(0, minOf(n, limits.maxItems - items))
        items += take
        return take
    }

    /** Takes what fits of `n` items; false when none fit. */
    fun items(n: Int): Boolean = itemsTaken(n) > 0

    fun display(): Boolean {
        if (displays >= limits.maxDisplays) return false
        displays++
        return true
    }

    /** Takes as many of `n` fragments as still fit and returns that count. */
    fun fragments(n: Int): Int {
        val take = maxOf(0, minOf(n, limits.maxFragments - fragments))
        fragments += take
        return take
    }

    /** Takes as many of `n` fake blocks as still fit and returns that count. */
    fun fakeBlocks(n: Int): Int {
        val take = maxOf(0, minOf(n, limits.maxFakeBlocks - fakeBlocks))
        fakeBlocks += take
        return take
    }

    /** True the first time only: the server log says once per cast that the budget ran out. */
    fun firstOver(): Boolean {
        if (over) return false
        over = true
        return true
    }
}
