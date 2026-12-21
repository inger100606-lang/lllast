package kr.chunkland;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Zombie;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.enchantments.EnchantmentOffer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.Action;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

public final class ChunkLand extends JavaPlugin implements Listener {
    private final Map<String, UUID> claims = new HashMap<>();
    private final Map<UUID, Long> balances = new HashMap<>();
    private final Map<UUID, ItemStack> savedReforgePickaxes = new HashMap<>();
    private final Set<UUID> eggEffectPlayers = new HashSet<>();
    private NamespacedKey reforgeKey;
    private final Map<UUID, String> names = new HashMap<>();
    private final Map<UUID, UUID> lastDragonKiller = new HashMap<>();
    // Coordinates of blocks placed by the built-in fill tool; these blocks never drop items.
    private final Set<String> noDropBlocks = new HashSet<>();
    private final Map<UUID, Material> worldEditBlocks = new HashMap<>();
    private final Map<UUID, org.bukkit.Location> worldEditPos1 = new HashMap<>();
    private final Map<UUID, org.bukkit.Location> worldEditPos2 = new HashMap<>();
    private static final long WORLDEDIT_MAX_BLOCKS = 1000L;

    private static final long CLAIM_COST = 10_000L;
    private static final String MENU_TITLE = ChatColor.DARK_GREEN + "ChunkLand 메뉴";


    @Override
    public void onEnable() {
        saveDefaultConfig();
        reforgeKey = new NamespacedKey(this, "reforge");
        loadData();
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::updateDragonEggEffects, 20L, 20L);
        getLogger().info("ChunkLand enabled.");
    }

    @Override
    public void onDisable() {
        saveData();
    }

    private String chunkKey(org.bukkit.Location loc) {
        return loc.getWorld().getUID() + ":" + loc.getChunk().getX() + ":" + loc.getChunk().getZ();
    }

    private UUID owner(org.bukkit.Location loc) {
        return claims.get(chunkKey(loc));
    }

    private boolean isOwner(Player p, org.bukkit.Location loc) {
        return p.getUniqueId().equals(owner(loc));
    }

    private void msg(CommandSender s, String text) {
        s.sendMessage(ChatColor.GREEN + "[ChunkLand] " + ChatColor.WHITE + text);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName();
        if (cmd.equals("땅")) {
            if (!(sender instanceof Player p)) return true;
            String key = chunkKey(p.getLocation());
            if (claims.containsKey(key)) { msg(p, "이미 소유자가 있는 땅입니다."); return true; }
            long money = balances.getOrDefault(p.getUniqueId(), 10_000L);
            if (money < CLAIM_COST) { msg(p, "땅 구매 비용은 ₩10,000입니다."); return true; }
            balances.put(p.getUniqueId(), money - CLAIM_COST);
            claims.put(key, p.getUniqueId());
            names.put(p.getUniqueId(), p.getName());
            saveData();
            msg(p, "현재 청크를 ₩10,000에 구매했습니다.");
            return true;
        }
        if (cmd.equals("땅해제")) {
            if (!(sender instanceof Player p)) return true;
            String key = chunkKey(p.getLocation());
            if (!p.getUniqueId().equals(claims.get(key))) { msg(p, "이 땅의 소유자가 아닙니다."); return true; }
            claims.remove(key);
            balances.put(p.getUniqueId(), balances.getOrDefault(p.getUniqueId(), 10_000L) + CLAIM_COST / 2);
            saveData();
            msg(p, "현재 청크의 소유권을 해제했습니다. ₩5,000을 환불했습니다.");
            return true;
        }
        if (cmd.equals("돈")) {
            if (sender instanceof Player p) msg(p, "보유 금액: ₩" + balances.getOrDefault(p.getUniqueId(), 10_000L));
            return true;
        }
        if (cmd.equals("송금")) {
            if (!(sender instanceof Player p) || args.length != 2) return false;
            Player target = Bukkit.getPlayerExact(args[0]);
            long amount;
            try { amount = Long.parseLong(args[1]); } catch (NumberFormatException ex) { msg(p, "금액은 숫자로 입력하세요."); return true; }
            if (target == null || amount <= 0 || target.equals(p)) { msg(p, "대상 또는 금액을 확인하세요."); return true; }
            long from = balances.getOrDefault(p.getUniqueId(), 10_000L);
            if (from < amount) { msg(p, "잔액이 부족합니다."); return true; }
            balances.put(p.getUniqueId(), from - amount);
            balances.put(target.getUniqueId(), balances.getOrDefault(target.getUniqueId(), 10_000L) + amount);
            msg(p, "₩" + amount + " 송금 완료.");
            msg(target, p.getName() + "님에게 ₩" + amount + "을 받았습니다.");
            saveData();
            return true;
        }
        if (cmd.equals("돈순위")) {
            List<Map.Entry<UUID, Long>> top = balances.entrySet().stream()
                    .sorted(Map.Entry.<UUID, Long>comparingByValue().reversed()).limit(10).toList();
            msg(sender, "===== 돈 순위 TOP 10 =====");
            int i = 1;
            for (var e : top) msg(sender, i++ + ". " + names.getOrDefault(e.getKey(), Bukkit.getOfflinePlayer(e.getKey()).getName()) + " - ₩" + e.getValue());
            return true;
        }
        if (cmd.equals("돈지급") || cmd.equals("돈차감")) {
            if (!sender.hasPermission("chunkland.admin") || args.length != 2) return false;
            Player target = Bukkit.getPlayerExact(args[0]);
            long amount;
            try { amount = Long.parseLong(args[1]); } catch (NumberFormatException ex) { msg(sender, "금액을 확인하세요."); return true; }
            if (target == null || amount <= 0) { msg(sender, "접속 중인 플레이어와 양의 금액이 필요합니다."); return true; }
            long current = balances.getOrDefault(target.getUniqueId(), 10_000L);
            balances.put(target.getUniqueId(), cmd.equals("돈지급") ? current + amount : Math.max(0, current - amount));
            saveData();
            msg(sender, "처리했습니다.");
            return true;
        }
        if (cmd.equals("판매")) {
            if (!(sender instanceof Player p)) return true;
            Map<Material, Long> prices = Map.of(
                    Material.EMERALD, 15000L, Material.NETHERITE_INGOT, 10000L,
                    Material.DIAMOND, 2000L, Material.GOLD_INGOT, 500L,
                    Material.IRON_INGOT, 250L, Material.COAL, 100L,
                    Material.LAPIS_LAZULI, 100L, Material.REDSTONE, 100L
            );
            long total = 0;
            for (var entry : prices.entrySet()) {
                int count = 0;
                for (ItemStack item : p.getInventory().getStorageContents()) {
                    if (item != null && item.getType() == entry.getKey()) count += item.getAmount();
                }
                if (count > 0) {
                    p.getInventory().remove(entry.getKey());
                    total += count * entry.getValue();
                }
            }
            if (total == 0) msg(p, "판매할 수 있는 광물이 없습니다.");
            else {
                balances.put(p.getUniqueId(), balances.getOrDefault(p.getUniqueId(), 10_000L) + total);
                msg(p, "광물을 판매해 ₩" + total + "을 얻었습니다.");
                saveData();
            }
            return true;
        }
        if (cmd.equals("메뉴")) {
            if (sender instanceof Player p) openMainMenu(p);
            return true;
        }
        if (cmd.equals("월드에딧")) {
            if (!(sender instanceof Player p)) return true;
            if (args.length != 1) { msg(p, "사용법: /월드에딧 <블록이름> (예: /월드에딧 stone)"); return true; }
            String materialName = args[0].replace(" ", "_").toUpperCase(Locale.ROOT);
            Material material = Material.matchMaterial(materialName);
            if (material == null || !material.isBlock() || material.isAir()) {
                msg(p, "올바른 블록 이름을 입력하세요. 예: stone, diamond_block, oak_planks");
                return true;
            }
            worldEditBlocks.put(p.getUniqueId(), material);
            worldEditPos1.remove(p.getUniqueId());
            worldEditPos2.remove(p.getUniqueId());
            ItemStack axe = new ItemStack(Material.WOODEN_AXE);
            ItemMeta meta = axe.getItemMeta();
            meta.setDisplayName(ChatColor.GOLD + "ChunkLand 영역 선택 도끼");
            meta.setLore(List.of(ChatColor.GRAY + "우클릭: 첫 번째/두 번째 좌표 선택"));
            axe.setItemMeta(meta);
            p.getInventory().addItem(axe).values().forEach(drop -> p.getWorld().dropItemNaturally(p.getLocation(), drop));
            msg(p, "채울 블록: " + material.name() + ". 자기 땅에서 나무 도끼로 두 지점을 우클릭하세요.");
            return true;
        }
        return false;
    }

    private ItemStack item(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(ChatColor.YELLOW + name);
        meta.setLore(Arrays.stream(lore).map(s -> ChatColor.GRAY + s).toList());
        stack.setItemMeta(meta);
        return stack;
    }

    private void openMainMenu(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, MENU_TITLE);
        inv.setItem(10, item(Material.GOLD_INGOT, "내 돈", "잔액: ₩" + balances.getOrDefault(p.getUniqueId(), 10_000L)));
        inv.setItem(12, item(Material.GRASS_BLOCK, "내 땅", "땅 구매 및 보호"));
        inv.setItem(14, item(Material.EMERALD, "광석 팔기", "/판매 명령어 사용"));
        inv.setItem(22, item(Material.BOOK, "경제 정보", "돈 순위 및 송금"));
        p.openInventory(inv);
    }


    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        String title = e.getView().getTitle();
        if (title.equals(MENU_TITLE)) {
            e.setCancelled(true);
            ItemStack clicked = e.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta()) return;
            String name = ChatColor.stripColor(clicked.getItemMeta().getDisplayName());
            if (title.equals(MENU_TITLE)) {
                if (name.equals("광석 팔기")) p.performCommand("판매");
                else if (name.equals("내 돈")) msg(p, "잔액: ₩" + balances.getOrDefault(p.getUniqueId(), 10_000L));
                else if (name.equals("내 땅")) {
                    UUID id = owner(p.getLocation());
                    msg(p, id == null ? "현재 청크는 미소유 상태입니다." : "현재 청크 소유자: " + names.getOrDefault(id, "알 수 없음"));
                }
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        names.put(p.getUniqueId(), p.getName());
        balances.putIfAbsent(p.getUniqueId(), 10_000L);
        saveData();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { saveData(); }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        UUID claimedOwner = owner(e.getBlock().getLocation());
        if (claimedOwner != null && !claimedOwner.equals(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
            msg(e.getPlayer(), "다른 플레이어의 땅에서는 블록을 부술 수 없습니다.");
            return;
        }
        if (e.getBlock().getType() == Material.DRAGON_EGG) {
            e.setCancelled(true);
            e.getBlock().setType(Material.AIR, false);
            ItemStack egg = new ItemStack(Material.DRAGON_EGG);
            Map<Integer, ItemStack> leftover = e.getPlayer().getInventory().addItem(egg);
            leftover.values().forEach(item -> e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation(), item));
            return;
        }
        String key = blockKey(e.getBlock().getLocation());
        if (noDropBlocks.remove(key)) {
            e.setDropItems(false);
        }
        UUID id = owner(e.getBlock().getLocation());
        if (id != null && !id.equals(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
            msg(e.getPlayer(), "다른 플레이어의 땅에서는 블록을 부술 수 없습니다.");
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        UUID id = owner(e.getBlock().getLocation());
        if (id != null && !id.equals(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
            msg(e.getPlayer(), "다른 플레이어의 땅에는 블록을 설치할 수 없습니다.");
        }
    }

    @EventHandler
    public void onWorldEditSelect(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        Player p = e.getPlayer();
        if (e.getItem() == null || e.getItem().getType() != Material.WOODEN_AXE) return;
        UUID id = p.getUniqueId();
        Material fill = worldEditBlocks.get(id);
        if (fill == null) return;
        e.setCancelled(true);
        Block clicked = e.getClickedBlock();
        if (!isOwner(p, clicked.getLocation())) {
            msg(p, "영역 선택은 자신의 땅 안에서만 가능합니다.");
            return;
        }
        org.bukkit.Location point = clicked.getLocation();
        if (!worldEditPos1.containsKey(id)) {
            worldEditPos1.put(id, point.clone());
            msg(p, "첫 번째 좌표 설정: " + point.getBlockX() + ", " + point.getBlockY() + ", " + point.getBlockZ());
            return;
        }
        if (!worldEditPos2.containsKey(id)) {
            org.bukkit.Location first = worldEditPos1.get(id);
            if (!first.getWorld().equals(point.getWorld())) { msg(p, "같은 월드에서 선택해야 합니다."); return; }
            worldEditPos2.put(id, point.clone());
            fillSelectedArea(p, fill, first, point);
            return;
        }
        worldEditPos1.put(id, point.clone());
        worldEditPos2.remove(id);
        msg(p, "첫 번째 좌표를 다시 설정했습니다. 두 번째 위치를 우클릭하세요.");
    }

    private void fillSelectedArea(Player p, Material material, org.bukkit.Location a, org.bukkit.Location b) {
        int minX = Math.min(a.getBlockX(), b.getBlockX());
        int maxX = Math.max(a.getBlockX(), b.getBlockX());
        int minY = Math.max(p.getWorld().getMinHeight(), Math.min(a.getBlockY(), b.getBlockY()));
        int maxY = Math.min(p.getWorld().getMaxHeight() - 1, Math.max(a.getBlockY(), b.getBlockY()));
        int minZ = Math.min(a.getBlockZ(), b.getBlockZ());
        int maxZ = Math.max(a.getBlockZ(), b.getBlockZ());
        long volume = (long)(maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        UUID playerId = p.getUniqueId();
        if (volume > WORLDEDIT_MAX_BLOCKS) {
            msg(p, "선택 영역이 너무 큽니다. 최대 " + WORLDEDIT_MAX_BLOCKS + "블록까지 가능합니다.");
            worldEditPos1.remove(playerId); worldEditPos2.remove(playerId); return;
        }
        // Every intersected chunk must be claimed by this player; prevents cross-claim edits.
        for (int cx = Math.floorDiv(minX, 16); cx <= Math.floorDiv(maxX, 16); cx++) {
            for (int cz = Math.floorDiv(minZ, 16); cz <= Math.floorDiv(maxZ, 16); cz++) {
                String key = a.getWorld().getUID() + ":" + cx + ":" + cz;
                if (!playerId.equals(claims.get(key))) {
                    msg(p, "선택 영역 전체가 자신의 땅이어야 합니다. 다른 땅 또는 미소유 청크가 포함되어 있어 취소했습니다.");
                    worldEditPos1.remove(playerId); worldEditPos2.remove(playerId); return;
                }
            }
        }
        int changed = 0;
        for (int x = minX; x <= maxX; x++) for (int y = minY; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++) {
            Block block = a.getWorld().getBlockAt(x, y, z);
            if (block.getType() != material) { block.setType(material, false); changed++; }
        }
        msg(p, "완료! " + changed + "개 블록을 " + material.name() + "(으)로 변경했습니다.");
        worldEditPos1.remove(playerId); worldEditPos2.remove(playerId);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        UUID id = owner(e.getClickedBlock().getLocation());
        if (id != null && !id.equals(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent e) {
        Entity victim = e.getEntity();
        Entity damager = e.getDamager();
        Player attacker = damager instanceof Player pl ? pl :
                damager instanceof Projectile proj && proj.getShooter() instanceof Player pl ? pl : null;

        // In a claimed chunk, non-owners cannot damage the land owner.
        if (victim instanceof Player target && attacker != null) {
            UUID landOwner = owner(target.getLocation());
            if (landOwner != null && landOwner.equals(target.getUniqueId()) && !attacker.getUniqueId().equals(landOwner)) {
                e.setCancelled(true);
                return;
            }
        }

        // Bow hit sound: shooter only, only when an arrow actually hits a player.
        if (victim instanceof Player && damager instanceof Projectile proj &&
                proj.getType().name().equals("ARROW") && proj.getShooter() instanceof Player shooter) {
            shooter.playSound(shooter.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
        }
    }

    @EventHandler
    public void onDragonDeath(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof EnderDragon)) return;
        Player killer = e.getEntity().getKiller();
        if (killer != null) {
            e.setDroppedExp(0);
            killer.giveExp(8670); // Total XP required to reach level 60 from level 0.
            msg(killer, "엔더 드래곤 처치 보상으로 60레벨 분량의 경험치를 획득했습니다.");
        }
    }

    private boolean hasDragonEgg(Player p) {
        for (ItemStack item : p.getInventory().getContents())
            if (item != null && item.getType() == Material.DRAGON_EGG && item.getAmount() > 0) return true;
        return false;
    }

    private void updateDragonEggEffects() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean hasEgg = hasDragonEgg(p);
            if (hasEgg) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0, true, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 60, 0, true, false, false));
                eggEffectPlayers.add(p.getUniqueId());
            } else if (eggEffectPlayers.remove(p.getUniqueId())) {
                PotionEffect speed = p.getPotionEffect(PotionEffectType.SPEED);
                PotionEffect haste = p.getPotionEffect(PotionEffectType.HASTE);
                if (speed != null && speed.getAmplifier() == 0) p.removePotionEffect(PotionEffectType.SPEED);
                if (haste != null && haste.getAmplifier() == 0) p.removePotionEffect(PotionEffectType.HASTE);
            }
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        int totalXp = totalExperience(p);
        e.setKeepLevel(false);
        e.setNewLevel(0);
        e.setNewExp(0);
        e.setDroppedExp(totalXp);

        ItemStack protectedPickaxe = null;
        Iterator<ItemStack> iterator = e.getDrops().iterator();
        while (iterator.hasNext()) {
            ItemStack item = iterator.next();
            if (isReforgePickaxe(item)) {
                if (protectedPickaxe == null) protectedPickaxe = item.clone();
                iterator.remove();
            }
        }
        if (protectedPickaxe != null) savedReforgePickaxes.put(p.getUniqueId(), protectedPickaxe);
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        Bukkit.getScheduler().runTask(this, () -> {
            ItemStack item = savedReforgePickaxes.remove(id);
            if (item == null) return;
            Map<Integer, ItemStack> leftover = e.getPlayer().getInventory().addItem(item);
            leftover.values().forEach(drop -> e.getPlayer().getWorld().dropItemNaturally(e.getPlayer().getLocation(), drop));
        });
    }

    private int totalExperience(Player p) {
        int level = p.getLevel();
        int base;
        if (level <= 16) base = level * level + 6 * level;
        else if (level <= 31) base = (int) Math.floor(2.5 * level * level - 40.5 * level + 360);
        else base = (int) Math.floor(4.5 * level * level - 162.5 * level + 2220);
        return Math.max(0, base + Math.round(p.getExp() * p.getExpToLevel()));
    }

    private boolean isPickaxe(ItemStack item) {
        if (item == null) return false;
        return switch (item.getType()) {
            case WOODEN_PICKAXE, STONE_PICKAXE, IRON_PICKAXE, GOLDEN_PICKAXE,
                 DIAMOND_PICKAXE, NETHERITE_PICKAXE -> true;
            default -> false;
        };
    }

    private boolean isReforgePickaxe(ItemStack item) {
        if (!isPickaxe(item) || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(reforgeKey, PersistentDataType.BYTE);
    }

    @EventHandler
    public void onPrepareEnchant(PrepareItemEnchantEvent e) {
        if (!isPickaxe(e.getItem())) return;
        if (e.getEnchantmentBonus() != 0) return;
        EnchantmentOffer[] offers = e.getOffers();
        if (offers.length > 0) offers[0] = new EnchantmentOffer(Enchantment.EFFICIENCY, 1, 1);
    }

    private boolean hasEnchantingBookshelves(org.bukkit.block.Block table) {
        org.bukkit.Location center = table.getLocation();
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
            for (int dy = 0; dy <= 1; dy++) {
                if (center.clone().add(dx, dy, dz).getBlock().getType() == Material.BOOKSHELF) return true;
            }
        }
        return false;
    }

    @EventHandler
    public void onEnchant(EnchantItemEvent e) {
        if (!isPickaxe(e.getItem()) || hasEnchantingBookshelves(e.getEnchantBlock())) return;
        if (e.getExpLevelCost() == 1 && e.getEnchantsToAdd().containsKey(Enchantment.EFFICIENCY)) {
            e.getEnchantsToAdd().clear();
            ItemStack result = e.getItem();
            ItemMeta meta = result.getItemMeta();
            meta.getPersistentDataContainer().set(reforgeKey, PersistentDataType.BYTE, (byte) 1);
            List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            lore.add(ChatColor.LIGHT_PURPLE + "재련 I");
            meta.setLore(lore);
            result.setItemMeta(meta);
            msg(e.getEnchanter(), "숨겨진 인챈트를 발견했습니다.");
        }
    }

    @EventHandler
    public void onPrepareAnvil(PrepareAnvilEvent e) {
        ItemStack first = e.getInventory().getItem(0);
        ItemStack second = e.getInventory().getItem(1);
        if (first == null || second == null || !first.hasItemMeta() || !second.hasItemMeta()) return;
        ItemStack result = first.clone();
        ItemMeta meta = result.getItemMeta();
        boolean changed = false;
        for (Enchantment enchantment : List.of(Enchantment.SHARPNESS, Enchantment.PROTECTION)) {
            int a = first.getEnchantmentLevel(enchantment);
            int b = second.getEnchantmentLevel(enchantment);
            if (b <= 0 || !enchantment.canEnchantItem(result)) continue;
            int level = a == b ? a + 1 : Math.max(a, b);
            int cap = enchantment == Enchantment.SHARPNESS ? 10 : 7;
            meta.addEnchant(enchantment, Math.min(level, cap), true);
            changed = true;
        }
        if (isReforgePickaxe(first) && second.containsEnchantment(Enchantment.SILK_TOUCH)) {
            meta.getPersistentDataContainer().remove(reforgeKey);
            changed = true;
        }
        if (changed) {
            result.setItemMeta(meta);
            e.setResult(result);
            e.getInventory().setRepairCost(Math.max(1, e.getInventory().getRepairCost()));
        }
    }

    @EventHandler
    public void onReforgeMine(BlockBreakEvent e) {
        ItemStack tool = e.getPlayer().getInventory().getItemInMainHand();
        if (!isReforgePickaxe(tool) || tool.containsEnchantment(Enchantment.SILK_TOUCH)) return;
        Material block = e.getBlock().getType();
        Material output = switch (block) {
            case IRON_ORE, DEEPSLATE_IRON_ORE -> Material.IRON_INGOT;
            case GOLD_ORE, DEEPSLATE_GOLD_ORE, NETHER_GOLD_ORE -> Material.GOLD_INGOT;
            case ANCIENT_DEBRIS -> Material.NETHERITE_INGOT;
            default -> null;
        };
        if (output == null) return;
        e.setDropItems(false);
        int fortune = tool.getEnchantmentLevel(Enchantment.FORTUNE);
        int amount = 1 + (fortune > 0 ? new Random().nextInt(fortune + 1) : 0);
        e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation(), new ItemStack(output, amount));
    }

    @EventHandler
    public void onVillagerTransform(EntityTransformEvent e) {
        if (!(e.getEntity() instanceof Villager) || !(e.getTransformedEntity() instanceof org.bukkit.entity.ZombieVillager)) return;
        // Vanilla zombie conversion chance is configured by server difficulty.
        // This event keeps normal conversion data; 100% conversion requires a dedicated damage/death handler.
    }


    private String blockKey(org.bukkit.Location loc) {
        return loc.getWorld().getUID() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    private void markNoDrop(org.bukkit.block.Block block) {
        noDropBlocks.add(blockKey(block.getLocation()));
    }

    private void loadData() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        var cfg = getConfig();
        noDropBlocks.addAll(cfg.getStringList("no-drop-blocks"));
        if (cfg.isConfigurationSection("claims")) {
            for (String key : cfg.getConfigurationSection("claims").getKeys(false)) {
                String raw = cfg.getString("claims." + key);
                try { claims.put(key, UUID.fromString(raw)); } catch (Exception ignored) {}
            }
        }
        if (cfg.isConfigurationSection("balances")) {
            for (String key : cfg.getConfigurationSection("balances").getKeys(false)) {
                try { balances.put(UUID.fromString(key), cfg.getLong("balances." + key)); } catch (Exception ignored) {}
            }
        }
        if (cfg.isConfigurationSection("names")) {
            for (String key : cfg.getConfigurationSection("names").getKeys(false)) {
                try { names.put(UUID.fromString(key), cfg.getString("names." + key, "Unknown")); } catch (Exception ignored) {}
            }
        }
    }

    private void saveData() {
        var cfg = getConfig();
        cfg.set("no-drop-blocks", new ArrayList<>(noDropBlocks));
        cfg.set("claims", null);
        claims.forEach((k, v) -> cfg.set("claims." + k, v.toString()));
        cfg.set("balances", null);
        balances.forEach((k, v) -> cfg.set("balances." + k, v));
        cfg.set("names", null);
        names.forEach((k, v) -> cfg.set("names." + k, v));
        saveConfig();
    }
}
