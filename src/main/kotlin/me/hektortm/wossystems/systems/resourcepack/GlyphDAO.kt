package me.hektortm.wossystems.systems.resourcepack

import com.google.gson.JsonObject
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentRegistry
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.content.MissingAsEmpty
import java.util.logging.Logger

/**
 * The portal's font glyphs, served from wos-api (`/v1/content/rpglyphs/published`). An API
 * without glyphs (404) gives none instead of failing the preload, so players can still join; a
 * glyph without a usable codepoint is skipped (and logged) as if it were not published. The
 * letters of glyph sheets are indexed for `{text:sheet:…}`, rebuilt on every change.
 */
class GlyphDAO(registry: ContentRegistry, api: WosApi, log: Logger) {
    private val store: ContentStore<Glyph> = registry.register(
        ContentStore(
            "rpglyphs", "Glyph",
            MissingAsEmpty.of(ApiSource.flat(api, "/v1/content/rpglyphs/published", "id", { map(it) }, log), "rpglyphs", log),
        ),
    )

    @Volatile
    private var sheets: Map<String, SheetText.Sheet> = mapOf()

    init {
        store.onChange { s -> sheets = SheetText.index(s.all()) }
    }

    /** The glyph, or `null` if no such glyph is published. */
    fun get(id: String): Glyph? = store.get(id)

    /** `text` written with a glyph sheet's letters, or `null` if the sheet has none. */
    fun sheetText(sheet: String, text: String): String? = SheetText.write(sheets[sheet], text)

    companion object {
        @JvmStatic
        fun map(j: JsonObject): Glyph {
            val codepoint = Json.integer(j, "codepoint", 0)
            require(codepoint > 0 && Character.isValidCodePoint(codepoint)) { "no usable codepoint ($codepoint)" }
            return Glyph(
                Json.str(j, "id"), Json.str(j, "kind", "icon"), codepoint, Json.integer(j, "height", 0),
                Json.integer(j, "ascent", 0), Json.integer(j, "width", 0),
                Json.integer(j, "rows", 0), Json.integer(j, "offset_x", 0),
                blankToNull(Json.str(j, "sheet", null)), blankToNull(Json.str(j, "letter", null)),
                lettersOverlap(j),
            )
        }

        /** A sheet's letter overlap (0–2 px); an API from before letters_overlap sends only letters_touch (1 px). */
        @JvmStatic
        fun lettersOverlap(j: JsonObject): Int {
            if (j.has("letters_overlap")) return maxOf(0, Json.integer(j, "letters_overlap", 0))
            return if (Json.bool(j, "letters_touch", false)) 1 else 0
        }

        private fun blankToNull(s: String?): String? = if (s.isNullOrEmpty()) null else s
    }
}
