package me.hektortm.wossystems.systems.magic.cast

import com.google.gson.JsonParser
import me.hektortm.wosCore.pvp.PvpCheck
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.action.ActionHandler
import me.hektortm.wossystems.systems.magic.model.SpellCatalog
import me.hektortm.wossystems.systems.magic.model.SpellDef
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.util.Vector
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.contains
import org.mockito.ArgumentMatchers.eq
import org.mockito.ArgumentMatchers.same
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.logging.Level
import java.util.logging.Logger

/** The coordinator of a cast: node order, one failure logged once, the caster leaving, the run budget and Cast spell's depth. */
class SpellRunTest {

    private val caster = mock(Player::class.java).also {
        `when`(it.isOnline).thenReturn(true)
        `when`(it.name).thenReturn("Alex")
        `when`(it.location).thenReturn(Location(null, 0.0, 64.0, 0.0))
    }
    private val actions = mock(ActionHandler::class.java)
    private val logger = mock(Logger::class.java)
    private val plugin = mock(WoSSystems::class.java).also {
        `when`(it.actionHandler).thenReturn(actions)
        `when`(it.logger).thenReturn(logger)
    }

    private fun spell(onCast: String, maxRuns: Int = 500): SpellDef {
        val catalog = SpellCatalog.parse(
            JsonParser.parseString(
                """
                {"version":1,"settings":[],
                 "kinds":[{"type":"run_actions","category":"effect","fields":[{"key":"commands","type":"commands"},{"key":"who","type":"choice","default":"caster"}],"outlets":[]},
                          {"type":"cast_spell","category":"flow","fields":[{"key":"spell","type":"string","default":""}],"outlets":[]}],
                 "limits":{"max_runs":$maxRuns,"max_cast_depth":2}}
                """,
            ).asJsonObject,
        )
        val v = JsonParser.parseString("""{"spell_id":"ember","version":1,"name":"Ember","settings":{},"graph":{"on_cast":$onCast}}""").asJsonObject
        return SpellDef.parse(v, catalog)
    }

    private fun command(line: String) = """{"type":"run_actions","commands":["$line"]}"""

    private fun cast(d: SpellDef) {
        val services = SpellRun.Services(
            ClickRouter(), mock(SpellLitter::class.java), Barriers(), mock(TimedStates::class.java), mock(SpellVisuals::class.java),
            mock(SpellLocks::class.java), { id -> if (id == d.id) d else null }, { null },
        )
        SpellRun(plugin, caster, d, "#FFFFFF", 0.0, mock(PvpCheck::class.java), SpellDeaths(), SpellRun.XpSink.NONE, mock(FallGuard::class.java), services)
            .run(d.roots, SpellRun.Ctx.of(Location(null, 1.0, 2.0, 3.0), Vector(0, 0, 1), null, caster, 0.0))
    }

    private fun ran(line: String): List<String> = listOf(line)

    @Test
    fun nodesRunInOrderWithTheirPlaceholdersFilled() {
        cast(spell("[${command("say {caster} {x} {world}")}, ${command("say two")}]"))
        val order = inOrder(actions)
        order.verify(actions).executeActions(caster, ran("say Alex 1.00 "), ActionHandler.SourceType.SPELL, "ember", null)
        order.verify(actions).executeActions(caster, ran("say two"), ActionHandler.SourceType.SPELL, "ember", null)
    }

    @Test
    fun aFailingNodeIsLoggedOnceAndTheRestRuns() {
        doThrow(IllegalStateException("one")).`when`(actions).executeActions(caster, ran("a"), ActionHandler.SourceType.SPELL, "ember", null)
        doThrow(IllegalStateException("two")).`when`(actions).executeActions(caster, ran("b"), ActionHandler.SourceType.SPELL, "ember", null)
        cast(spell("[${command("a")}, ${command("b")}, ${command("c")}]"))
        verify(actions).executeActions(caster, ran("c"), ActionHandler.SourceType.SPELL, "ember", null)
        verify(logger, times(1)).log(same(Level.WARNING), contains("node run_actions failed"), any(Throwable::class.java))
    }

    @Test
    fun nothingRunsOnceTheCasterLeft() {
        `when`(caster.isOnline).thenReturn(false)
        cast(spell("[${command("a")}]"))
        verify(actions, never()).executeActions(caster, ran("a"), ActionHandler.SourceType.SPELL, "ember", null)
    }

    @Test
    fun nodeRunsStopAtTheBudgetWithOneWarning() {
        cast(spell("[${command("a")}, ${command("b")}, ${command("c")}]", maxRuns = 2))
        verify(actions).executeActions(caster, ran("b"), ActionHandler.SourceType.SPELL, "ember", null)
        verify(actions, never()).executeActions(caster, ran("c"), ActionHandler.SourceType.SPELL, "ember", null)
        verify(logger, times(1)).warning(contains("over its node runs budget"))
    }

    @Test
    fun castSpellRunsTheInnerSpellUpToTheDepthLimit() {
        cast(spell("""[${command("x")}, {"type":"cast_spell","spell":"ember"}]"""))
        // the spell itself, then cast by itself twice (max_cast_depth 2), then refused
        verify(actions, times(3)).executeActions(caster, ran("x"), ActionHandler.SourceType.SPELL, "ember", null)
        verify(logger, times(1)).warning(eq("[Magic] spell ember cast by Alex: over its cast_spell depth budget, the rest is skipped"))
    }
}
