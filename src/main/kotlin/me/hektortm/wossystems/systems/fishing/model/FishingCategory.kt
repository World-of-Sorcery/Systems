package me.hektortm.wossystems.systems.fishing.model

/** One category of the fishing journal, from the fishing settings; a catch names its [id]. */
data class FishingCategory(
    val id: String,
    /** As written in the portal: colour codes and placeholders are still to be filled in. */
    val name: String,
    /** What [icon] names: `material` (a Minecraft item) or `citem` (a custom item). */
    val iconKind: String = "material",
    val icon: String = "",
    /** Text under the name, one lore line per line; may be empty. */
    val description: String = "",
    /** Parent category id for nested subcategories (`""` = top-level category). */
    val parentId: String = "",
)
