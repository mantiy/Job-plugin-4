package ir.erfan.jobs;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/** Job chooser menu (double chest) and the NPC upgrade menu. */
public class Menus implements Listener {

    public enum Type { CHOOSE, UPGRADE }

    public static class Holder implements InventoryHolder {
        public final Type type;
        private Inventory inv;

        public Holder(Type type) {
            this.type = type;
        }

        public void set(Inventory inv) {
            this.inv = inv;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final int[] JOB_SLOTS = {10, 12, 14, 16, 19, 21, 23, 25, 28, 30, 32, 34};

    private final JobsPlugin plugin;
    private final NamespacedKey actionKey;

    public Menus(JobsPlugin plugin) {
        this.plugin = plugin;
        this.actionKey = new NamespacedKey(plugin, "menu_action");
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------
    /** Plain colored line (not italic). */
    private Component line(String s, TextColor c) {
        return JobsPlugin.plain(s).color(c);
    }

    /** Bold colored line. */
    private Component bold(String s, TextColor c) {
        return JobsPlugin.plain(s).color(c).decoration(TextDecoration.BOLD, true);
    }

    private Component gap() {
        return JobsPlugin.plain(" ");
    }

    /** Menu item: bold colored name, glowing, with a hidden click action. */
    private ItemStack item(Material m, String name, TextColor color, List<Component> lore, String action) {
        ItemStack it = new ItemStack(m != null ? m : Material.STONE);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(bold(name, color));
        if (!lore.isEmpty()) meta.lore(lore);
        meta.setEnchantmentGlintOverride(true);
        if (action != null) meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        it.setItemMeta(meta);
        return it;
    }

    private void fill(Inventory inv) {
        ItemStack filler = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = filler.getItemMeta();
        meta.displayName(JobsPlugin.plain(" "));
        filler.setItemMeta(meta);
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, filler);
    }

    // ------------------------------------------------------------------
    // Job chooser
    // ------------------------------------------------------------------
    public void openChoose(Player p) {
        int size = plugin.getConfig().getInt("general.menu-size", 54);
        Holder h = new Holder(Type.CHOOSE);
        Inventory inv = Bukkit.createInventory(h, size,
                bold(plugin.getConfig().getString("general.menu-title", "Choose Your Job"), NamedTextColor.GOLD));
        h.set(inv);
        fill(inv);

        PlayerData d = plugin.data(p.getUniqueId());
        ConfigurationSection jobs = plugin.getConfig().getConfigurationSection("jobs");
        if (jobs != null) {
            int i = 0;
            for (String key : jobs.getKeys(false)) {
                if (i >= JOB_SLOTS.length || JOB_SLOTS[i] >= size) break;
                ConfigurationSection j = jobs.getConfigurationSection(key);
                if (j == null) continue;

                List<Component> lore = new ArrayList<>();
                for (String l : j.getStringList("description")) lore.add(line(l, NamedTextColor.WHITE));
                lore.add(gap());
                lore.add(bold("✦ Special Item", NamedTextColor.GOLD));
                lore.add(line("  " + j.getString("special-item.name", ""), plugin.jobColor(key)));
                for (String l : j.getStringList("special-item.lore")) lore.add(line("  " + l, NamedTextColor.GRAY));
                List<String> info = j.getStringList("special-item.upgrade-info");
                if (!info.isEmpty()) {
                    lore.add(gap());
                    lore.add(bold("✦ When Upgraded", NamedTextColor.AQUA));
                    for (String l : info) lore.add(line("  " + l, NamedTextColor.AQUA));
                }
                lore.add(gap());
                if (key.equals(d.job)) {
                    lore.add(bold("● Your current job", NamedTextColor.GREEN));
                } else if (d.job != null) {
                    lore.add(bold("Change price: " + plugin.getConfig().getDouble("change-job.price", 500), NamedTextColor.RED));
                } else {
                    lore.add(bold("▶ Click to choose", NamedTextColor.GREEN));
                }
                inv.setItem(JOB_SLOTS[i++], item(Material.matchMaterial(j.getString("menu-icon", "STONE")),
                        j.getString("name", key), plugin.jobColor(key), lore, key));
            }
        }
        p.openInventory(inv);
    }

    private void choose(Player p, String key) {
        PlayerData d = plugin.data(p.getUniqueId());
        if (key.equals(d.job)) {
            plugin.msg(p, "You already have this job.", NamedTextColor.YELLOW);
            return;
        }
        if (d.job != null) {
            long cd = plugin.getConfig().getLong("change-job.cooldown-minutes", 10) * 60000L;
            long left = d.lastChange + cd - System.currentTimeMillis();
            if (left > 0) {
                plugin.msg(p, "You can change your job again in " + (left / 60000 + 1) + " minute(s).", NamedTextColor.RED);
                return;
            }
            if (!plugin.charge(p, plugin.getConfig().getDouble("change-job.price", 500))) return;
        }
        plugin.setJob(p, key);
        p.closeInventory();
    }

    // ------------------------------------------------------------------
    // Upgrade menu (NPC)
    // ------------------------------------------------------------------
    public void openUpgrade(Player p) {
        PlayerData d = plugin.data(p.getUniqueId());
        if (d.job == null) {
            plugin.msg(p, "Choose a job first.", NamedTextColor.RED);
            openChoose(p);
            return;
        }
        var cfg = plugin.getConfig();
        ConfigurationSection job = plugin.job(d.job);
        Holder h = new Holder(Type.UPGRADE);
        Inventory inv = Bukkit.createInventory(h, 36, bold("Job Upgrades", plugin.jobColor(d.job)));
        h.set(inv);
        fill(inv);

        // Item upgrade
        int cap = cfg.getInt("ages.list." + d.age + ".item-max-level", 1);
        List<Component> l1 = new ArrayList<>();
        l1.add(line("Raise the level of your special item", NamedTextColor.GRAY));
        l1.add(line("to make its enchants and power stronger.", NamedTextColor.GRAY));
        l1.add(gap());
        l1.add(line("Current level: ", NamedTextColor.GRAY).append(bold(d.itemLevel + " of " + cap, NamedTextColor.YELLOW)));
        if (d.itemLevel >= cap) {
            l1.add(bold("Upgrade your age for a higher level", NamedTextColor.RED));
        } else {
            l1.add(line("Price: ", NamedTextColor.GRAY).append(bold(String.valueOf(cfg.getDouble("item-upgrade.price-per-level", 500) * d.itemLevel), NamedTextColor.GREEN)));
            l1.add(bold("▶ Click to upgrade", NamedTextColor.GREEN));
        }
        inv.setItem(10, item(Material.matchMaterial(job.getString("special-item.material", "ANVIL")),
                "Upgrade Special Item", NamedTextColor.GOLD, l1, "ITEM"));

        // Age upgrade
        int next = d.age + 1;
        ConfigurationSection n = cfg.getConfigurationSection("ages.list." + next);
        List<Component> l2 = new ArrayList<>();
        l2.add(line("A higher age gives you a new effect", NamedTextColor.GRAY));
        l2.add(line("and a higher item level cap.", NamedTextColor.GRAY));
        l2.add(gap());
        if (n != null) {
            l2.add(line("Next age: ", NamedTextColor.GRAY).append(bold(n.getString("name", ""), plugin.ageColor(next))));
            l2.add(line("XP needed: ", NamedTextColor.GRAY).append(bold(n.getInt("required-xp") + " (you: " + d.xp + ")", NamedTextColor.YELLOW)));
            l2.add(line("Price: ", NamedTextColor.GRAY).append(bold(String.valueOf(n.getDouble("upgrade-price")), NamedTextColor.GREEN)));
            l2.add(bold("▶ Click to upgrade", NamedTextColor.GREEN));
        } else {
            l2.add(bold("You reached the highest age", NamedTextColor.GOLD));
        }
        inv.setItem(12, item(Material.EXPERIENCE_BOTTLE, "Upgrade Age", NamedTextColor.LIGHT_PURPLE, l2, "AGE"));

        // Skills
        ConfigurationSection skills = cfg.getConfigurationSection("skills");
        Material[] icons = {Material.EMERALD, Material.CLOCK, Material.ENCHANTED_BOOK, Material.BOOK, Material.NAME_TAG};
        NamedTextColor[] colors = {NamedTextColor.GREEN, NamedTextColor.AQUA, NamedTextColor.YELLOW,
                NamedTextColor.GOLD, NamedTextColor.WHITE};
        if (skills != null) {
            int slot = 14, idx = 0;
            for (String id : skills.getKeys(false)) {
                if (slot > 17) break;
                ConfigurationSection s = skills.getConfigurationSection(id);
                if (s == null) continue;
                int lvl = d.skill(id), max = s.getInt("max-level", 5);
                List<Component> lore = new ArrayList<>();
                for (String l : s.getStringList("description")) lore.add(line(l, NamedTextColor.GRAY));
                lore.add(gap());
                lore.add(line("Level: ", NamedTextColor.GRAY).append(bold(lvl + " of " + max, NamedTextColor.YELLOW)));
                if (lvl >= max) {
                    lore.add(bold("Maxed out", NamedTextColor.GOLD));
                } else {
                    lore.add(line("Price: ", NamedTextColor.GRAY).append(bold(String.valueOf(s.getDouble("price-per-level", 300) * (lvl + 1)), NamedTextColor.GREEN)));
                    lore.add(bold("▶ Click to upgrade", NamedTextColor.GREEN));
                }
                int c = Math.min(idx, icons.length - 1);
                inv.setItem(slot++, item(icons[c], s.getString("name", id), colors[c], lore, "SKILL:" + id));
                idx++;
            }
        }

        // Info
        List<Component> info = new ArrayList<>();
        info.add(line("Age: ", NamedTextColor.GRAY).append(bold(cfg.getString("ages.list." + d.age + ".name", String.valueOf(d.age)), plugin.ageColor(d.age))));
        info.add(line("XP: ", NamedTextColor.GRAY).append(bold(String.valueOf(d.xp), NamedTextColor.GOLD)));
        info.add(line("Item level: ", NamedTextColor.GRAY).append(bold(String.valueOf(d.itemLevel), NamedTextColor.GREEN)));
        inv.setItem(31, item(Material.matchMaterial(job.getString("menu-icon", "BOOK")),
                job.getString("name", d.job), plugin.jobColor(d.job), info, null));

        p.openInventory(inv);
    }

    private void upgrade(Player p, String action) {
        PlayerData d = plugin.data(p.getUniqueId());
        var cfg = plugin.getConfig();
        if (d.job == null) return;

        if (action.equals("ITEM")) {
            int cap = cfg.getInt("ages.list." + d.age + ".item-max-level", 1);
            if (d.itemLevel >= cap) {
                plugin.msg(p, "Upgrade your age first to raise the item level further.", NamedTextColor.RED);
                return;
            }
            if (!plugin.charge(p, cfg.getDouble("item-upgrade.price-per-level", 500) * d.itemLevel)) return;
            d.itemLevel++;
            plugin.removeJobItems(p);
            plugin.giveJobItem(p);
            plugin.msg(p, "Your item is now level " + d.itemLevel + ".", NamedTextColor.GREEN);

        } else if (action.equals("AGE")) {
            int next = d.age + 1;
            ConfigurationSection n = cfg.getConfigurationSection("ages.list." + next);
            if (n == null) {
                plugin.msg(p, "You reached the highest age.", NamedTextColor.GOLD);
                return;
            }
            int need = n.getInt("required-xp");
            if (d.xp < need) {
                plugin.msg(p, "Not enough XP: " + d.xp + " of " + need, NamedTextColor.RED);
                return;
            }
            if (!plugin.charge(p, n.getDouble("upgrade-price"))) return;
            d.age = next;
            d.readyNotified = false;
            plugin.updateDisplay(p);
            p.showTitle(Title.title(
                    Component.text(n.getString("name", "")).color(plugin.ageColor(next)),
                    Component.text("New age!", NamedTextColor.GOLD)));

        } else if (action.startsWith("SKILL:")) {
            String id = action.substring(6);
            ConfigurationSection s = cfg.getConfigurationSection("skills." + id);
            if (s == null) return;
            int lvl = d.skill(id);
            if (lvl >= s.getInt("max-level", 5)) {
                plugin.msg(p, "This skill is already maxed out.", NamedTextColor.YELLOW);
                return;
            }
            if (!plugin.charge(p, s.getDouble("price-per-level", 300) * (lvl + 1))) return;
            d.skills.put(id, lvl + 1);
            plugin.msg(p, s.getString("name", id) + " is now level " + (lvl + 1) + ".", NamedTextColor.GREEN);
        }
        plugin.saveAll();
        openUpgrade(p);
    }

    // ------------------------------------------------------------------
    // Events
    // ------------------------------------------------------------------
    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        ItemStack it = e.getCurrentItem();
        if (it == null || !it.hasItemMeta()) return;
        String action = it.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (action == null) return;
        if (h.type == Type.CHOOSE) choose(p, action);
        else upgrade(p, action);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    /** While the player has no job, closing the menu reopens it. */
    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h) || h.type != Type.CHOOSE) return;
        if (!(e.getPlayer() instanceof Player p)) return;
        if (!plugin.getConfig().getBoolean("general.force-choose-job", true)) return;
        if (plugin.data(p.getUniqueId()).job != null) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || plugin.data(p.getUniqueId()).job != null) return;
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder) return;
            openChoose(p);
        }, 5L);
    }
}
