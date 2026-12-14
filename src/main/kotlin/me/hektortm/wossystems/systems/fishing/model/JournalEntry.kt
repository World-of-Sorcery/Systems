package me.hektortm.wossystems.systems.fishing.model

/** One line of a player's fishing journal: how many of a catch they have, and the biggest one's size in cm (if it has sizes). */
data class JournalEntry(val caught: Int, val bestSize: Double?)
