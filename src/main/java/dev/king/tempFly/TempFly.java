package dev.king.tempfly;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.*;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.*;

public class TempFly extends JavaPlugin implements CommandExecutor, TabCompleter {

    private FileConfiguration playersConfig;
    private File playersFile;

    // Map: UUID -> tempo rimanente in secondi
    private final Map<UUID, Integer> flightTimes = new HashMap<>();
    // Map: UUID -> data ultimo daily volo
    private final Map<UUID, LocalDate> lastDaily = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadPlayersData();

        this.getCommand("tempfly").setExecutor(this);
        this.getCommand("tempfly").setTabCompleter(this);

        // Scheduler ogni secondo: riduce tempo volo se attivo e mostra avvisi
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    UUID uuid = p.getUniqueId();
                    if (p.getAllowFlight() && !p.hasPermission("tempfly.infinite")) {
                        int timeLeft = flightTimes.getOrDefault(uuid, 0);
                        if (timeLeft > 0) {
                            timeLeft--;
                            flightTimes.put(uuid, timeLeft);

                            if (timeLeft == 30) {
                                p.sendMessage(ChatColor.YELLOW + "⚠ Il volo finirà tra 30 secondi!");
                            }

                            if (timeLeft <= 0) {
                                p.setAllowFlight(false);
                                p.setFlying(false);
                                p.sendMessage(ChatColor.RED + "❌ Il tuo tempo di volo è terminato!");
                            }
                        }
                    }
                }
            }
        }.runTaskTimer(this, 20L, 20L);
    }

    @Override
    public void onDisable() {
        savePlayersData();
    }

    private void loadPlayersData() {
        playersFile = new File(getDataFolder(), "players.yml");
        if (!playersFile.exists()) {
            try {
                getDataFolder().mkdirs();
                playersFile.createNewFile();
            } catch (IOException e) {
                getLogger().severe("Impossibile creare players.yml!");
                e.printStackTrace();
            }
        }

        playersConfig = YamlConfiguration.loadConfiguration(playersFile);

        if (playersConfig.contains("players")) {
            for (String uuidStr : playersConfig.getConfigurationSection("players").getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(uuidStr);
                    int time = playersConfig.getInt("players." + uuidStr + ".time", 0);
                    String lastStr = playersConfig.getString("players." + uuidStr + ".lastReward", "1970-01-01");
                    LocalDate lastDate = LocalDate.parse(lastStr);
                    flightTimes.put(uuid, time);
                    lastDaily.put(uuid, lastDate);
                } catch (Exception ex) {
                    getLogger().warning("Errore caricamento dati giocatore " + uuidStr);
                }
            }
        }
    }

    private void savePlayersData() {
        for (UUID uuid : flightTimes.keySet()) {
            playersConfig.set("players." + uuid.toString() + ".time", flightTimes.get(uuid));
            playersConfig.set("players." + uuid.toString() + ".lastReward", lastDaily.getOrDefault(uuid, LocalDate.now()).toString());
        }
        try {
            playersConfig.save(playersFile);
        } catch (IOException e) {
            getLogger().severe("Impossibile salvare players.yml!");
            e.printStackTrace();
        }
    }

    private void giveDailyFlightTime(Player p) {
        UUID uuid = p.getUniqueId();
        LocalDate today = LocalDate.now();
        LocalDate last = lastDaily.getOrDefault(uuid, LocalDate.MIN);
        if (!today.equals(last)) {
            int dailySeconds = getConfig().getInt("daily-flight-time", 300);
            flightTimes.put(uuid, flightTimes.getOrDefault(uuid, 0) + dailySeconds);
            lastDaily.put(uuid, today);
            p.sendMessage(ChatColor.GREEN + "✅ Hai ricevuto " + (dailySeconds / 60) + " minuti di volo per oggi!");
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        if (args.length == 0) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Solo i giocatori possono usare questo comando.");
                return true;
            }
            Player p = (Player) sender;

            if (!p.hasPermission("tempfly.use")) {
                p.sendMessage(ChatColor.RED + "Non hai il permesso per usare questo comando.");
                return true;
            }

            giveDailyFlightTime(p);

            boolean canFly = p.hasPermission("tempfly.infinite") || flightTimes.getOrDefault(p.getUniqueId(), 0) > 0;
            if (!canFly) {
                p.sendMessage(ChatColor.RED + "Non hai tempo di volo rimanente.");
                return true;
            }

            // Toggle fly
            if (p.getAllowFlight() && p.isFlying()) {
                p.setAllowFlight(false);
                p.setFlying(false);
                p.sendMessage(ChatColor.YELLOW + "✈ Volo disattivato.");
            } else {
                p.setAllowFlight(true);
                p.setFlying(true);
                p.sendMessage(ChatColor.GREEN + "✈ Volo attivato!");
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "on":
            case "off":
            case "time":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Solo i giocatori possono usare questo comando.");
                    return true;
                }
                Player p = (Player) sender;

                if (!p.hasPermission("tempfly.use")) {
                    p.sendMessage(ChatColor.RED + "Non hai il permesso per usare questo comando.");
                    return true;
                }

                if (sub.equals("on")) {
                    giveDailyFlightTime(p);

                    if (p.hasPermission("tempfly.infinite") || flightTimes.getOrDefault(p.getUniqueId(), 0) > 0) {
                        p.setAllowFlight(true);
                        p.setFlying(true);
                        p.sendMessage(ChatColor.GREEN + "✈ Volo attivato!");
                    } else {
                        p.sendMessage(ChatColor.RED + "Non hai tempo di volo rimanente.");
                    }
                } else if (sub.equals("off")) {
                    p.setAllowFlight(false);
                    p.setFlying(false);
                    p.sendMessage(ChatColor.YELLOW + "✈ Volo disattivato.");
                } else { // time
                    if (p.hasPermission("tempfly.infinite")) {
                        p.sendMessage(ChatColor.AQUA + "Hai volo infinito!");
                    } else {
                        int timeLeft = flightTimes.getOrDefault(p.getUniqueId(), 0);
                        String formattedTime = formatTime(timeLeft);
                        p.sendMessage(ChatColor.AQUA + "Tempo di volo rimanente: " + formattedTime);
                    }
                }
                break;

            case "add":
                if (!sender.hasPermission("tempfly.add")) {
                    sender.sendMessage(ChatColor.RED + "Non hai il permesso per usare questo comando.");
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage(ChatColor.RED + "Uso: /tempfly add <giocatore> <tempo>");
                    sender.sendMessage(ChatColor.RED + "Tempo può essere in secondi (es. 30), minuti (es. 10m), ore (es. 2h)");
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Giocatore non trovato.");
                    return true;
                }

                String timeArg = args[2].toLowerCase();
                int secondsToAdd;
                try {
                    if (timeArg.endsWith("h")) {
                        int hours = Integer.parseInt(timeArg.substring(0, timeArg.length() - 1));
                        if (hours <= 0) throw new NumberFormatException();
                        secondsToAdd = hours * 3600;
                    } else if (timeArg.endsWith("m")) {
                        int minutes = Integer.parseInt(timeArg.substring(0, timeArg.length() - 1));
                        if (minutes <= 0) throw new NumberFormatException();
                        secondsToAdd = minutes * 60;
                    } else {
                        secondsToAdd = Integer.parseInt(timeArg);
                        if (secondsToAdd <= 0) throw new NumberFormatException();
                    }
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Inserisci un tempo valido (es: 30, 10m, 2h).");
                    return true;
                }

                UUID targetUUID = target.getUniqueId();
                flightTimes.put(targetUUID, flightTimes.getOrDefault(targetUUID, 0) + secondsToAdd);
                savePlayersData();

                String formattedTime = formatTime(secondsToAdd);

                sender.sendMessage(ChatColor.GREEN + "Hai aggiunto " + formattedTime + " di volo a " + target.getName());
                target.sendMessage(ChatColor.GREEN + "Ti sono stati aggiunti " + formattedTime + " di volo!");
                break;

            default:
                if (sender instanceof Player) {
                    ((Player) sender).sendMessage(ChatColor.RED + "Sottocomando sconosciuto.");
                } else {
                    sender.sendMessage(ChatColor.RED + "Sottocomando sconosciuto.");
                }
                break;
        }

        return true;
    }



    // Metodo fuori da onCommand, dentro la stessa classe:
    private String formatTime(int totalSeconds) {
        int hours = totalSeconds / 3600;
        int minutes = (totalSeconds % 3600) / 60;
        int seconds = totalSeconds % 60;
        StringBuilder sb = new StringBuilder();
        if (hours > 0) sb.append(hours).append("h ");
        if (minutes > 0) sb.append(minutes).append("m ");
        if (seconds > 0 || sb.length() == 0) sb.append(seconds).append("s");
        return sb.toString().trim();
    }



    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equalsIgnoreCase("tempfly")) return null;

        if (args.length == 1) {
            List<String> subs = Arrays.asList("on", "off", "time", "add");
            List<String> completions = new ArrayList<>();
            String partial = args[0].toLowerCase(Locale.ROOT);
            for (String s : subs) {
                if (s.startsWith(partial)) completions.add(s);
            }
            return completions;
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("add")) {
            if (!(sender instanceof Player)) return Collections.emptyList();
            Player p = (Player) sender;
            if (!p.hasPermission("tempfly.add")) return Collections.emptyList();

            List<String> completions = new ArrayList<>();
            String partial = args[1].toLowerCase(Locale.ROOT);
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getName().toLowerCase(Locale.ROOT).startsWith(partial)) {
                    completions.add(online.getName());
                }
            }
            return completions;
        }

        return Collections.emptyList();
    }
}
