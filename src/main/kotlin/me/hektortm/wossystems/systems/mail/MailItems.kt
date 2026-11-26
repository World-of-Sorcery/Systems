package me.hektortm.wossystems.systems.mail

import com.destroystokyo.paper.profile.ProfileProperty
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.guis.GuiRules
import me.hektortm.wossystems.systems.mail.model.Mail
import me.hektortm.wossystems.systems.mail.model.MailAttachment
import me.hektortm.wossystems.systems.mail.model.MailIcon
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.ChatColor
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.logging.Logger

/** Items of the mail system: icons (a material, a custom item, a head, a pack model) and a mail's attachments. */
class MailItems(private val hub: DAOHub, private val log: Logger) {

    /** The item an icon names, or null when it names nothing that exists. */
    fun icon(icon: MailIcon?): ItemStack? {
        if (icon == null) return null
        val id = icon.id.trim { it <= ' ' }
        return when (icon.kind) {
            "citem" -> citem(id)
            "head" -> head(id)
            "model" -> model(id)
            else -> material(id, 1)
        }
    }

    /** A fresh copy of the custom item with the placeholders that need no player filled in; null if unknown. */
    private fun citem(id: String): ItemStack? = WoSSystems.getInstance().citemManager.personalize(hub.citemDAO.getCitem(id), null)

    /** What a claim gives, in order; `missing` collects what can't be built (named in the message and log). */
    fun attachments(m: Mail, missing: MutableList<String>): List<ItemStack> {
        val out = ArrayList<ItemStack>()
        for (a in m.attachments) {
            val item = attachment(a)
            if (item == null) {
                missing.add(if (a.kind == "stack") "stack" else a.id)
                log.warning("[Mail] mail " + m.id + ": can't build " + a.kind + " " + a.id)
            } else {
                out.add(item)
            }
        }
        return out
    }

    fun attachment(a: MailAttachment): ItemStack? =
        when (a.kind) {
            "citem" -> citem(a.id)?.also { it.amount = maxOf(1, a.amount) }
            "material" -> material(a.id, a.amount)
            "stack" -> Stacks.decode(a.data)
            else -> null
        }

    companion object {
        /** Text as staff type it: `&` and `§` codes and `#RRGGBB`, never italic. */
        @Suppress("DEPRECATION") // translateAlternateColorCodes: the texts are legacy-formatted
        @JvmStatic
        fun text(s: String?): Component {
            if (s.isNullOrEmpty()) return Component.empty()
            return Utils.parseColorCodes(ChatColor.translateAlternateColorCodes('&', s)).decoration(TextDecoration.ITALIC, false)
        }

        @JvmStatic
        fun material(id: String, amount: Int): ItemStack? {
            val m = Material.matchMaterial(id)
            if (m == null || !m.isItem || m.isAir) return null
            return ItemStack(m, maxOf(1, amount))
        }

        private fun head(skin: String): ItemStack? {
            val parsed = GuiRules.headSkin(skin) ?: return null
            val head = ItemStack(Material.PLAYER_HEAD)
            head.editMeta(SkullMeta::class.java) { meta ->
                if (parsed is GuiRules.Owner) {
                    meta.playerProfile = Bukkit.createProfile(parsed.name())
                } else if (parsed is GuiRules.Texture) {
                    val profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(parsed.value().toByteArray(StandardCharsets.UTF_8)))
                    profile.setProperty(ProfileProperty("textures", parsed.value()))
                    meta.playerProfile = profile
                }
            }
            return head
        }

        private fun model(id: String): ItemStack? {
            val key = NamespacedKey.fromString(if (id.contains(":")) id else "wos:$id") ?: return null
            val paper = ItemStack(Material.PAPER)
            paper.editMeta { it.setItemModel(key) }
            return paper
        }
    }
}
