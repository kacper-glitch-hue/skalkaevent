package pl.skypvp.skalka;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.player.PlayerJoinEvent;

public final class SkalkaListener implements Listener {

    private final SkalkaManager manager;

    public SkalkaListener(SkalkaManager manager) {
        this.manager = manager;
    }

    // LOWEST: obsługujemy cios jako pierwsi i anulujemy go, więc kryształ
    // nigdy nie wybucha, a inne pluginy (np. ochrona regionów) nie mają już nic do roboty.
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (!manager.isCrystal(event.getEntity())) {
            return;
        }
        double amount = event.getFinalDamage();
        event.setCancelled(true);

        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Entity damager = byEntity.getDamager();
            Player attacker = null;
            if (damager instanceof Player p) {
                attacker = p;
            } else if (manager.allowProjectiles()
                    && damager instanceof Projectile projectile
                    && projectile.getShooter() instanceof Player shooter) {
                attacker = shooter;
            }
            if (attacker != null) {
                manager.damage(attacker, amount);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onExplode(EntityExplodeEvent event) {
        if (manager.isCrystal(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPrime(ExplosionPrimeEvent event) {
        if (manager.isCrystal(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        manager.showTo(event.getPlayer());
    }
}
