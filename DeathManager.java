package de.cumulus.game;

import de.cumulus.Cumulus;
import de.cumulus.data.DataStore;
import de.cumulus.data.PlayerRecord;
import de.cumulus.data.PlayerState;
import de.cumulus.ui.Ui;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.network.packet.s2c.play.PlayerListS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;

import java.util.*;

public class DeathManager {
    private final MinecraftServer server;
    private final DataStore store;
    private final GraveVisuals visuals;
    /** Letzte sichere Position, für Tode im Void. */
    private final Map<UUID, Spot> lastSafe = new HashMap<>();

    private record Spot(RegistryKey<World> world, BlockPos pos) {}

    public DeathManager(MinecraftServer server, DataStore store, GraveVisuals visuals) {
        this.server = server;
        this.store = store;
        this.visuals = visuals;
    }

    public PlayerRecord record(UUID id) {
        return store.data().players.get(id.toString());
    }

    public Collection<PlayerRecord> records() {
        return store.data().players.values();
    }

    public PlayerRecord findByName(String name) {
        return records().stream().filter(r -> r.name.equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    public boolean isDowned(ServerPlayerEntity p) {
        PlayerRecord r = record(p.getUuid());
        return r != null && r.state == PlayerState.DOWNED;
    }

    public ServerWorld world(PlayerRecord r) {
        ServerWorld w = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, new Identifier(r.dimension)));
        return w != null ? w : server.getOverworld();
    }

    public static BlockPos pos(PlayerRecord r) {
        return new BlockPos(r.x, r.y, r.z);
    }

    public static BlockState graveState(PlayerRecord r) {
        Block block = Registries.BLOCK.get(new Identifier(r.graveBlock));
        return block == Blocks.AIR ? Blocks.LODESTONE.getDefaultState() : block.getDefaultState();
    }

    public PlayerRecord graveAt(ServerWorld world, BlockPos pos) {
        String dim = world.getRegistryKey().getValue().toString();
        for (PlayerRecord r : records()) {
            if (r.state == PlayerState.DOWNED && r.dimension.equals(dim) && pos(r).equals(pos)) return r;
        }
        return null;
    }

    /** @return true, wenn Cumulus den Tod übernimmt (Vanilla-Tod wird abgebrochen). */
    public boolean onDeath(ServerPlayerEntity p, DamageSource source) {
        PlayerRecord r = record(p.getUuid());
        if (r == null) return false; // Gast ohne Teilnehmerplatz

        if (r.state != PlayerState.ALIVE) { // z. B. /kill auf einen Wartenden
            p.setHealth(p.getMaxHealth());
            return true;
        }

        Text deathMessage = source.getDeathMessage(p);
        ServerWorld world = p.getServerWorld();
        BlockPos at = p.getBlockPos();
        if (source.isOf(DamageTypes.OUT_OF_WORLD)) {
            Spot safe = lastSafe.get(p.getUuid());
            if (safe != null && server.getWorld(safe.world()) != null) {
                world = server.getWorld(safe.world());
                at = safe.pos();
            } else {
                world = server.getOverworld();
                at = world.getSpawnPos();
            }
        }
        BlockPos grave = findGravePos(world, at);

        GameMode mode = p.interactionManager.getGameMode();
        r.previousGameMode = mode == GameMode.SPECTATOR ? "survival" : mode.getName();
        r.name = p.getGameProfile().getName();
        r.state = PlayerState.DOWNED;
        r.totalTicks = r.remainingTicks = Cumulus.config().graveSeconds * 20;
        r.deaths++;
        r.pendingRevive = false;
        r.dimension = world.getRegistryKey().getValue().toString();
        r.x = grave.getX();
        r.y = grave.getY();
        r.z = grave.getZ();
        r.graveBlock = Cumulus.config().graveBlock;

        // Zustand zurücksetzen, bevor der Spieler Zuschauer wird.
        p.stopRiding();
        if (p.isSleeping()) p.wakeUp();
        p.closeHandledScreen();
        if (Cumulus.config().dropInventoryOnDeath) p.getInventory().dropAll();
        p.clearStatusEffects();
        p.setHealth(p.getMaxHealth());
        p.getHungerManager().setFoodLevel(20);
        p.extinguish();
        p.setFireTicks(0);
        p.fallDistance = 0;
        p.setVelocity(Vec3d.ZERO);

        store.save(); // zuerst sichern, dann in die Welt schreiben
        server.getPlayerManager().saveAllPlayerData();
        world.setBlockState(grave, graveState(r));
        enforce(p, r);
        refreshTabName(p);

        Ui.broadcast(server, Text.empty()
                .append(Text.literal("☠ ").formatted(Formatting.RED, Formatting.BOLD))
                .append(deathMessage.copy().formatted(Formatting.RED)));
        Ui.broadcast(server, Text.literal("Baut das Grab von " + r.name + " bei " + r.x + " " + r.y + " " + r.z
                + " (" + r.dimension + ") innerhalb von " + Cumulus.config().graveSeconds + " Sekunden ab!")
                .formatted(Formatting.GRAY));
        Ui.title(p, Text.literal("DU BIST GEFALLEN").formatted(Formatting.RED, Formatting.BOLD),
                Text.literal("Warte auf Rettung. Du kannst weiter chatten.").formatted(Formatting.GRAY));
        Ui.soundAll(server, SoundEvents.ENTITY_WITHER_SPAWN, 0.4f, 1.4f);
        store.log("TOD " + r.name + " bei " + r.x + "," + r.y + "," + r.z + " " + r.dimension
                + " (" + deathMessage.getString() + ")");
        return true;
    }

    private BlockPos findGravePos(ServerWorld world, BlockPos origin) {
        int y = Math.max(world.getBottomY() + 1, Math.min(origin.getY(), world.getTopY() - 3));
        BlockPos base = world.getWorldBorder().clamp(origin.getX(), y, origin.getZ());
        for (int radius = 0; radius <= 4; radius++) {
            for (int dy = 0; dy <= 12; dy++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        BlockPos c = base.add(dx, dy, dz);
                        if (c.getY() < world.getTopY() - 2 && world.getWorldBorder().contains(c)
                                && world.getBlockState(c).isReplaceable() && graveAt(world, c) == null) {
                            return c;
                        }
                    }
                }
            }
        }
        // Notfall: nach oben, ohne Truhen oder andere Gräber zu überschreiben.
        BlockPos c = base;
        while (c.getY() < world.getTopY() - 1
                && (world.getBlockState(c).hasBlockEntity() || graveAt(world, c) != null)) {
            c = c.up();
        }
        return c;
    }

    public void tick() {
        for (PlayerRecord r : new ArrayList<>(records())) {
            if (r.state != PlayerState.DOWNED) continue;
            if (--r.remainingTicks <= 0) {
                eliminate(r);
                continue;
            }
            ServerWorld w = world(r);
            BlockPos pos = pos(r);
            // Grab wiederherstellen, falls Kolben, Wither o. ä. es entfernt haben.
            if (w.getChunkManager().isChunkLoaded(r.x >> 4, r.z >> 4) && !w.getBlockState(pos).isOf(graveState(r).getBlock())) {
                w.setBlockState(pos, graveState(r));
            }
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(UUID.fromString(r.uuid));
            if (p != null) {
                enforce(p, r);
                if (r.remainingTicks % 20 == 0) {
                    p.sendMessage(Text.literal("☠ Warte auf Rettung · " + Ui.time(r.remainingTicks))
                            .formatted(Formatting.RED), true);
                }
            }
        }
        if (server.getTicks() % 20 == 0) {
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                if (!isDowned(p) && p.isOnGround() && !p.isSpectator()) {
                    lastSafe.put(p.getUuid(), new Spot(p.getServerWorld().getRegistryKey(), p.getBlockPos()));
                }
            }
        }
    }

    /** Hält einen Wartenden als unbeweglichen Zuschauer am Grab. */
    private void enforce(ServerPlayerEntity p, PlayerRecord r) {
        if (!p.isSpectator()) p.changeGameMode(GameMode.SPECTATOR);
        if (p.getCameraEntity() != p) p.setCameraEntity(p);
        if (p.getAbilities().getFlySpeed() != 0f) {
            p.getAbilities().setFlySpeed(0f);
            p.sendAbilitiesUpdate();
        }
        ServerWorld w = world(r);
        double x = r.x + 0.5, y = r.y + 1.0, z = r.z + 0.5;
        if (p.getServerWorld() != w) {
            p.teleport(w, x, y, z, p.getYaw(), p.getPitch());
        } else if (p.squaredDistanceTo(x, y, z) > 0.04) {
            p.networkHandler.requestTeleport(x, y, z, p.getYaw(), p.getPitch());
        }
    }

    /** @return true, wenn an der Stelle ein Grab steht (Vanilla-Abbau dann abbrechen). */
    public boolean tryBreakGrave(ServerWorld world, BlockPos pos, ServerPlayerEntity rescuer) {
        PlayerRecord r = graveAt(world, pos);
        if (r == null) return false;
        if (!rescuer.isSpectator() && !rescuer.getUuidAsString().equals(r.uuid)) {
            revive(r, rescuer.getGameProfile().getName());
        }
        return true;
    }

    public void revive(PlayerRecord r, String by) {
        removeGrave(r);
        r.state = PlayerState.ALIVE;
        r.remainingTicks = 0;
        r.pendingRevive = true;
        ServerPlayerEntity p = server.getPlayerManager().getPlayer(UUID.fromString(r.uuid));
        if (p != null) applyRevive(p, r);
        store.save();
        Ui.broadcast(server, Text.literal("✦ " + r.name + " wurde von " + by + " wiederbelebt!")
                .formatted(Formatting.GREEN, Formatting.BOLD));
        Ui.soundAll(server, SoundEvents.ITEM_TOTEM_USE, 0.6f, 1.0f);
        world(r).spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, r.x + 0.5, r.y + 1.0, r.z + 0.5,
                60, 0.4, 0.8, 0.4, 0.2);
        store.log("WIEDERBELEBT " + r.name + " durch " + by);
    }

    private void applyRevive(ServerPlayerEntity p, PlayerRecord r) {
        ServerWorld w = world(r);
        BlockPos pos = pos(r);
        while (pos.getY() < w.getTopY() - 2 && (!w.getBlockState(pos).getCollisionShape(w, pos).isEmpty()
                || !w.getBlockState(pos.up()).getCollisionShape(w, pos.up()).isEmpty())) {
            pos = pos.up();
        }
        p.setCameraEntity(p);
        p.teleport(w, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, p.getYaw(), p.getPitch());
        GameMode mode = GameMode.byName(r.previousGameMode, GameMode.SURVIVAL);
        p.changeGameMode(mode);
        p.getAbilities().setFlySpeed(0.05f);
        p.sendAbilitiesUpdate();
        p.setHealth(p.getMaxHealth());
        p.fallDistance = 0;
        p.setVelocity(Vec3d.ZERO);
        // Kurzer Schutz, damit Lava oder Angreifer nicht sofort erneut töten.
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 200, 3));
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 200, 0));
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.WATER_BREATHING, 200, 0));
        r.pendingRevive = false;
        refreshTabName(p);
        Ui.title(p, Text.literal("WIEDERBELEBT").formatted(Formatting.GREEN, Formatting.BOLD),
                Text.literal("Du bist zurück im Spiel.").formatted(Formatting.GRAY));
    }

    private void eliminate(PlayerRecord r) {
        removeGrave(r);
        r.state = PlayerState.ELIMINATED;
        r.remainingTicks = 0;
        store.save();
        Ui.broadcast(server, Text.literal("✖ " + r.name + " ist endgültig tot.")
                .formatted(Formatting.DARK_RED, Formatting.BOLD));
        Ui.soundAll(server, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 0.8f);
        store.log("ENDGÜLTIG TOT " + r.name);
        ServerPlayerEntity p = server.getPlayerManager().getPlayer(UUID.fromString(r.uuid));
        if (p == null) return;
        refreshTabName(p);
        if (Cumulus.config().kickEliminated()) {
            p.networkHandler.disconnect(Text.literal("MINECRAFT CUMULUS\n\nDu bist endgültig tot.")
                    .formatted(Formatting.RED));
        } else {
            p.getAbilities().setFlySpeed(0.05f);
            p.sendAbilitiesUpdate();
        }
    }

    private void removeGrave(PlayerRecord r) {
        ServerWorld w = world(r);
        if (w.getBlockState(pos(r)).isOf(graveState(r).getBlock())) {
            w.setBlockState(pos(r), Blocks.AIR.getDefaultState());
        }
        visuals.remove(r.uuid);
    }

    public void onJoin(ServerPlayerEntity p) {
        PlayerRecord r = record(p.getUuid());
        if (r == null && records().size() < Cumulus.config().maxParticipants) {
            r = new PlayerRecord();
            r.uuid = p.getUuidAsString();
            store.data().players.put(r.uuid, r);
            store.log("TEILNEHMER " + p.getGameProfile().getName());
        }
        if (r == null) return;
        r.name = p.getGameProfile().getName();
        if (r.state == PlayerState.DOWNED) {
            enforce(p, r);
        } else if (r.state == PlayerState.ELIMINATED) {
            p.changeGameMode(GameMode.SPECTATOR); // KICK wird schon beim Login geprüft
        } else if (r.pendingRevive) {
            applyRevive(p, r);
        }
        refreshTabName(p);
        store.save();
    }

    public void onDisconnect(ServerPlayerEntity p) {
        visuals.forget(p);
        store.save();
    }

    /** Prüfung beim Login; null = darf beitreten. */
    public Text loginDenial(UUID id, boolean operator) {
        PlayerRecord r = record(id);
        if (r != null && r.state == PlayerState.ELIMINATED && Cumulus.config().kickEliminated()) {
            return Text.literal("Du bist in Minecraft Cumulus endgültig tot.").formatted(Formatting.RED);
        }
        if (r == null && !operator && records().size() >= Cumulus.config().maxParticipants) {
            return Text.literal("Minecraft Cumulus ist voll.").formatted(Formatting.RED);
        }
        return null;
    }

    private void refreshTabName(ServerPlayerEntity p) {
        server.getPlayerManager().sendToAll(
                new PlayerListS2CPacket(PlayerListS2CPacket.Action.UPDATE_DISPLAY_NAME, p));
    }
}
