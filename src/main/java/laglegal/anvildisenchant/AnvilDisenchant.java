package laglegal.anvildisenchant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Item;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.Repairable;
import org.bukkit.plugin.java.JavaPlugin;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemEnchantments;

/**
 * Removes enchantments from dropped items crushed by a falling anvil and places
 * each enchantment on its own enchanted book, consuming one plain book per enchant.
 *
 * Pure Bukkit/Paper API: no NMS, no reflection, no external dependencies.
 */
public final class AnvilDisenchant extends JavaPlugin implements Listener {

    /** Falling anvil entities already processed, to guarantee at most one operation per anvil. */
    private final Set<UUID> processedAnvils = Collections.synchronizedSet(new HashSet<>());
    private final Map<UUID, Long> processedAt = new ConcurrentHashMap<>();

    private double radius;
    private double verticalRadius;
    private Material requiredFloor;
    private boolean extractCurses;
    private boolean resetRepairCost;
    private boolean allowBookSplitting;
    private boolean playSound;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadSettings();
        Bukkit.getPluginManager().registerEvents(this, this);
        if (getCommand("anvildisenchant") != null) {
            getCommand("anvildisenchant").setExecutor(this);
        }
        // Keep the processed-anvil guard bounded in memory.
        Bukkit.getScheduler().runTaskTimer(this, this::pruneProcessed, 1200L, 1200L);
        getLogger().info("enabled (Paper 26.3+): anvil fall -> one enchanted book per enchantment");
    }

    @Override
    public void onDisable() {
        processedAnvils.clear();
        processedAt.clear();
    }

    public void reloadSettings() {
        reloadConfig();
        var cfg = getConfig();
        radius = clamp(cfg.getDouble("radius", 1.5), 0.5, 4.0);
        verticalRadius = clamp(cfg.getDouble("vertical-radius", 1.0), 0.5, 4.0);
        String floor = cfg.getString("required-floor-block", "");
        requiredFloor = (floor == null || floor.isBlank())
                ? null
                : Material.matchMaterial(floor.trim().toUpperCase());
        if (floor != null && !floor.isBlank() && requiredFloor == null) {
            getLogger().warning("Unknown required-floor-block '" + floor + "'; ignoring floor restriction.");
        }
        extractCurses = cfg.getBoolean("extract-curses", false);
        resetRepairCost = cfg.getBoolean("reset-repair-cost", true);
        allowBookSplitting = cfg.getBoolean("allow-enchanted-book-splitting", true);
        playSound = cfg.getBoolean("play-sound", true);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    @EventHandler(ignoreCancelled = true)
    public void onAnvilLand(EntityChangeBlockEvent event) {
        if (!(event.getEntity() instanceof FallingBlock falling)) return;
        Material fallingMaterial = falling.getBlockData().getMaterial();
        if (!isAnvil(fallingMaterial)) return;
        // Only act on the block the anvil lands into (air), not on later state changes.
        if (!event.getBlock().getType().isAir()) return;

        UUID anvilId = falling.getUniqueId();
        if (!processedAnvils.add(anvilId)) return; // once per anvil, no matter how many times the event fires
        processedAt.put(anvilId, System.currentTimeMillis());

        Block landing = event.getBlock();
        if (requiredFloor != null && landing.getRelative(BlockFace.DOWN).getType() != requiredFloor) {
            return;
        }
        process(landing.getLocation());
    }

    private static boolean isAnvil(Material material) {
        return material == Material.ANVIL
                || material == Material.CHIPPED_ANVIL
                || material == Material.DAMAGED_ANVIL;
    }

    private void pruneProcessed() {
        long cutoff = System.currentTimeMillis() - 120_000L;
        processedAt.entrySet().removeIf(entry -> {
            if (entry.getValue() < cutoff) {
                processedAnvils.remove(entry.getKey());
                return true;
            }
            return false;
        });
    }

    private void process(Location landing) {
        World world = landing.getWorld();
        Location center = landing.clone().add(0.5, 0.5, 0.5);

        List<Item> nearby = new ArrayList<>();
        for (Entity entity : world.getNearbyEntities(center, radius, verticalRadius, radius)) {
            if (entity instanceof Item item && item.isValid() && !item.isDead()) {
                nearby.add(item);
            }
        }
        if (nearby.size() < 2) return;

        List<Item> plainBooks = new ArrayList<>();
        List<Item> sources = new ArrayList<>();
        for (Item item : nearby) {
            ItemStack stack = item.getItemStack();
            if (stack == null || stack.isEmpty()) continue;
            if (stack.getType() == Material.BOOK) {
                plainBooks.add(item);
            } else if (isSource(stack)) {
                sources.add(item);
            }
        }
        if (plainBooks.isEmpty() || sources.isEmpty()) return;

        int availableBooks = plainBooks.stream()
                .mapToInt(item -> item.getItemStack().getAmount())
                .sum();
        if (availableBooks <= 0) return;

        int produced = 0;
        for (Item source : sources) {
            if (availableBooks <= 0) break;
            ItemStack stack = source.getItemStack();
            ItemMeta meta = stack.getItemMeta();
            if (meta == null) continue;

            boolean isBook = stack.getType() == Material.ENCHANTED_BOOK;
            Map<Enchantment, Integer> enchants = getEnchantments(stack, isBook);
            if (enchants.isEmpty()) continue;

            boolean changed = false;
            for (Map.Entry<Enchantment, Integer> entry : enchants.entrySet()) {
                if (availableBooks <= 0) break;
                Enchantment enchant = entry.getKey();
                if (!extractCurses && enchant.isCursed()) continue;

                ItemStack resultBook = createEnchantedBook(enchant, entry.getValue());
                Item bookEntity = takeOnePlainBook(plainBooks, world, resultBook);
                if (bookEntity == null) break; // should not happen, availableBooks > 0
                availableBooks--;
                produced++;

                if (!removeEnchant(stack, meta, isBook, enchant)) {
                    // Safety: do not leave the source modified if removal failed.
                    getLogger().warning("Could not remove enchantment " + enchant.getKey() + " from " + stack.getType());
                } else {
                    changed = true;
                }
            }

            if (changed) {
                if (resetRepairCost && meta instanceof Repairable repairable) {
                    repairable.setRepairCost(0);
                }
                if (!isBook) {
                    stack.setItemMeta(meta);
                }
                source.setItemStack(stack);
            }
        }

        if (produced > 0 && playSound) {
            world.playSound(landing.clone().add(0.5, 0.5, 0.5),
                    Sound.BLOCK_ANVIL_LAND, 1.0f, 1.2f);
            getLogger().fine("Extracted " + produced + " enchantment(s) at " + landing);
        }
    }

    private boolean isSource(ItemStack stack) {
        if (stack.getType() == Material.ENCHANTED_BOOK) {
            return allowBookSplitting && getEnchantments(stack, true).size() > 1;
        }
        if (stack.getType() == Material.BOOK) return false;
        return !stack.getEnchantments().isEmpty();
    }

    /** On Paper 1.21+, enchanted books store their enchantments in a data component. */
    private static Map<Enchantment, Integer> getEnchantments(ItemStack stack, boolean isBook) {
        if (isBook) {
            ItemEnchantments stored = stack.getData(DataComponentTypes.STORED_ENCHANTMENTS);
            return stored == null ? Collections.emptyMap() : new LinkedHashMap<>(stored.enchantments());
        }
        return new LinkedHashMap<>(stack.getEnchantments());
    }

    private static boolean removeEnchant(ItemStack stack, ItemMeta meta, boolean isBook, Enchantment enchant) {
        if (isBook) {
            ItemEnchantments stored = stack.getData(DataComponentTypes.STORED_ENCHANTMENTS);
            if (stored == null || !stored.enchantments().containsKey(enchant)) return false;
            Map<Enchantment, Integer> remaining = new LinkedHashMap<>(stored.enchantments());
            remaining.remove(enchant);
            stack.setData(DataComponentTypes.STORED_ENCHANTMENTS,
                    ItemEnchantments.itemEnchantments(remaining));
            // Ensure no legacy enchantments component stays behind on an enchanted book.
            stack.unsetData(DataComponentTypes.ENCHANTMENTS);
            return true;
        }
        return meta.removeEnchant(enchant);
    }

    private static ItemStack createEnchantedBook(Enchantment enchant, int level) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        book.setData(DataComponentTypes.STORED_ENCHANTMENTS,
                ItemEnchantments.itemEnchantments(Map.of(enchant, level)));
        return book;
    }

    /**
     * Consumes exactly one plain book: replaces a single-book entity with the
     * enchanted result, or decrements a stack and drops the result beside it.
     */
    private static Item takeOnePlainBook(List<Item> plainBooks, World world, ItemStack result) {
        for (int i = 0; i < plainBooks.size(); i++) {
            Item entity = plainBooks.get(i);
            if (!entity.isValid() || entity.isDead()) {
                plainBooks.remove(i--);
                continue;
            }
            ItemStack stack = entity.getItemStack();
            if (stack == null || stack.getType() != Material.BOOK || stack.getAmount() <= 0) {
                plainBooks.remove(i--);
                continue;
            }
            if (stack.getAmount() == 1) {
                entity.setItemStack(result);
                plainBooks.remove(i);
                return entity;
            }
            stack.setAmount(stack.getAmount() - 1);
            entity.setItemStack(stack);
            world.dropItemNaturally(entity.getLocation(), result);
            return entity;
        }
        return null;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("anvildisenchant.admin")) {
            sender.sendMessage("§cSem permissão.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sender.sendMessage("§e/anvildisenchant reload §7- recarrega config.yml");
            sender.sendMessage("§e/anvildisenchant status §7- mostra configuração ativa");
            return true;
        }
        if (args[0].equalsIgnoreCase("reload")) {
            reloadSettings();
            sender.sendMessage("§a[AnvilDisenchant] config.yml recarregada.");
            return true;
        }
        if (args[0].equalsIgnoreCase("status")) {
            sender.sendMessage("§e[AnvilDisenchant] radius=" + radius
                    + " vertical=" + verticalRadius
                    + " floor=" + (requiredFloor == null ? "any" : requiredFloor)
                    + " curses=" + extractCurses
                    + " resetRepairCost=" + resetRepairCost
                    + " bookSplitting=" + allowBookSplitting
                    + " sound=" + playSound);
            return true;
        }
        sender.sendMessage("§cUso: /anvildisenchant <reload|status>");
        return true;
    }
}
