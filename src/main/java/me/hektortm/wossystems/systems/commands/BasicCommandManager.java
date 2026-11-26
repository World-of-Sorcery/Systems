package me.hektortm.wossystems.systems.commands;

/**
 * Placeholder manager for the basic-command system.
 *
 * <p>Dynamic command registration is currently handled entirely by
 * {@link me.hektortm.wossystems.WoSSystems#registerBasicCommands()}, which
 * reads commands from the database via
 * {@link me.hektortm.wossystems.systems.commands.CommandsDAO} and wires each one
 * to a {@link BasicCommandExecutor}.  This class is reserved for any future
 * runtime management logic (e.g. reloading commands without a server restart).</p>
 */
public class BasicCommandManager {


}
