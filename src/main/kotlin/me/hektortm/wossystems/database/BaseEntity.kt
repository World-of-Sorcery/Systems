package me.hektortm.wossystems.database

/** Base of the content models that have a string id (citems, GUIs, interactions, stats ...). */
abstract class BaseEntity protected constructor(val id: String?)
