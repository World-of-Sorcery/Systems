package me.hektortm.wossystems.systems.economy.model

import java.util.UUID

/** An open `/coinflip` bet: who offered it, how much gold, and their side ("heads" / "tails"). */
class Challenge(val challenger: UUID, val amount: Int, val choice: String)
