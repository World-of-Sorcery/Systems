package me.hektortm.wossystems.systems.economy

import me.hektortm.wossystems.systems.economy.EconomyDAO.ExternalChange
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

/** The "a balance changed in the portal" message from wos-api. */
class ExternalChangeTest {

    @Test
    fun readsWhoWhatAndByHowMuch() {
        val c = ExternalChange.parse("$UUID_TEXT|gold|-250|4711")
        assertThat(c).isEqualTo(ExternalChange(UUID.fromString(UUID_TEXT), "gold", -250, 4711))
    }

    @Test
    fun anythingElseIsRefused() {
        for (bad in arrayOf(
            null, "", "gold", "$UUID_TEXT|gold|10", "$UUID_TEXT||10|1",
            "not-a-uuid|gold|10|1", "$UUID_TEXT|gold|ten|1", "$UUID_TEXT|gold|10|1|extra",
        )) {
            assertThat(ExternalChange.parse(bad)).`as`("%s", bad).isNull()
        }
    }

    private companion object {
        const val UUID_TEXT = "28c63f65-52cc-47f0-8246-b16f2176da23"
    }
}
