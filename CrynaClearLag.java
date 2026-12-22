package dev.cryna.clearlag;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class CrynaClearLag extends JavaPlugin implements CommandExecutor, TabCompleter {
    private final MiniMessage mini = MiniMessage.miniMessage();
    private BukkitTask timerTask;
    private int remaining;
    private FileSet files;

    @Override public void onEnable() {
        saveDefaultConfig();
        saveResource("messages.yml", false);
        saveResource("sounds.yml", false);
        reloadFiles();
        Objects.requireNonNull(getCommand("crynaclear")).setExecutor(this);
        Objects.requireNonNull(getCommand("crynaclear")).setTabCompleter(this);
        startTimer();
        getLogger().info("CrynaClearLag enabled. Timer: " + getConfig().getInt("settings.interval-seconds") + " seconds.");
    }

    @Override public void onDisable() { if (timerTask != null) timerTask.cancel(); }

    private void reloadFiles() {
        reloadConfig();
        files = new FileSet(org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(new java.io.File(getDataFolder(), "messages.yml")),
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(new java.io.File(getDataFolder(), "sounds.yml")));
    }

    private void startTimer() {
        if (timerTask != null) timerTask.cancel();
        remaining = Math.max(1, getConfig().getInt("settings.interval-seconds", 600));
        int delay = Math.max(0, getConfig().getInt("settings.start-delay-seconds", 10));
        timerTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (remaining <= 0) {
                runCleanup();
                remaining = Math.max(1, getConfig().getInt("settings.interval-seconds", 600));
                return;
            }
            List<Integer> intervals = getConfig().getIntegerList("settings.messagesAtIntervals.intervals");
            if (getConfig().getBoolean("settings.messagesAtIntervals.enabled", true) && intervals.contains(remaining))
                broadcast("EVENT_INTERVAL_GLOBAL", formatTime(remaining));
            if (getConfig().getBoolean("settings.soundsAtIntervals.enabled", true)
                    && getConfig().getIntegerList("settings.soundsAtIntervals.intervals").contains(remaining))
                playSound("EVENT_INTERVAL_GLOBAL", null);
            remaining--;
        }, delay * 20L, 20L);
    }

    private void runCleanup() {
        int removed = 0;
        if (getConfig().getBoolean("settings.entity-clear.enabled", true)) {
            Set<String> worlds = new HashSet<>(getConfig().getStringList("settings.entity-clear.worlds"));
            Set<String> excluded = new HashSet<>(getConfig().getStringList("settings.entity-clear.excluded-worlds"));
            for (World world : Bukkit.getWorlds()) {
                if ((!worlds.isEmpty() && !worlds.contains(world.getName())) || excluded.contains(world.getName())) continue;
                for (Entity entity : world.getEntities()) {
                    if (!shouldRemove(entity)) continue;
                    entity.remove();
                    removed++;
                }
            }
        }
        for (String command : getConfig().getStringList("settings.commands")) dispatchConsole(command);
        for (String command : getConfig().getStringList("settings.commandsOnEntityClear")) dispatchConsole(command);
        broadcast("EVENT_ENTITY_CLEAR", Integer.toString(removed));
        playSound("EVENT_ENTITY_CLEAR", null);
    }

    private boolean shouldRemove(Entity e) {
        var c = getConfig();
        if (e instanceof Item && c.getBoolean("settings.entity-clear.dropped-items", true)) return true;
        if (e instanceof ExperienceOrb && c.getBoolean("settings.entity-clear.experience-orbs", true)) return true;
        if (e instanceof Arrow && c.getBoolean("settings.entity-clear.arrows", false)) return true;
        if ((e instanceof Projectile) && c.getBoolean("settings.entity-clear.projectiles", false)) return true;
        if ((e instanceof Boat || e instanceof Minecart) && c.getBoolean("settings.entity-clear.boats-and-minecarts", false)) return true;
        if (e.getCustomName() != null) {
            if (!c.getBoolean("settings.entity-clear.remove-named-entities", false)) return false;
            if (c.getStringList("settings.entity-clear.protected-entity-names").contains(e.getCustomName())) return false;
        }
        return false;
    }

    private void dispatchConsole(String raw) {
        String command = raw.startsWith("/") ? raw.substring(1) : raw;
        if (!command.isBlank()) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
    }

    private void broadcast(String key, String... args) {
        for (Player p : Bukkit.getOnlinePlayers()) sendEvent(p, key, args);
        sendEvent(Bukkit.getConsoleSender(), key, args);
    }

    private void sendEvent(CommandSender target, String key, String... args) {
        String base = "messages." + key + ".";
        String prefix = msg("messages.prefix", Map.of());
        ConfigurationSection chat = files.messages.getConfigurationSection(base + "chatMessage");
        if (chat != null && chat.getBoolean("enabled", false)) {
            for (String line : chat.getStringList("content")) {
                String rendered = replace(line, prefix, args);
                send(target, target instanceof Player p ? expandPlaceholders(p, rendered) : rendered);
            }
        }
        ConfigurationSection action = files.messages.getConfigurationSection(base + "actionbar");
        if (target instanceof Player p && action != null && action.getBoolean("enabled", false))
            p.sendActionBar(parse(expandPlaceholders(p, replace(action.getString("content", ""), prefix, args))));
        ConfigurationSection titles = files.messages.getConfigurationSection(base + "titles");
        if (target instanceof Player p && titles != null && titles.getBoolean("enabled", false)) {
            Component title = parse(expandPlaceholders(p, replace(titles.getString("titleContent", ""), prefix, args)));
            Component subtitle = parse(expandPlaceholders(p, replace(titles.getString("subtitleContent", ""), prefix, args)));
            p.showTitle(Title.title(title, subtitle, Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(2), Duration.ofMillis(500))));
        }
    }

    private void send(CommandSender sender, String text) {
        if (sender instanceof ConsoleCommandSender && files.messages.getBoolean("stripConsole", false))
            sender.sendMessage(ChatColor.stripColor(mini.deserialize(text).toString()));
        else sender.sendMessage(parse(text));
    }
    private Component parse(String s) { return mini.deserialize(legacyToMini(s)); }
    private String expandPlaceholders(Player player, String text) {
        if (player != null && Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, text);
        }
        return text;
    }
    private String legacyToMini(String s) {
        // Keep MiniMessage syntax intact while supporting legacy ampersand colors used by older configs.
        return s.replace("&0","<black>").replace("&1","<dark_blue>").replace("&2","<dark_green>")
                .replace("&3","<dark_aqua>").replace("&4","<dark_red>").replace("&5","<dark_purple>")
                .replace("&6","<gold>").replace("&7","<gray>").replace("&8","<dark_gray>")
                .replace("&9","<blue>").replace("&a","<green>").replace("&b","<aqua>")
                .replace("&c","<red>").replace("&d","<light_purple>").replace("&e","<yellow>")
                .replace("&f","<white>").replace("&l","<bold>").replace("&o","<italic>")
                .replace("&n","<underlined>").replace("&m","<strikethrough>").replace("&r","<reset>");
    }
    private String replace(String input, String prefix, String... args) {
        String out = input.replace("{PREFIX}", prefix);
        for (int i=0;i<args.length;i++) out = out.replace("{"+i+"}", args[i]);
        return out;
    }
    private String msg(String path, Map<String,String> ignored) { return files.messages.getString(path, "<green>CrynaClearLag"); }

    private void playSound(String key, Player only) {
        ConfigurationSection s = files.sounds.getConfigurationSection("sounds." + key);
        if (s == null || !s.getBoolean("enabled", false)) return;
        try {
            Sound sound = Sound.valueOf(s.getString("sound", "BLOCK_NOTE_BLOCK_BELL").toUpperCase(Locale.ROOT));
            float volume = (float)s.getDouble("volume", 1), pitch = (float)s.getDouble("pitch", 1);
            if (only != null) only.playSound(only.getLocation(), sound, volume, pitch);
            else for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), sound, volume, pitch);
        } catch (IllegalArgumentException ex) { getLogger().warning("Invalid sound in sounds.yml: " + s.getString("sound")); }
    }

    private String formatTime(int seconds) {
        int s=seconds%60, m=(seconds/60)%60, h=(seconds/3600)%24, d=seconds/86400;
        List<String> parts=new ArrayList<>();
        if(d>0) parts.add(d+getConfig().getString("format.days","d "));
        if(h>0) parts.add(h+getConfig().getString("format.hours","h "));
        if(m>0) parts.add(m+getConfig().getString("format.minutes","m "));
        if(s>0 || parts.isEmpty()) parts.add(s+getConfig().getString("format.seconds","s"));
        return String.join(getConfig().getString("format.splitter","and "), parts);
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendEvent(sender, "COMMAND_HELP"); return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "interval", "time" -> {
                if (!sender.hasPermission("crynaclear.interval")) { sendEvent(sender,"COMMAND_NOPERMISSION"); return true; }
                sendEvent(sender,"COMMAND_USER_VIEWINTERVAL",formatTime(remaining)); playSound("COMMAND_USER_VIEWINTERVAL", sender instanceof Player p ? p : null);
            }
            case "clear" -> {
                if (!sender.hasPermission("crynaclear.clear")) { sendEvent(sender,"COMMAND_NOPERMISSION"); return true; }
                runCleanup(); remaining=Math.max(1,getConfig().getInt("settings.interval-seconds",600));
            }
            case "reload" -> {
                if (!sender.hasPermission("crynaclear.reload")) { sendEvent(sender,"COMMAND_NOPERMISSION"); return true; }
                long start=System.currentTimeMillis(); reloadFiles(); startTimer();
                sendEvent(sender,"COMMAND_RELOAD",Long.toString(System.currentTimeMillis()-start)); playSound("COMMAND_RELOAD",sender instanceof Player p?p:null);
            }
            case "version" -> send(sender,"<green>CrynaClearLag <white>v"+getDescription().getVersion());
            default -> sendEvent(sender,"COMMAND_HELP");
        }
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if(args.length==1) return List.of("help","interval","clear","reload","version").stream().filter(s->s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        return List.of();
    }

    private record FileSet(org.bukkit.configuration.file.YamlConfiguration messages,
                           org.bukkit.configuration.file.YamlConfiguration sounds) {}
}
