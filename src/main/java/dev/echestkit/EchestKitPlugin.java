package dev.echestkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

public final class EchestKitPlugin extends JavaPlugin implements Listener {

    private static final int SIZE = 27;

    /** Marks the editor inventory so we know which window is ours. */
    private static final class EditorHolder implements InventoryHolder {
        private Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    private File kitFile;
    private volatile ItemStack[] kit;           // null = no kit saved yet
    private String message = "";
    private final Set<String> disabledWorlds = new HashSet<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();
        kitFile = new File(getDataFolder(), "kit.dat");
        loadKit();
        getServer().getPluginManager().registerEvents(this, this);
    }

    private void loadSettings() {
        message = ChatColor.translateAlternateColorCodes('&', getConfig().getString("message", ""));
        disabledWorlds.clear();
        for (String w : getConfig().getStringList("disabled-worlds")) disabledWorlds.add(w.toLowerCase());
    }

    private void loadKit() {
        kit = null;
        if (!kitFile.exists()) return;
        try {
            kit = ItemStack.deserializeItemsFromBytes(Files.readAllBytes(kitFile.toPath()));
        } catch (IOException | RuntimeException ex) {
            getLogger().severe("Could not read kit.dat: " + ex.getMessage());
        }
    }

    private void saveKit(ItemStack[] items) {
        try {
            getDataFolder().mkdirs();
            if (items == null) {
                Files.deleteIfExists(kitFile.toPath());
            } else {
                Files.write(kitFile.toPath(), ItemStack.serializeItemsAsBytes(items));
            }
            kit = items;
        } catch (IOException ex) {
            getLogger().severe("Could not save kit.dat: " + ex.getMessage());
        }
    }

    private static boolean isEmpty(ItemStack[] items) {
        for (ItemStack i : items) if (i != null && !i.getType().isAir()) return false;
        return true;
    }

    // ---------- the feature ----------

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        ItemStack[] saved = kit;
        if (saved == null) return;
        if (p.hasPermission("echestkit.exempt")) return;
        if (disabledWorlds.contains(p.getWorld().getName().toLowerCase())) return;

        // Full reset: replace the whole ender chest with fresh copies of the kit.
        Inventory ec = p.getEnderChest();
        ItemStack[] copy = new ItemStack[SIZE];
        for (int i = 0; i < SIZE && i < saved.length; i++) {
            copy[i] = saved[i] == null ? null : saved[i].clone();
        }
        ec.setContents(copy);
        if (!message.isEmpty()) p.sendMessage(message);
    }

    // ---------- the editor ----------

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        Inventory inv = e.getInventory();
        if (!(inv.getHolder() instanceof EditorHolder)) return;
        ItemStack[] items = inv.getContents();
        saveKit(isEmpty(items) ? null : items);
        e.getPlayer().sendMessage(ChatColor.GREEN + (kit == null
                ? "Kit cleared (the editor was empty)." : "Kit saved."));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase() : "";
        switch (sub) {
            case "edit" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Run this in-game.");
                    return true;
                }
                EditorHolder holder = new EditorHolder();
                Inventory inv = Bukkit.createInventory(holder, SIZE, "EchestKit editor");
                holder.inv = inv;
                if (kit != null) {
                    ItemStack[] copy = new ItemStack[SIZE];
                    for (int i = 0; i < SIZE && i < kit.length; i++) copy[i] = kit[i] == null ? null : kit[i].clone();
                    inv.setContents(copy);
                }
                p.openInventory(inv);
                p.sendMessage(ChatColor.YELLOW + "Arrange the kit, then close the window to save.");
            }
            case "clear" -> {
                saveKit(null);
                sender.sendMessage(ChatColor.GREEN + "Kit cleared. Deaths no longer reset ender chests.");
            }
            case "reload" -> {
                reloadConfig();
                loadSettings();
                loadKit();
                sender.sendMessage(ChatColor.GREEN + "EchestKit reloaded.");
            }
            default -> sender.sendMessage(ChatColor.YELLOW + "Usage: /" + label + " <edit|clear|reload>");
        }
        return true;
    }
}
