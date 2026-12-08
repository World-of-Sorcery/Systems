package me.hektortm.wossystems.condition

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ContentRegistry
import org.assertj.core.api.Assertions.assertThat
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.time.Duration
import java.util.logging.Logger

class ConditionDAOTest {

    private fun rows(json: String): JsonArray = JsonParser.parseString(json).asJsonArray

    private fun dao(): ConditionDAO {
        val plugin = mock(Plugin::class.java)
        `when`(plugin.logger).thenReturn(Logger.getLogger("test"))
        val api = WosApi("http://127.0.0.1:1", "t", Duration.ofMillis(100), Logger.getLogger("test"))
        return ConditionDAO(ContentRegistry(plugin), api)
    }

    @Test
    fun groupsRowsByTypeAndTypeId() {
        val grouped = ConditionDAO.group(
            rows(
                """
                [{"type":"interaction","type_id":"shop:1","condition_key":"has_unlockable","value":"vip","parameter":null},
                 {"type":"interaction","type_id":"shop:1","condition_key":"has_stat","value":"coins","parameter":"10"},
                 {"type":"guislot","type_id":"menu:0:4:0","condition_key":"has_unlockable","value":"x","parameter":null}]
                """.trimIndent(),
            ),
        )

        assertThat(grouped).containsOnlyKeys("interaction:shop:1", "guislot:menu:0:4:0")
        assertThat(grouped["interaction:shop:1"]).hasSize(2)
    }

    @Test
    fun replaceChildrenRefreshesOnlyThatParentsConditions() {
        val dao = dao()
        dao.replaceChildren(
            setOf("interaction", "particle", "hologram"), "shop",
            rows(
                """
                [{"type":"interaction","type_id":"shop:1","condition_key":"old","value":"1","parameter":null},
                 {"type":"particle","type_id":"shop:2","condition_key":"old","value":"1","parameter":null}]
                """.trimIndent(),
            ),
        )
        dao.replaceChildren(
            setOf("interaction"), "shopkeeper",
            rows("""[{"type":"interaction","type_id":"shopkeeper:1","condition_key":"other","value":"1","parameter":null}]"""),
        )

        // shop is edited: its particle condition was removed, its action condition changed
        dao.replaceChildren(
            setOf("interaction", "particle", "hologram"), "shop",
            rows("""[{"type":"interaction","type_id":"shop:1","condition_key":"new","value":"2","parameter":null}]"""),
        )

        val action = dao.getConditions(ConditionType.INTERACTION, "shop:1")
        assertThat(action).hasSize(1)
        assertThat(dao.getConditions(ConditionType.PARTICLE, "shop:2")).isEmpty()
        // "shopkeeper" shares the "shop" prefix but is a different parent — untouched
        assertThat(dao.getConditions(ConditionType.INTERACTION, "shopkeeper:1")).hasSize(1)
    }
}
