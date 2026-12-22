package me.hektortm.wossystems.systems.mail

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.citems.StashListener
import me.hektortm.wossystems.systems.mail.model.Mail
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickEvent
import org.bukkit.Bukkit
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import java.util.UUID
import java.util.concurrent.CompletableFuture

/**
 * The mailbox in game: opening it, letters, deleting, player packages and the notices on join and when mail arrives;
 * claiming is [MailClaims]. Every API call runs off the server thread; what touches
 * the game runs on it.
 */
class MailService(private val plugin: WoSSystems, hub: DAOHub, private val client: MailClient) : Listener {

    private val items = MailItems(hub, plugin.logger)
    private val gui = MailboxGui(this, items, { lang(it) }, { text -> plugin.placeholderResolver.resolvePlaceholders(text, null) ?: "" })
    private val letters = LetterDialog(items, { lang(it) }, { text, p -> plugin.placeholderResolver.resolvePlaceholders(text, p) ?: "" })
    private val sendBox: SendBox = SendBox(
        { recipient, sender, subject, body, attachments -> client.sendPlayerMail(recipient, sender, subject, body, attachments) },
        { stack -> Stacks.attachment(stack, CitemManager.citemIdOf(stack)) },
        { StashListener.isUnstashable(it) },
        { p, back -> plugin.itemDelivery.give(p, back, "Package returned") },
        { main(it) },
        { p, key, replacements -> Utils.success(p, "mail", key, *replacements) },
        { System.currentTimeMillis() },
        { mutedNotice(it) },
    ).texts { lang(it) }

    private val claims = MailClaims(plugin, client, items, { main(it) }, { p, h -> reopen(p, h) })

    @Volatile
    private var settings: MailSettings = MailSettings.parse(null)

    /** The player-mail chest and dialog (a listener of its own). */
    fun sendBox(): SendBox = sendBox

    fun gui(): MailboxGui = gui

    fun lang(key: String): String = plugin.langManager.getMessage("mail", key) ?: key

    private fun main(task: Runnable) {
        Bukkit.getScheduler().runTask(plugin, task)
    }

    private fun mutedNotice(p: Player): Component? = plugin.moderation?.mutedNotice(p)

    /** Loads the look from the API (at start and on the "mail" webhook). */
    fun reloadSettings() {
        client.settings().thenAccept { json -> settings = MailSettings.parse(json) }
            .exceptionally { e ->
                plugin.logger.warning("[Mail] settings not loaded: " + e.message)
                null
            }
    }

    // ─── opening ───

    /** Opens a mailbox (the viewer's own, or read-only someone else's). */
    fun open(viewer: Player, owner: UUID, ownerName: String, readOnly: Boolean, page: Int) {
        client.list(owner, null, SHOWN).whenComplete { box, err ->
            main {
                if (!viewer.isOnline) return@main
                if (err != null) {
                    Utils.error(viewer, "mail", "error.unavailable")
                    return@main
                }
                if (box.items.isEmpty() && !readOnly) Utils.success(viewer, "mail", "box.empty")
                gui.open(viewer, owner, ownerName, readOnly, page, box.items, settings)
            }
        }
    }

    fun reopen(viewer: Player, h: MailboxGui.Holder) {
        open(viewer, h.owner, h.ownerName, h.readOnly, h.page)
    }

    fun openLetter(viewer: Player, h: MailboxGui.Holder, m: Mail) {
        viewer.closeInventory()
        if (!h.readOnly && !m.read()) client.read(h.owner, m.id)
        viewer.showDialog(
            letters.build(viewer, h.owner, m, settings, h.readOnly, object : LetterDialog.Actions {
                override fun claim() {
                    claims.claimOne(viewer, m) { reopen(viewer, h) }
                }

                override fun delete() {
                    askDelete(viewer, h, m)
                }

                override fun back() {
                    reopen(viewer, h)
                }
            }),
        )
    }

    fun button(viewer: Player, h: MailboxGui.Holder, name: String) {
        when (name) {
            "prev" -> open(viewer, h.owner, h.ownerName, h.readOnly, h.page - 1)
            "next" -> open(viewer, h.owner, h.ownerName, h.readOnly, h.page + 1)
            "claim_all" -> claims.claimAll(viewer, h)
            "delete_read" -> deleteRead(viewer, h)
            else -> viewer.closeInventory()
        }
    }

    // ─── deleting ───

    private fun askDelete(p: Player, h: MailboxGui.Holder, m: Mail) {
        if (m.claimable && !m.claimed()) {
            p.showDialog(letters.confirmDelete({ delete(p, h, m) }, { reopen(p, h) }))
            return
        }
        delete(p, h, m)
    }

    private fun delete(p: Player, h: MailboxGui.Holder, m: Mail) {
        client.delete(h.owner, m.id).whenComplete { _, err ->
            main {
                Utils.success(p, "mail", if (err == null) "delete.done" else "error.unavailable")
                reopen(p, h)
            }
        }
    }

    private fun deleteRead(p: Player, h: MailboxGui.Holder) {
        val calls = h.mails.filter { MailRules.status(it) == "claimed" || MailRules.status(it) == "read" }.map { client.delete(h.owner, it.id) }
        val n = calls.size
        CompletableFuture.allOf(*calls.toTypedArray()).whenComplete { _, _ ->
            main {
                Utils.success(p, "mail", "delete.read-done", "%count%", n.toString())
                reopen(p, h)
            }
        }
    }

    // ─── player mail ───

    /** `/mail send <player>`: the package chest for that player (who must have joined, and isn't the sender). */
    fun startPackage(sender: Player, recipient: String) {
        mutedNotice(sender)?.let {
            sender.sendMessage(it)
            return
        }
        val online = Bukkit.getPlayerExact(recipient)
        val uuid = if (online != null) CompletableFuture.completedFuture(online.uniqueId) else client.uuidOf(recipient)
        uuid.whenComplete { id, err ->
            main {
                if (!sender.isOnline) return@main
                when {
                    err != null -> Utils.error(sender, "mail", "send.unknown", "%player%", recipient)
                    id == sender.uniqueId -> Utils.error(sender, "mail", "send.self")
                    else -> sendBox.open(sender, id, online?.name ?: recipient)
                }
            }
        }
    }

    // ─── notices ───

    /** The "player_mail" webhook: the player got mail while online. */
    fun arrived(uuid: String) {
        val player = try {
            Bukkit.getPlayer(UUID.fromString(uuid))
        } catch (e: IllegalArgumentException) {
            return
        } ?: return
        client.list(player.uniqueId, null, 1).thenAccept { box ->
            main {
                if (!player.isOnline || box.items.isEmpty()) return@main
                val newest = box.items[0]
                Utils.success(player, "mail", "notice.arrived", "%sender%", MailRules.senderLine(newest, lang("box.server")), "%subject%", newest.subject)
                player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f)
                if (box.unclaimed >= MailRules.LIMIT) Utils.success(player, "mail", "notice.full", "%count%", box.unclaimed.toString())
            }
        }
    }

    /** On join: "You have N new mail", clickable, when there is some (after the session had time to load). */
    @EventHandler
    fun onJoin(e: PlayerJoinEvent) {
        val p = e.player
        Bukkit.getScheduler().runTaskLater(plugin, Runnable {
            if (!p.isOnline) return@Runnable
            client.list(p.uniqueId, null, 0).thenAccept { box ->
                main {
                    val count = maxOf(box.unread, box.unclaimed)
                    if (count <= 0 || !p.isOnline) return@main
                    p.sendMessage(MailItems.text(lang("notice.join").replace("%count%", count.toString())).clickEvent(ClickEvent.runCommand("/mail")))
                }
            }
        }, 40L)
    }

    companion object {
        /** How many of the newest mails a mailbox shows (pages over them). */
        private const val SHOWN = 200
    }
}
