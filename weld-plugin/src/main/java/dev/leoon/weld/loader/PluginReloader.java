package dev.leoon.weld.loader;

import dev.leoon.weld.WeldPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.SimplePluginManager;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Level;

/**
 * Unloads and reloads Bukkit plugins at runtime.
 *
 * <p>Bukkit has no public API for this, so we fall back to reflection on the
 * server's internals ({@link SimplePluginManager}, the command map, and the
 * plugin's {@link URLClassLoader}). This is the same approach used by PlugMan
 * and similar tools and has been stable on CraftBukkit/Spigot/Paper for many
 * years, but it is not guaranteed by any API and could break on future server
 * releases.
 *
 * <p>Reloads run on the main server thread. Calling {@link #reload(File)} from
 * an async thread will misbehave; use the Bukkit scheduler to hop to main.
 */
public final class PluginReloader {

    private final WeldPlugin weld;

    public PluginReloader(WeldPlugin weld) {
        this.weld = weld;
    }

    public ReloadResult reload(File jarFile) {
        final long start = System.currentTimeMillis();

        if (!jarFile.isFile()) {
            return ReloadResult.failed("File does not exist: " + jarFile.getName());
        }

        final String pluginName;
        try {
            pluginName = readPluginName(jarFile);
        } catch (Exception e) {
            return ReloadResult.failed("Could not read plugin.yml: " + e.getMessage());
        }
        if (pluginName == null || pluginName.isBlank()) {
            return ReloadResult.failed("plugin.yml is missing a 'name' field in " + jarFile.getName());
        }

        if ("Weld".equalsIgnoreCase(pluginName)) {
            return ReloadResult.failed("Refusing to reload Weld itself. Restart the server to update Weld.");
        }

        try {
            Plugin existing = Bukkit.getPluginManager().getPlugin(pluginName);
            if (existing != null) {
                weld.getLogger().info("Unloading existing plugin: " + pluginName);
                unload(existing);
            }

            weld.getLogger().info("Loading plugin: " + pluginName);
            Plugin loaded = Bukkit.getPluginManager().loadPlugin(jarFile);
            if (loaded == null) {
                return ReloadResult.failed("PluginManager.loadPlugin returned null for " + jarFile.getName());
            }
            loaded.onLoad();
            Bukkit.getPluginManager().enablePlugin(loaded);

            return ReloadResult.success(pluginName, System.currentTimeMillis() - start);
        } catch (Throwable t) {
            weld.getLogger().log(Level.SEVERE, "Failed to reload " + jarFile.getName(), t);
            String msg = t.getClass().getSimpleName();
            if (t.getMessage() != null) msg += ": " + t.getMessage();
            return ReloadResult.failed(msg);
        }
    }

    /**
     * Tears down a running plugin as thoroughly as Bukkit allows: disables it,
     * unregisters its listeners, tasks, services, and commands, removes it
     * from the plugin manager's internal lists, and closes its classloader.
     */
    @SuppressWarnings("unchecked")
    private void unload(Plugin plugin) throws Exception {
        final PluginManager pm = Bukkit.getPluginManager();
        final String name = plugin.getName();

        // 1. Disable. disablePlugin() will also unregister listeners + tasks,
        //    but we re-do those steps below defensively in case another plugin
        //    registered handlers on behalf of this one.
        pm.disablePlugin(plugin);

        // 2. Drop every listener registered by this plugin.
        HandlerList.unregisterAll(plugin);

        // 3. Cancel scheduled tasks.
        Bukkit.getScheduler().cancelTasks(plugin);

        // 4. Unregister services the plugin provided.
        Bukkit.getServicesManager().unregisterAll(plugin);

        // 5. Remove commands owned by this plugin from the server's command map.
        unregisterCommands(plugin);

        // 6. Remove the plugin from SimplePluginManager's internal bookkeeping.
        if (pm instanceof SimplePluginManager) {
            Field pluginsField = SimplePluginManager.class.getDeclaredField("plugins");
            pluginsField.setAccessible(true);
            List<Plugin> plugins = (List<Plugin>) pluginsField.get(pm);
            if (plugins != null) plugins.remove(plugin);

            Field lookupField = SimplePluginManager.class.getDeclaredField("lookupNames");
            lookupField.setAccessible(true);
            Map<String, Plugin> lookup = (Map<String, Plugin>) lookupField.get(pm);
            if (lookup != null) {
                lookup.remove(name);
                lookup.remove(name.toLowerCase(Locale.ROOT));
            }
        }

        // 7. Close the plugin's classloader so its classes become GC-eligible.
        //    The PluginClassLoader holds a strong reference to the Plugin instance
        //    via a 'plugin' field; null it out so the old plugin object can be
        //    collected even if the classloader itself lingers briefly.
        ClassLoader cl = plugin.getClass().getClassLoader();
        try {
            Field pluginField = cl.getClass().getDeclaredField("plugin");
            pluginField.setAccessible(true);
            pluginField.set(cl, null);
        } catch (NoSuchFieldException ignored) {
            // Not a PluginClassLoader, or internals changed. Non-fatal.
        }
        try {
            Field pluginInitField = cl.getClass().getDeclaredField("pluginInit");
            pluginInitField.setAccessible(true);
            pluginInitField.set(cl, null);
        } catch (NoSuchFieldException ignored) {
            // Ditto.
        }
        if (cl instanceof URLClassLoader ucl) {
            try {
                ucl.close();
            } catch (Exception e) {
                weld.getLogger().warning("Could not close classloader for " + name + ": " + e.getMessage());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void unregisterCommands(Plugin plugin) throws Exception {
        Server server = Bukkit.getServer();

        Field commandMapField = server.getClass().getDeclaredField("commandMap");
        commandMapField.setAccessible(true);
        CommandMap commandMap = (CommandMap) commandMapField.get(server);
        if (commandMap == null) return;

        Field knownCommandsField = commandMap.getClass().getDeclaredField("knownCommands");
        knownCommandsField.setAccessible(true);
        Map<String, Command> knownCommands = (Map<String, Command>) knownCommandsField.get(commandMap);
        if (knownCommands == null) return;

        Iterator<Map.Entry<String, Command>> it = knownCommands.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Command> entry = it.next();
            Command cmd = entry.getValue();
            if (cmd instanceof PluginCommand pc && pc.getPlugin() == plugin) {
                cmd.unregister(commandMap);
                it.remove();
            }
        }
    }

    private String readPluginName(File jar) throws Exception {
        try (JarFile jf = new JarFile(jar)) {
            JarEntry entry = jf.getJarEntry("paper-plugin.yml");
            if (entry == null) entry = jf.getJarEntry("plugin.yml");
            if (entry == null) return null;
            try (InputStream in = jf.getInputStream(entry);
                 InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                YamlConfiguration yaml = new YamlConfiguration();
                yaml.loadFromString(readAll(reader));
                return yaml.getString("name");
            }
        }
    }

    private String readAll(InputStreamReader reader) throws java.io.IOException {
        StringBuilder sb = new StringBuilder();
        char[] buf = new char[1024];
        int n;
        while ((n = reader.read(buf)) > 0) sb.append(buf, 0, n);
        return sb.toString();
    }
}
