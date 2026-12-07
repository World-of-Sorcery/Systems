package me.hektortm.wossystems.systems.magic

import com.google.gson.JsonObject
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.systems.magic.model.MagicSettings
import me.hektortm.wossystems.systems.magic.model.SpellCatalog
import me.hektortm.wossystems.systems.magic.model.SpellDef
import me.hektortm.wossystems.systems.magic.model.WandSkin
import java.util.Optional

/**
 * The magic content (part 2's routes): the published spells (with the format catalogue),
 * the wand skins and the one magic settings entry. Reloaded by the webhook like every
 * content store (keys `spells`, `wandskins`, `magic`).
 */
class MagicStores(s: ApiServices) {

    private val api = s.api
    private val log = s.log

    @Volatile
    var catalog: SpellCatalog = SpellCatalog.empty()
        private set

    val spellStore: ContentStore<SpellDef> = s.content.register(ContentStore("spells", "Spell", SpellSource()))
    val skinStore: ContentStore<WandSkin> = s.content.register(
        ContentStore("wandskins", "Wand skin", ApiSource.flat(api, "/v1/content/wandskins", "id", WandSkin::parse, log)),
    )
    private val settingsStore: ContentStore<MagicSettings> = s.content.register(ContentStore("magic", "Magic settings", SettingsSource()))

    fun spell(id: String?): SpellDef? = spellStore.get(id)

    fun spells(): Collection<SpellDef> = spellStore.all()

    fun skin(id: String?): WandSkin? = skinStore.get(id)

    fun skins(): Collection<WandSkin> = skinStore.all()

    /** The settings; the defaults until they are loaded. */
    val settings: MagicSettings
        get() = settingsStore.get(SETTINGS_ID) ?: MagicSettings.defaults()

    /**
     * A spell's draft as a spell to cast (`/spell test`); null when it doesn't exist.
     * Blocking: never on the main thread.
     */
    @Throws(ApiException::class)
    fun fetchDraft(id: String): SpellDef? {
        val json = api.getJson(SPELLS + "/" + ApiWriter.seg(id))
        if (json == null || !json.isJsonObject) return null
        val draft = json.asJsonObject.deepCopy()
        draft.addProperty("spell_id", Json.str(draft, "id", id))
        draft.addProperty("version", 0)
        return SpellDef.parse(draft, catalog)
    }

    /** The newest published version of every spell, read with the catalogue. */
    private inner class SpellSource : ContentStore.Source<SpellDef> {
        override fun loadAll(): Map<String, SpellDef> {
            val cat = api.getJson("$SPELLS/catalog")
            if (cat != null && cat.isJsonObject) catalog = SpellCatalog.parse(cat.asJsonObject)
            val out = LinkedHashMap<String, SpellDef>()
            val list = api.getJson("$SPELLS/published")
            if (list == null || !list.isJsonArray) return out
            for (e in list.asJsonArray) {
                if (!e.isJsonObject) continue
                try {
                    val d = SpellDef.parse(e.asJsonObject, catalog)
                    if (d.warnings.isNotEmpty()) log.warning("[Magic] spell " + d.id + ": parts skipped " + d.warnings)
                    out[d.id] = d
                } catch (ex: RuntimeException) {
                    log.warning("[Magic] skipped a published spell — $ex")
                }
            }
            return out
        }

        /** One spell: the published list is small, so it is read whole. */
        override fun loadOne(id: String): Optional<SpellDef> = Optional.ofNullable(loadAll()[id])
    }

    private inner class SettingsSource : ContentStore.Source<MagicSettings> {
        override fun loadAll(): Map<String, MagicSettings> {
            val json = api.getJson("/v1/content/magic")
            val s = if (json != null && json.isJsonObject) Json.`object`(json.asJsonObject, "settings") else JsonObject()
            return mapOf(SETTINGS_ID to MagicSettings.parse(s))
        }

        override fun loadOne(id: String): Optional<MagicSettings> = Optional.ofNullable(loadAll()[SETTINGS_ID])
    }

    companion object {
        private const val SPELLS = "/v1/content/spells"
        const val SETTINGS_ID = "magic"
    }
}
