package me.hektortm.wossystems.systems.commands

/**
 * Placeholder manager for the basic-command system.
 *
 * Dynamic command registration is currently handled entirely by
 * `WoSSystems.registerBasicCommands()`, which reads commands from the API via
 * [CommandsDAO] and wires each one to a [BasicCommandExecutor]. This class is reserved for any
 * future runtime management logic (e.g. reloading commands without a server restart).
 */
class BasicCommandManager
