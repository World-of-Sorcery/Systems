package me.hektortm.wossystems.condition

enum class ConditionType(val type: String) {
    INTERACTION("interaction"),
    GUISLOT("guislot"),
    PARTICLE("particle"),
    HOLOGRAM("hologram"),
    DISPLAY("display"),
    NPCLOOK("npclook"),
    CSCREEN("cscreen"),

    /** A custom screen button's conditions to click, checked with the typed values. */
    CSCREEN_CLICK("cscreen_click"),
    RECIPE("recipe"),

    /** A fishing catch's conditions (type id `<catch id>:catch`). */
    FISHING("fishing"),
}
