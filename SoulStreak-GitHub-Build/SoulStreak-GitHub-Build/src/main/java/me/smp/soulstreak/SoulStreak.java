package me.smp.soulstreak;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class SoulStreak extends JavaPlugin implements Listener {
    private record Tag(UUID enemy, long until, BossBar bar) {}

    private final Map<UUID, Tag> tags = new HashMap<>();
    private final Map<String, Long> recentKills = new HashMap<>();
    private final MiniMessage mm = MiniMessage.miniMessage();
    private File dataFile;
    private YamlConfiguration data;
    private double angle;
    private final Map<UUID, Long> stealReady = new HashMap<>();
    private final Map<UUID, Long> pulseReady = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::tick, 1L, 3L);
    }

    @Override
    public void onDisable() {
        tags.forEach((id, tag) -> {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.hideBossBar(tag.bar());
        });
        save();
    }

    private void save() {
        try { data.save(dataFile); }
        catch (IOException e) { getLogger().warning("Could not save data: " + e.getMessage()); }
    }

    private int streak(UUID id) { return data.getInt(id + ".streak"); }

    private String rank(int s) {
        if (s >= 15) return "<gradient:#b44cff:#ff4cd2>VOID MONARCH</gradient>";
        if (s >= 10) return "<gradient:#ff2b2b:#8b0000>CRIMSON REAPER</gradient>";
        if (s >= 5) return "<gradient:#3ff5ff:#2b7bff>SOULFIRE</gradient>";
        if (s >= 3) return "<gradient:#ffd23f:#ff6a00>EMBER</gradient>";
        return "<gray>Wanderer</gray>";
    }

    // Draws auras and updates combat timers
    private void tick() {
        angle += 0.3;
        long now = System.currentTimeMillis();
        long length = getConfig().getInt("combat-seconds") * 1000L;

        for (Iterator<Map.Entry<UUID, Tag>> it = tags.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            Player p = Bukkit.getPlayer(entry.getKey());
            Tag tag = entry.getValue();
            long left = tag.until() - now;
            if (p == null || left <= 0) {
                if (p != null) {
                    p.hideBossBar(tag.bar());
                    p.sendActionBar(mm.deserialize("<green>You are safe to log out"));
                }
                it.remove();
                continue;
            }
            tag.bar().progress(Math.max(0f, Math.min(1f, (float) left / length)));
            tag.bar().name(mm.deserialize("<red><bold>⚔ IN COMBAT</bold> <white>" + (left / 1000 + 1) + "s"));
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            int s = streak(p.getUniqueId());
            if (s >= 5 && !p.isDead()) { // Soulfire: Speed I
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 40, 0, true, false, true));
            }
            if (s < 3 || p.isDead() || p.isSneaking() || p.getGameMode() == GameMode.SPECTATOR
                    || p.isInvisible() || p.hasPotionEffect(PotionEffectType.INVISIBILITY)) continue;
            aura(p, s);
        }
    }

    private void aura(Player p, int s) {
        World w = p.getWorld();
        Location base = p.getLocation();
        for (int i = 0; i < 2; i++) {
            double a = angle + Math.PI * i;
            Location at = base.clone().add(Math.cos(a) * 0.8, 0.2 + (Math.sin(angle) + 1) * 0.6, Math.sin(a) * 0.8);
            if (s >= 10) dust(at, Color.fromRGB(200, 0, 20), Color.BLACK);
            else if (s >= 5) w.spawnParticle(Particle.SOUL_FIRE_FLAME, at, 1, 0, 0, 0, 0);
            else w.spawnParticle(Particle.FLAME, at, 1, 0, 0, 0, 0);
        }
        if (s >= 15) { // floating crown
            for (int i = 0; i < 10; i++) {
                double a = angle / 2 + i * Math.PI / 5;
                Location at = base.clone().add(Math.cos(a) * 0.4, i % 2 == 0 ? 2.45 : 2.25, Math.sin(a) * 0.4);
                dust(at, Color.fromRGB(180, 76, 255), Color.fromRGB(255, 76, 210));
            }
        }
    }

    private void dust(Location at, Color from, Color to) {
        at.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0, 0, 0, 0,
                new Particle.DustTransition(from, to, 1f));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim) || e.getFinalDamage() <= 0) return;
        Entity source = e.getDamager();
        if (source instanceof Projectile pr && pr.getShooter() instanceof Player shooter) source = shooter;
        if (!(source instanceof Player attacker) || attacker.equals(victim)) return;

        tag(attacker, victim);
        tag(victim, attacker);

        int s = streak(attacker.getUniqueId());
        if (s >= 3 && Math.random() < 0.2) { // Ember: 20% chance to ignite
            victim.setFireTicks(Math.max(victim.getFireTicks(), 60));
        }
        long now = System.currentTimeMillis();
        if (s >= 10 && e.getDamager() == attacker && now >= stealReady.getOrDefault(attacker.getUniqueId(), 0L)) {
            attacker.heal(2); // Crimson: steal one heart
            stealReady.put(attacker.getUniqueId(), now + 5000);
            attacker.getWorld().spawnParticle(Particle.HEART, attacker.getLocation().add(0, 2, 0), 3, 0.3, 0.2, 0.3);
        }
        victim.getWorld().spawnParticle(Particle.DUST, victim.getLocation().add(0, 1, 0), 12,
                0.3, 0.4, 0.3, new Particle.DustOptions(Color.fromRGB(255, 40, 60), 1.2f));
    }

    private void tag(Player p, Player enemy) {
        Tag old = tags.get(p.getUniqueId());
        BossBar bar = old != null ? old.bar()
                : BossBar.bossBar(Component.empty(), 1f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
        if (old == null) p.showBossBar(bar);
        long until = System.currentTimeMillis() + getConfig().getInt("combat-seconds") * 1000L;
        tags.put(p.getUniqueId(), new Tag(enemy.getUniqueId(), until, bar));
    }

    // Void Monarch: sneak + swap hands for Void Pulse
    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!p.isSneaking() || streak(p.getUniqueId()) < 15 || !p.getWorld().getPVP()) return;
        e.setCancelled(true);
        long now = System.currentTimeMillis();
        long ready = pulseReady.getOrDefault(p.getUniqueId(), 0L);
        if (now < ready) {
            p.sendActionBar(mm.deserialize("<gray>Void Pulse ready in " + ((ready - now) / 1000 + 1) + "s"));
            return;
        }
        pulseReady.put(p.getUniqueId(), now + 30_000);

        Location center = p.getLocation();
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI / 24;
            for (double r = 2; r <= 6; r += 2) {
                dust(center.clone().add(Math.cos(a) * r, 0.3, Math.sin(a) * r),
                        Color.fromRGB(180, 76, 255), Color.BLACK);
            }
        }
        p.getWorld().playSound(center, Sound.ENTITY_WARDEN_SONIC_BOOM, 1f, 1.4f);

        for (Player other : p.getWorld().getPlayers()) {
            if (other.equals(p) || other.isDead() || other.getLocation().distanceSquared(center) > 36
                    || other.getGameMode() == GameMode.CREATIVE || other.getGameMode() == GameMode.SPECTATOR) continue;
            Vector push = other.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (push.lengthSquared() > 0) push.normalize();
            other.setVelocity(push.multiply(1.2).setY(0.5));
            other.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0));
            tag(p, other);
            tag(other, p);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getPlayer();
        Tag tag = tags.remove(victim.getUniqueId());
        if (tag != null) victim.hideBossBar(tag.bar());

        Player killer = victim.getKiller();
        if (killer == null && tag != null) killer = Bukkit.getPlayer(tag.enemy());
        int lost = streak(victim.getUniqueId());
        data.set(victim.getUniqueId() + ".streak", 0);

        if (killer != null && !killer.equals(victim)) reward(killer, victim, lost);
        soulRise(victim.getLocation());
        save();
    }

    private void reward(Player killer, Player victim, int lost) {
        long now = System.currentTimeMillis();
        String pair = killer.getUniqueId() + ":" + victim.getUniqueId();
        long wait = getConfig().getInt("repeat-kill-cooldown-minutes") * 60_000L;
        if (now - recentKills.getOrDefault(pair, 0L) < wait) return; // anti-farming
        recentKills.put(pair, now);

        UUID id = killer.getUniqueId();
        int s = streak(id) + 1;
        data.set(id + ".streak", s);
        data.set(id + ".name", killer.getName());
        data.set(id + ".best", Math.max(s, data.getInt(id + ".best")));

        killer.showTitle(Title.title(mm.deserialize(rank(s)),
                mm.deserialize("<white>" + s + " soul streak")));
        killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 0.7f);

        if (s == 3 || s == 5 || s == 10 || s == 15) {
            Bukkit.broadcast(mm.deserialize("<dark_gray>[<red>☠</red>]</dark_gray> <white>" + killer.getName()
                    + " <gray>is now " + rank(s) + "<gray>. Hunt them down!"));
        }
        if (lost >= 3) {
            int apples = Math.min(lost / 3, 5);
            killer.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, apples)).values()
                    .forEach(item -> killer.getWorld().dropItemNaturally(killer.getLocation(), item));
            victim.getWorld().strikeLightningEffect(victim.getLocation());
            Bukkit.broadcast(mm.deserialize("<gold>★ <white>" + killer.getName() + " <gray>ended <white>"
                    + victim.getName() + "'s <gray>" + lost + " streak and claimed <gold>"
                    + apples + " golden apple(s)"));
        }
    }

    // Double helix of souls where someone died
    private void soulRise(Location start) {
        World w = start.getWorld();
        w.playSound(start, Sound.PARTICLE_SOUL_ESCAPE, 3f, 0.8f);
        new BukkitRunnable() {
            int t;
            @Override public void run() {
                double y = t * 0.12;
                for (int i = 0; i < 2; i++) {
                    double a = t * 0.45 + Math.PI * i;
                    w.spawnParticle(Particle.SOUL_FIRE_FLAME,
                            start.clone().add(Math.cos(a) * 0.7, y, Math.sin(a) * 0.7), 2, 0, 0, 0, 0);
                }
                if (++t > 30) {
                    w.spawnParticle(Particle.END_ROD, start.clone().add(0, y, 0), 40, 0, 0, 0, 0.15);
                    cancel();
                }
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        Tag tag = tags.get(p.getUniqueId());
        if (tag == null) return;
        if (getConfig().getBoolean("kill-on-combat-log") && !Bukkit.isStopping()
                && e.getReason() == PlayerQuitEvent.QuitReason.DISCONNECTED) {
            Bukkit.broadcast(mm.deserialize("<red>" + p.getName() + " logged out during combat!"));
            p.setHealth(0);
        }
        tags.remove(p.getUniqueId());
        p.hideBossBar(tag.bar());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("top")) {
            sender.sendMessage(mm.deserialize("<gradient:#ff4c4c:#b44cff><bold>☠ BEST SOUL STREAKS ☠"));
            data.getKeys(false).stream()
                    .filter(k -> data.getInt(k + ".best") > 0)
                    .sorted((a, b) -> data.getInt(b + ".best") - data.getInt(a + ".best"))
                    .limit(10)
                    .forEach(k -> sender.sendMessage(mm.deserialize("<white>" + data.getString(k + ".name")
                            + " <dark_gray>» <red>" + data.getInt(k + ".best"))));
        } else if (sender instanceof Player p) {
            int s = streak(p.getUniqueId());
            p.sendMessage(mm.deserialize(rank(s) + " <dark_gray>» <white>streak " + s
                    + " <gray>(best " + data.getInt(p.getUniqueId() + ".best") + ")"));
        }
        return true;
    }
}
