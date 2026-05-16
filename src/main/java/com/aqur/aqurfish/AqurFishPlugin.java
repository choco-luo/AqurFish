package com.aqur.aqurfish;

import io.lumine.mythic.api.mobs.MythicMob;
import io.lumine.mythic.bukkit.BukkitAdapter;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.items.MythicItem;
import io.lumine.mythic.core.mobs.ActiveMob;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public final class AqurFishPlugin extends JavaPlugin implements Listener {

    private static final String ITEM_REWARD_FILE = "rewards/mythic-items.yml";
    private static final String MOB_REWARD_FILE = "rewards/mythic-mobs.yml";

    private final List<RewardEntry> rewards = new ArrayList<>();
    private BiteSpeedConfig biteSpeedConfig = BiteSpeedConfig.defaults();
    private ReelAnimationConfig reelAnimationConfig = ReelAnimationConfig.defaults();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ensureDefaultRewardFiles();
        reloadPluginConfig();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info(
                "AqurFish enabled. Loaded rewards: " + rewards.size()
                        + ", bite base: " + biteSpeedConfig.baseSeconds() + "s"
                        + ", variance: " + biteSpeedConfig.varianceSeconds() + "s"
                        + ", reel animation: " + reelAnimationConfig.enabled()
        );
    }

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.FISHING) {
            applyBiteSpeed(event.getHook());
            return;
        }

        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) {
            return;
        }

        if (rewards.isEmpty()) {
            return;
        }

        FishHook hook = event.getHook();
        if (hook != null) {
            if (hook.getScoreboardTags().contains("aqurfish_rewarded")) {
                return;
            }
            hook.addScoreboardTag("aqurfish_rewarded");
        }

        RewardEntry reward = pickReward();
        if (reward == null) {
            return;
        }

        event.setExpToDrop(0);
        if (event.getCaught() != null && event.getCaught().isValid()) {
            event.getCaught().remove();
        }

        Player player = event.getPlayer();
        Location rewardLocation = hook != null ? hook.getLocation() : player.getLocation();
        executeReward(player, rewardLocation, reward);
    }

    private void executeReward(Player player, Location location, RewardEntry reward) {
        MythicBukkit mythic = MythicBukkit.inst();
        if (mythic == null) {
            getLogger().warning("MythicMobs is not loaded, skipped reward: " + reward.id());
            return;
        }

        switch (reward.type()) {
            case MYTHIC_ITEM -> giveMythicItem(mythic, player, location, reward);
            case MYTHIC_MOB -> spawnMythicMob(mythic, player, location, reward);
        }
    }

    private void giveMythicItem(MythicBukkit mythic, Player player, Location location, RewardEntry reward) {
        Optional<MythicItem> itemOptional = mythic.getItemManager().getItem(reward.id());
        if (itemOptional.isEmpty()) {
            getLogger().warning("Missing Mythic item: " + reward.id());
            return;
        }

        ItemStack stack = BukkitAdapter.adapt(itemOptional.get().generateItemStack(reward.amount()));
        if (stack == null || stack.getType().isAir()) {
            getLogger().warning("Failed to generate Mythic item stack: " + reward.id());
            return;
        }

        if (reelAnimationConfig.enabled()) {
            launchItemTowardPlayer(player, location, stack);
        } else {
            player.getInventory().addItem(stack).values().forEach(leftover ->
                    player.getWorld().dropItemNaturally(player.getLocation(), leftover)
            );
        }

        if (getConfig().getBoolean("announce-result", true)) {
            player.sendMessage(ChatColor.GOLD + "[AqurFish] " + ChatColor.YELLOW + "你釣到了 Mythic 物品: " + reward.id());
        }
    }

    private void spawnMythicMob(MythicBukkit mythic, Player player, Location location, RewardEntry reward) {
        Optional<MythicMob> mobOptional = mythic.getMobManager().getMythicMob(reward.id());
        if (mobOptional.isEmpty()) {
            getLogger().warning("Missing Mythic mob: " + reward.id());
            return;
        }

        int spawnAmount = Math.max(1, reward.amount());
        for (int i = 0; i < spawnAmount; i++) {
            ActiveMob spawned = mobOptional.get().spawn(BukkitAdapter.adapt(location), 1.0D);
            if (spawned == null) {
                getLogger().warning("Failed to spawn Mythic mob: " + reward.id());
                continue;
            }

            if (reelAnimationConfig.enabled()) {
                launchSpawnedMobTowardPlayer(player, spawned);
            }
        }

        if (getConfig().getBoolean("announce-result", true)) {
            player.sendMessage(ChatColor.GOLD + "[AqurFish] " + ChatColor.YELLOW + "你釣到了 Mythic 生物: " + reward.id());
        }
    }

    private RewardEntry pickReward() {
        double totalWeight = rewards.stream().mapToDouble(RewardEntry::weight).sum();
        if (totalWeight <= 0.0D) {
            return null;
        }

        double roll = ThreadLocalRandom.current().nextDouble(totalWeight);
        double cumulative = 0.0D;
        for (RewardEntry reward : rewards) {
            cumulative += reward.weight();
            if (roll <= cumulative) {
                return reward;
            }
        }

        return rewards.get(rewards.size() - 1);
    }

    private void applyBiteSpeed(FishHook hook) {
        if (hook == null || !biteSpeedConfig.enabled()) {
            return;
        }

        double minSeconds = Math.max(0.05D, biteSpeedConfig.baseSeconds() - biteSpeedConfig.varianceSeconds());
        double maxSeconds = Math.max(minSeconds, biteSpeedConfig.baseSeconds() + biteSpeedConfig.varianceSeconds());

        int minTicks = secondsToTicks(minSeconds);
        int maxTicks = secondsToTicks(maxSeconds);

        hook.setWaitTime(minTicks, maxTicks);
        hook.setLureTime(biteSpeedConfig.minLureTicks(), biteSpeedConfig.maxLureTicks());
        hook.setApplyLure(biteSpeedConfig.applyLureEnchantment());
        hook.setRainInfluenced(biteSpeedConfig.rainInfluenced());
        hook.setSkyInfluenced(biteSpeedConfig.skyInfluenced());
    }

    private void launchItemTowardPlayer(Player player, Location hookLocation, ItemStack stack) {
        if (hookLocation.getWorld() == null) {
            return;
        }

        Location spawnLocation = hookLocation.clone().add(0.0D, reelAnimationConfig.spawnYOffset(), 0.0D);
        Item itemEntity = hookLocation.getWorld().dropItem(spawnLocation, stack);
        itemEntity.setPickupDelay(reelAnimationConfig.itemPickupDelayTicks());
        launchEntityTowardPlayer(player, itemEntity, reelAnimationConfig.itemHorizontalSpeed(), reelAnimationConfig.itemVerticalBoost());
    }

    private void launchSpawnedMobTowardPlayer(Player player, ActiveMob activeMob) {
        if (activeMob.getEntity() == null) {
            return;
        }

        Entity bukkitEntity = activeMob.getEntity().getBukkitEntity();
        if (bukkitEntity == null) {
            return;
        }

        launchEntityTowardPlayer(player, bukkitEntity, reelAnimationConfig.mobHorizontalSpeed(), reelAnimationConfig.mobVerticalBoost());
    }

    private void launchEntityTowardPlayer(Player player, Entity entity, double horizontalSpeed, double verticalBoost) {
        Location from = entity.getLocation();
        Location target = player.getLocation().add(0.0D, reelAnimationConfig.targetYOffset(), 0.0D);
        Vector velocity = createReelVelocity(from, target, horizontalSpeed, verticalBoost, reelAnimationConfig.maxVelocity());
        entity.setFallDistance(0.0F);
        entity.setVelocity(velocity);
    }

    private static Vector createReelVelocity(
            Location from,
            Location target,
            double horizontalSpeed,
            double verticalBoost,
            double maxVelocity
    ) {
        Vector direction = target.toVector().subtract(from.toVector());
        direction.setY(0.0D);

        Vector velocity = new Vector(0.0D, verticalBoost, 0.0D);
        if (direction.lengthSquared() > 0.0001D) {
            direction.normalize().multiply(Math.max(0.01D, horizontalSpeed));
            velocity.add(direction);
        }

        if (velocity.lengthSquared() > maxVelocity * maxVelocity) {
            velocity.normalize().multiply(maxVelocity);
        }
        return velocity;
    }

    private void reloadPluginConfig() {
        reloadRewardConfig();
        loadBiteSpeedConfig();
        loadReelAnimationConfig();
    }

    private void reloadRewardConfig() {
        rewards.clear();

        int loadedItems = loadRewardsFromFile(ITEM_REWARD_FILE, RewardType.MYTHIC_ITEM, "items");
        int loadedMobs = loadRewardsFromFile(MOB_REWARD_FILE, RewardType.MYTHIC_MOB, "mobs");

        if (rewards.isEmpty()) {
            getLogger().warning("No reward entries loaded. Check " + ITEM_REWARD_FILE + " and " + MOB_REWARD_FILE + ".");
        } else {
            getLogger().info("Loaded reward entries -> items: " + loadedItems + ", mobs: " + loadedMobs);
        }
    }

    private int loadRewardsFromFile(String relativePath, RewardType rewardType, String listPath) {
        File file = new File(getDataFolder(), relativePath);
        if (!file.exists()) {
            getLogger().warning("Missing reward file: " + file.getPath());
            return 0;
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        List<Map<?, ?>> rawRewards = yaml.getMapList(listPath);
        if (rawRewards.isEmpty()) {
            rawRewards = yaml.getMapList("rewards");
        }

        int loadedCount = 0;
        for (int i = 0; i < rawRewards.size(); i++) {
            Map<?, ?> row = rawRewards.get(i);

            String idValue = asString(row.get("id"));
            int amountValue = parseInt(row.get("amount"), 1);
            double weightValue = parseDouble(row.get("weight"), 1.0D);

            if (idValue.isEmpty()) {
                getLogger().warning("Invalid reward in " + relativePath + " entry #" + i + ", missing id.");
                continue;
            }

            if (amountValue < 1) {
                getLogger().warning("Invalid amount in " + relativePath + " entry #" + i + ": " + amountValue);
                continue;
            }

            if (weightValue <= 0.0D) {
                getLogger().warning("Invalid weight in " + relativePath + " entry #" + i + ": " + weightValue);
                continue;
            }

            rewards.add(new RewardEntry(rewardType, idValue, amountValue, weightValue));
            loadedCount++;
        }
        return loadedCount;
    }

    private void ensureDefaultRewardFiles() {
        saveDefaultResourceIfMissing(ITEM_REWARD_FILE);
        saveDefaultResourceIfMissing(MOB_REWARD_FILE);
    }

    private void saveDefaultResourceIfMissing(String resourcePath) {
        File output = new File(getDataFolder(), resourcePath);
        if (output.exists()) {
            return;
        }

        try {
            saveResource(resourcePath, false);
        } catch (IllegalArgumentException exception) {
            getLogger().severe("Default reward resource not found in jar: " + resourcePath);
        }
    }

    private void loadBiteSpeedConfig() {
        double baseSeconds = parseDouble(getConfig().get("bite-speed.base-seconds"), 8.0D);
        double varianceSeconds = parseDouble(getConfig().get("bite-speed.variance-seconds"), 1.0D);
        double lureSeconds = parseDouble(getConfig().get("bite-speed.lure-seconds"), 1.0D);
        double lureVarianceSeconds = parseDouble(getConfig().get("bite-speed.lure-variance-seconds"), 0.25D);
        boolean enabled = getConfig().getBoolean("bite-speed.enabled", true);
        boolean applyLureEnchantment = getConfig().getBoolean("bite-speed.apply-lure-enchantment", false);
        boolean rainInfluenced = getConfig().getBoolean("bite-speed.rain-influenced", false);
        boolean skyInfluenced = getConfig().getBoolean("bite-speed.sky-influenced", false);

        if (baseSeconds <= 0.0D) {
            getLogger().warning("bite-speed.base-seconds must be > 0. Using 8.0.");
            baseSeconds = 8.0D;
        }
        if (varianceSeconds < 0.0D) {
            getLogger().warning("bite-speed.variance-seconds must be >= 0. Using 1.0.");
            varianceSeconds = 1.0D;
        }
        if (lureSeconds <= 0.0D) {
            getLogger().warning("bite-speed.lure-seconds must be > 0. Using 1.0.");
            lureSeconds = 1.0D;
        }
        if (lureVarianceSeconds < 0.0D) {
            getLogger().warning("bite-speed.lure-variance-seconds must be >= 0. Using 0.25.");
            lureVarianceSeconds = 0.25D;
        }

        int minLureTicks = secondsToTicks(Math.max(0.05D, lureSeconds - lureVarianceSeconds));
        int maxLureTicks = secondsToTicks(Math.max((double) minLureTicks / 20.0D, lureSeconds + lureVarianceSeconds));
        biteSpeedConfig = new BiteSpeedConfig(
                enabled,
                baseSeconds,
                varianceSeconds,
                minLureTicks,
                maxLureTicks,
                applyLureEnchantment,
                rainInfluenced,
                skyInfluenced
        );
    }

    private void loadReelAnimationConfig() {
        boolean enabled = getConfig().getBoolean("reel-animation.enabled", true);
        double spawnYOffset = parseDouble(getConfig().get("reel-animation.spawn-y-offset"), 0.15D);
        double targetYOffset = parseDouble(getConfig().get("reel-animation.target-y-offset"), 1.05D);
        double maxVelocity = parseDouble(getConfig().get("reel-animation.max-velocity"), 2.4D);
        double itemHorizontalSpeed = parseDouble(getConfig().get("reel-animation.item-horizontal-speed"), 0.65D);
        double itemVerticalBoost = parseDouble(getConfig().get("reel-animation.item-vertical-boost"), 0.42D);
        int itemPickupDelayTicks = parseInt(getConfig().get("reel-animation.item-pickup-delay-ticks"), 4);
        double mobHorizontalSpeed = parseDouble(getConfig().get("reel-animation.mob-horizontal-speed"), 0.58D);
        double mobVerticalBoost = parseDouble(getConfig().get("reel-animation.mob-vertical-boost"), 0.35D);

        if (maxVelocity <= 0.0D) {
            getLogger().warning("reel-animation.max-velocity must be > 0. Using 2.4.");
            maxVelocity = 2.4D;
        }
        if (itemPickupDelayTicks < 0) {
            getLogger().warning("reel-animation.item-pickup-delay-ticks must be >= 0. Using 4.");
            itemPickupDelayTicks = 4;
        }

        reelAnimationConfig = new ReelAnimationConfig(
                enabled,
                spawnYOffset,
                targetYOffset,
                maxVelocity,
                Math.max(0.01D, itemHorizontalSpeed),
                Math.max(0.01D, itemVerticalBoost),
                itemPickupDelayTicks,
                Math.max(0.01D, mobHorizontalSpeed),
                Math.max(0.01D, mobVerticalBoost)
        );
    }

    private static int secondsToTicks(double seconds) {
        return Math.max(1, (int) Math.round(seconds * 20.0D));
    }

    private static String asString(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private static int parseInt(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static double parseDouble(Object value, double fallback) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value == null) {
            return fallback;
        }
        try {
            return Double.parseDouble(value.toString().trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private enum RewardType {
        MYTHIC_ITEM,
        MYTHIC_MOB
    }

    private record BiteSpeedConfig(
            boolean enabled,
            double baseSeconds,
            double varianceSeconds,
            int minLureTicks,
            int maxLureTicks,
            boolean applyLureEnchantment,
            boolean rainInfluenced,
            boolean skyInfluenced
    ) {
        private static BiteSpeedConfig defaults() {
            return new BiteSpeedConfig(true, 8.0D, 1.0D, 15, 25, false, false, false);
        }
    }

    private record ReelAnimationConfig(
            boolean enabled,
            double spawnYOffset,
            double targetYOffset,
            double maxVelocity,
            double itemHorizontalSpeed,
            double itemVerticalBoost,
            int itemPickupDelayTicks,
            double mobHorizontalSpeed,
            double mobVerticalBoost
    ) {
        private static ReelAnimationConfig defaults() {
            return new ReelAnimationConfig(true, 0.15D, 1.05D, 2.4D, 0.65D, 0.42D, 4, 0.58D, 0.35D);
        }
    }

    private record RewardEntry(RewardType type, String id, int amount, double weight) {
    }
}
