package me.hektortm.wossystems.systems.mail

import me.hektortm.wossystems.systems.mail.model.MailAttachment
import org.bukkit.ChatColor
import org.bukkit.inventory.ItemStack
import java.util.Base64
import java.util.Locale

/** Exact items in mail: Paper's own item bytes, base64 in the attachment JSON, plus a plain summary for the portal. */
object Stacks {

    @JvmStatic
    fun encode(stack: ItemStack): String = Base64.getEncoder().encodeToString(stack.serializeAsBytes())

    /** The item, or null when the bytes can't be read back (a version change); the mail then keeps it. */
    @JvmStatic
    fun decode(data: String?): ItemStack? {
        if (data.isNullOrEmpty()) return null
        return try {
            ItemStack.deserializeBytes(Base64.getDecoder().decode(data))
        } catch (e: RuntimeException) {
            null
        }
    }

    /** Material, amount, the name without colours, and the custom item id (empty for a vanilla item). */
    @Suppress("DEPRECATION") // the legacy name string is what stripColor reads
    @JvmStatic
    fun summary(stack: ItemStack, citemId: String?): MailAttachment.Summary {
        var name = ""
        if (stack.hasItemMeta()) {
            val meta = stack.itemMeta
            if (meta != null && meta.hasDisplayName()) name = ChatColor.stripColor(meta.displayName) ?: ""
        }
        return MailAttachment.Summary(stack.type.name.lowercase(Locale.ROOT), stack.amount, name, citemId ?: "")
    }

    @JvmStatic
    fun attachment(stack: ItemStack, citemId: String?): MailAttachment = MailAttachment.stack(encode(stack), summary(stack, citemId))
}
