package me.hektortm.wossystems.systems.magic.model

import com.google.gson.JsonParser
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class SpellModelTest {

    /** A cut-down catalogue in the API's shape (GET /v1/content/spells/catalog). */
    private val catalogJson = """
        {"version":4,
         "settings":[{"key":"mana_cost","type":"number","default":10},{"key":"cooldown","type":"number","default":2},
                     {"key":"condition_match","type":"choice","default":"all"},{"key":"cast_color","type":"color","default":"wand"}],
         "kinds":[
           {"type":"projectile","category":"shape","fields":[{"key":"range","type":"number","default":16},
              {"key":"gravity","type":"boolean","default":false},{"key":"pierce","type":"integer","default":0},
              {"key":"particle","type":"particle","default":"dust"}],
            "outlets":[{"key":"on_hit_entity","has_entity":true},{"key":"on_hit_block","has_entity":false}]},
           {"type":"damage","category":"effect","entity_effect":true,"harmful":true,"fields":[{"key":"amount","type":"number","default":4},
              {"key":"affects","type":"choice","default":"all"}],"outlets":[]},
           {"type":"teleport","category":"effect","harmful":true,"harmless_when":{"who":["caster"]},"fields":[{"key":"who","type":"choice","default":"caster"},{"key":"to","type":"choice","default":"point"}],"outlets":[]},
           {"type":"heal","category":"effect","entity_effect":true,"fields":[{"key":"amount","type":"number","default":4}],"outlets":[]},
           {"type":"run_actions","category":"effect","fields":[{"key":"commands","type":"commands"}],"outlets":[]},
           {"type":"at_level","category":"flow","fields":[{"key":"level","type":"integer","default":2}],"outlets":[{"key":"then","has_entity":false}]}
         ],
         "limits":{"max_nodes":60,"max_depth":6,"max_shapes":10,"max_areas":4,"max_commands":20,"area_entities_per_tick":16,"max_runs":500,"max_items":64,"max_displays":16,"max_fake_blocks":200,"max_cast_depth":2}}
        """

    private fun catalog(): SpellCatalog = SpellCatalog.parse(JsonParser.parseString(catalogJson).asJsonObject)

    private fun spell(settings: String, graph: String): SpellDef {
        val v = JsonParser.parseString(
            """{"spell_id":"ember","version":3,"name":"Ember Bolt","description":"Hot","icon":"ember_icon","settings":$settings,"graph":$graph}""",
        ).asJsonObject
        return SpellDef.parse(v, catalog())
    }

    @Test
    fun readsTheSpellbookIcon() {
        assertThat(spell("""{"book_icon":"fire_orb"}""", """{"on_cast":[]}""").bookIcon()).isEqualTo("fire_orb")
        assertThat(spell("{}", """{"on_cast":[]}""").bookIcon()).isEmpty()
    }

    @Test
    fun readsTheVersionAndFillsDefaults() {
        val d = spell("""{"mana_cost":25}""", """{"on_cast":[{"type":"projectile","range":20,"on_hit_entity":[{"type":"damage"}]}]}""")
        assertThat(d.id).isEqualTo("ember")
        assertThat(d.version).isEqualTo(3)
        assertThat(d.name()).isEqualTo("Ember Bolt")
        assertThat(d.icon).isEqualTo("ember_icon")
        assertThat(d.manaCost()).isEqualTo(25.0)
        assertThat(d.cooldown()).isEqualTo(2.0) // the catalogue's default
        assertThat(d.matchOne()).isFalse()
        assertThat(d.castColor()).isEqualTo("wand")
        val bolt = d.roots[0]
        assertThat(bolt.type).isEqualTo("projectile")
        assertThat(bolt.num("range")).isEqualTo(20.0)
        assertThat(bolt.bool("gravity")).isFalse()
        assertThat(bolt.str("particle")).isEqualTo("dust")
        assertThat(bolt.children("on_hit_entity")).hasSize(1)
        val hit = bolt.children("on_hit_entity")[0]
        assertThat(hit.num("amount")).isEqualTo(4.0)
        assertThat(hit.str("affects")).isEqualTo("all")
        assertThat(hit.isEntityEffect).isTrue()
        assertThat(bolt.children("on_hit_block")).isEmpty()
        assertThat(d.warnings).isEmpty()
    }

    @Test
    fun aWrongJsonTypeTakesTheDefault() {
        val d = spell("""{"mana_cost":"lots"}""", """{"on_cast":[{"type":"projectile","range":"far","pierce":2.7}]}""")
        assertThat(d.manaCost()).isEqualTo(10.0)
        assertThat(d.roots[0].num("range")).isEqualTo(16.0)
        assertThat(d.roots[0].integer("pierce")).isEqualTo(2)
    }

    @Test
    fun unknownNodesAreSkippedWithAWarning() {
        val d = spell("{}", """{"on_cast":[{"type":"meteor"},{"type":"run_actions","commands":["say hi","say {caster}"]},5]}""")
        assertThat(d.roots.map { it.type }).containsExactly("run_actions")
        assertThat(d.roots[0].strings("commands")).containsExactly("say hi", "say {caster}")
        assertThat(d.warnings).hasSize(2)
    }

    @Test
    fun onlyTheCataloguesOutletsAreRead() {
        val d = spell(
            "{}",
            """{"on_cast":[{"type":"projectile","on_enter":[{"type":"damage"}],"on_hit_block":[{"type":"damage","affects":"caster"}]}]}""",
        )
        val bolt = d.roots[0]
        assertThat(bolt.children("on_enter")).isEmpty()
        assertThat(bolt.children("on_hit_block")).hasSize(1)
    }

    @Test
    fun conditionsAndLimits() {
        val d = spell("""{"condition_match":"one","conditions":[{"condition_key":"has_unlockable","value":"a"}]}""", "{}")
        assertThat(d.matchOne()).isTrue()
        assertThat(d.conditions()).hasSize(1)
        assertThat(d.roots).isEmpty()
        assertThat(catalog().limits.areaEntitiesPerTick).isEqualTo(16)
    }

    @Test
    fun magicSettingsAndSkins() {
        val s = MagicSettings.parse(JsonParser.parseString("""{"start_mana":50,"wand_color":{"hue_min":10,"hue_max":20}}""").asJsonObject)
        assertThat(s.startMana).isEqualTo(50.0)
        assertThat(s.startMaxMana).isEqualTo(100.0)
        assertThat(s.wandColor.hueMin).isEqualTo(10.0)
        assertThat(s.wandColor.satMin).isEqualTo(50.0)
        assertThat(s.hubEnabled).isFalse()
        val k = WandSkin.parse(
            JsonParser.parseString("""{"id":"oak","name":"Oak","item_model":"wos:wand_oak","tint":false,"unlockable":null}""").asJsonObject,
        )
        assertThat(k).isEqualTo(WandSkin("oak", "Oak", "wos:wand_oak", false, null))
    }

    @Test
    fun readsHarmfulAndLimits() {
        val cat = catalog()
        assertThat(cat.limits.maxRuns).isEqualTo(500)
        assertThat(cat.limits.maxItems).isEqualTo(64)
        assertThat(cat.limits.maxDisplays).isEqualTo(16)
        assertThat(cat.limits.maxFakeBlocks).isEqualTo(200)
        assertThat(cat.limits.maxCastDepth).isEqualTo(2)

        val d = spell(
            "{}",
            """{"on_cast":[{"type":"damage"},{"type":"teleport","who":"target"},{"type":"teleport","who":"caster"},{"type":"heal"}]}""",
        )
        val (damage, teleportTarget, teleportCaster, heal) = d.roots

        assertThat(damage.kind.harmful(damage)).isTrue()
        assertThat(teleportTarget.kind.harmful(teleportTarget)).isTrue()
        assertThat(teleportCaster.kind.harmful(teleportCaster)).isFalse()
        assertThat(heal.kind.harmful(heal)).isFalse()
    }

    // ── use nodes: one node run from several places (feature request #25) ──

    @Test
    fun aUseRunsTheSameNodeUnderASecondParent() {
        val d = spell("{}", """{"on_cast":[
            {"id":"a","type":"projectile","on_hit_entity":[{"id":"hit","type":"damage","amount":6}]},
            {"id":"b","type":"projectile","on_hit_entity":[{"id":"u1","type":"use","node":"hit"}]}]}""")
        val first = d.roots[0].children("on_hit_entity")[0]
        val second = d.roots[1].children("on_hit_entity")[0]
        assertThat(second).isSameAs(first)
        assertThat(second.num("amount")).isEqualTo(6.0)
        assertThat(d.warnings).isEmpty()
    }

    @Test
    fun aUseBeforeItsHomeStillResolves() {
        val d = spell("{}", """{"on_cast":[
            {"id":"u1","type":"use","node":"hit"},
            {"id":"a","type":"projectile","on_hit_entity":[{"id":"hit","type":"damage"}]}]}""")
        assertThat(d.roots[0]).isSameAs(d.roots[1].children("on_hit_entity")[0])
        assertThat(d.warnings).isEmpty()
    }

    @Test
    fun aBadUseIsSkippedWithAWarning() {
        val d = spell("{}", """{"on_cast":[
            {"id":"u1","type":"use","node":"nope"},
            {"id":"u2","type":"use","node":"u1"},
            {"id":"a","type":"projectile","on_hit_entity":[{"id":"u3","type":"use","node":"a"},{"id":"h","type":"heal"}]}]}""")
        assertThat(d.roots).hasSize(1)
        assertThat(d.roots[0].children("on_hit_entity").map { it.type }).containsExactly("heal")
        assertThat(d.warnings).containsExactly(
            "on_cast[0]: use of 'nope': there is no such node",
            "on_cast[1]: use of 'u1': a use can't run another use",
            "on_cast[2].on_hit_entity[0]: use of 'a' sits inside it",
        )
    }

    @Test
    fun useRunsATargetInsideAnExcludedAtLevel() {
        val d = spell("{}", """{"on_cast":[
            {"id":"lv","type":"at_level","level":3,"then":[{"id":"hit","type":"heal"}]},
            {"id":"u1","type":"use","node":"hit"},
            {"id":"u2","type":"use","node":"lv"}]}""")
        assertThat(d.level).isEqualTo(1)
        assertThat(d.roots.map { it.id }).containsExactly("hit")
        assertThat(d.warnings).isEmpty()
    }
}
