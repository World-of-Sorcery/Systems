package me.hektortm.wossystems.text

/** How times are shown to players. */
object TimeFormat {

    /**
     * How timers and timer leaderboards show a time: `m:ss.cc` below one hour
     * (`1:23.45`), `h:mm:ss.cc` from one hour (`1:02:03.40`).
     * Hundredths are cut off, not rounded, so a shown time is never faster than the real one.
     */
    @JvmStatic
    fun millis(ms: Long): String {
        val t = maxOf(0L, ms)
        val hundredths = (t / 10) % 100
        val seconds = (t / 1000) % 60
        val minutes = (t / 60_000) % 60
        val hours = t / 3_600_000
        return if (hours > 0) {
            String.format("%d:%02d:%02d.%02d", hours, minutes, seconds, hundredths)
        } else {
            String.format("%d:%02d.%02d", minutes, seconds, hundredths)
        }
    }

    /**
     * A remaining cooldown in seconds: `Dd HH:MM:SS` from one day, `HH:MM:SS` from one hour,
     * `MM:SS` from one minute, otherwise `SS`.
     */
    @JvmStatic
    fun cooldown(totalSeconds: Long): String {
        val days = totalSeconds / 86400
        val hours = (totalSeconds % 86400) / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            days > 0 -> String.format("%dd %02d:%02d:%02d", days, hours, minutes, seconds)
            hours > 0 -> String.format("%02d:%02d:%02d", hours, minutes, seconds)
            minutes > 0 -> String.format("%02d:%02d", minutes, seconds)
            else -> String.format("%02d", seconds)
        }
    }
}
