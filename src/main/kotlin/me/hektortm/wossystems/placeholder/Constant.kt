package me.hektortm.wossystems.placeholder

import me.hektortm.wossystems.database.BaseEntity
import me.hektortm.wossystems.database.annotation.Column
import me.hektortm.wossystems.database.annotation.Table

@Table("constants")
class Constant(id: String?, @field:Column(notNull = true) val value: String?) : BaseEntity(id)
