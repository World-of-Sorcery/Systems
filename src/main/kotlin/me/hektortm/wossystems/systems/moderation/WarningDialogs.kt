package me.hektortm.wossystems.systems.moderation

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import me.hektortm.wossystems.player.PlayerSession
import net.kyori.adventure.text.event.ClickCallback
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Executor
import java.util.logging.Logger

/**
 * Shows a player their unconfirmed warnings, one dialog after the other, oldest first: at once while online, else after
 * the join. "I understand" is saved in the API; a warning whose answer could not be saved comes back at the next join.
 */
class WarningDialogs(
    private val client: ModerationClient,
    private val session: (UUID) -> PlayerSession?,
    private val putAway: (Player) -> Unit,
    private val show: (Player, ModerationEntry, () -> Unit) -> Unit,
    private val later: (Long, () -> Unit) -> Unit,
    private val onMain: Executor,
    private val log: Logger,
) : Listener {

    fun next(session: PlayerSession): ModerationEntry? = session.warnings.firstOrNull()

    /** Main thread. */
    fun showNext(player: Player) {
        if (!player.isOnline) return
        val warning = session(player.uniqueId)?.let(::next) ?: return
        putAway(player) // a mail package being sent: its own dialog is gone after this one
        show(player, warning) { confirmed(player, warning) }
    }

    private fun confirmed(player: Player, warning: ModerationEntry) {
        client.confirm(warning.id).whenComplete { _, err ->
            onMain.execute {
                if (err != null) {
                    log.warning("[Moderation] warning ${warning.id} not confirmed, it comes back at the next join: ${err.cause?.message ?: err.message}")
                } else {
                    session(player.uniqueId)?.warnings?.removeIf { it.id == warning.id }
                    showNext(player)
                }
            }
        }
    }

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) {
        later(JOIN_DELAY_TICKS) { showNext(event.player) }
    }

    companion object {
        private const val JOIN_DELAY_TICKS = 60L
        private val ONCE: ClickCallback.Options = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofHours(12)).build()

        /** The real `show`: one button, no closing with Escape. */
        @Suppress("UnstableApiUsage") // Paper's dialog API
        fun screen(texts: ModerationTexts, onMain: Executor): (Player, ModerationEntry, () -> Unit) -> Unit = { player, warning, confirm ->
            val button = ActionButton.builder(texts.warningButton())
                .action(DialogAction.customClick({ _, _ -> onMain.execute(confirm) }, ONCE))
                .build()
            player.showDialog(
                Dialog.create { factory ->
                    factory.empty()
                        .base(
                            DialogBase.builder(texts.warningTitle())
                                .canCloseWithEscape(false)
                                .body(listOf(DialogBody.plainMessage(texts.warningBody(warning), 300)))
                                .build(),
                        )
                        .type(DialogType.notice(button))
                },
            )
        }
    }
}
