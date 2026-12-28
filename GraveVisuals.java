package de.cumulus.game;

import de.cumulus.data.PlayerRecord;
import de.cumulus.data.PlayerState;
import de.cumulus.ui.Ui;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtFloat;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.util.*;

/** Leuchtender Rahmen, schwebender Text und Bossbar. Wird nie als Spielstand benutzt. */
public class GraveVisuals {
    private static final String TAG = "cumulus_grave";

    private static class Visual {
        Entity glow, label;
        ServerBossBar bar;
    }

    private final MinecraftServer server;
    private DeathManager deaths;
    private final Map<String, Visual> visuals = new HashMap<>();
    private final Set<UUID> liveIds = new HashSet<>();
    private final List<Entity> stale = new ArrayList<>();

    public GraveVisuals(MinecraftServer server) {
        this.server = server;
    }

    public void bind(DeathManager deaths) {
        this.deaths = deaths;
    }

    /** Reste nach Neustart oder aus entladenen Chunks entfernen. */
    public void onEntityLoad(Entity e) {
        if (e.getCommandTags().contains(TAG) && !liveIds.contains(e.getUuid())) stale.add(e);
    }

    public void forget(ServerPlayerEntity p) {
        visuals.values().forEach(v -> v.bar.removePlayer(p));
    }

    public void remove(String uuid) {
        Visual v = visuals.remove(uuid);
        if (v == null) return;
        v.bar.clearPlayers();
        discard(v.glow);
        discard(v.label);
    }

    private void discard(Entity e) {
        if (e == null) return;
        liveIds.remove(e.getUuid());
        if (!e.isRemoved()) e.discard();
    }

    public void tick() {
        stale.forEach(Entity::discard);
        stale.clear();

        int t = server.getTicks();
        for (PlayerRecord r : deaths.records()) {
            if (r.state != PlayerState.DOWNED) continue;
            Visual v = visuals.computeIfAbsent(r.uuid, k -> {
                Visual n = new Visual();
                n.bar = new ServerBossBar(Text.empty(), BossBar.Color.RED, BossBar.Style.NOTCHED_10);
                return n;
            });
            ServerWorld w = deaths.world(r);
            BlockPos pos = DeathManager.pos(r);
            boolean urgent = r.remainingTicks <= 600;

            if (w.shouldTickEntity(pos)) {
                if (v.glow == null || v.glow.isRemoved()) {
                    discard(v.glow);
                    v.glow = spawn(w, glowNbt(r), pos.getX(), pos.getY(), pos.getZ());
                }
                if (v.label == null || v.label.isRemoved()) {
                    discard(v.label);
                    v.label = spawn(w, labelNbt(r), pos.getX() + 0.5, pos.getY() + 1.6, pos.getZ() + 0.5);
                } else if (t % 20 == 0) {
                    NbtCompound nbt = v.label.writeNbt(new NbtCompound());
                    nbt.putString("text", Text.Serializer.toJson(labelText(r)));
                    v.label.readNbt(nbt);
                }
            }

            if (t % 10 == 0) {
                v.bar.setName(Text.literal("☠ " + r.name + " · " + Ui.time(r.remainingTicks) + " · "
                        + r.x + " " + r.y + " " + r.z).formatted(urgent ? Formatting.RED : Formatting.WHITE));
                v.bar.setPercent(Math.max(0f, Math.min(1f, r.remainingTicks / (float) r.totalTicks)));
                v.bar.setColor(urgent && t % 20 == 0 ? BossBar.Color.YELLOW : BossBar.Color.RED);
                server.getPlayerManager().getPlayerList().forEach(v.bar::addPlayer);
                w.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.getX() + 0.5, pos.getY() + 1.1,
                        pos.getZ() + 0.5, 3, 0.35, 0.1, 0.35, 0.01);
            }
            if (r.remainingTicks <= 200 && r.remainingTicks % 20 == 0) {
                w.playSound(null, pos, SoundEvents.BLOCK_NOTE_BLOCK_BASEDRUM.value(), SoundCategory.BLOCKS, 2f, 0.6f);
            }
        }
    }

    private Entity spawn(ServerWorld w, NbtCompound nbt, double x, double y, double z) {
        Entity e = EntityType.loadEntityWithPassengers(nbt, w, entity -> {
            entity.refreshPositionAndAngles(x, y, z, 0f, 0f);
            return entity;
        });
        if (e == null) return null;
        e.addCommandTag(TAG);
        liveIds.add(e.getUuid()); // vor dem Spawnen, sonst gilt sie als Altlast
        w.spawnEntity(e);
        return e;
    }

    private static NbtList floats(float... values) {
        NbtList list = new NbtList();
        for (float f : values) list.add(NbtFloat.of(f));
        return list;
    }

    private static NbtCompound glowNbt(PlayerRecord r) {
        NbtCompound nbt = new NbtCompound();
        nbt.putString("id", "minecraft:block_display");
        nbt.put("block_state", NbtHelper.fromBlockState(DeathManager.graveState(r)));
        NbtCompound tr = new NbtCompound();
        tr.put("translation", floats(-0.002f, -0.002f, -0.002f));
        tr.put("scale", floats(1.004f, 1.004f, 1.004f));
        tr.put("left_rotation", floats(0, 0, 0, 1));
        tr.put("right_rotation", floats(0, 0, 0, 1));
        nbt.put("transformation", tr);
        nbt.putBoolean("Glowing", true);
        nbt.putInt("glow_color_override", 0x55FFFF);
        return nbt;
    }

    private static Text labelText(PlayerRecord r) {
        return Text.empty()
                .append(Text.literal("☁ CUMULUS\n").formatted(Formatting.AQUA))
                .append(Text.literal("Grab von " + r.name + "\n").formatted(Formatting.WHITE, Formatting.BOLD))
                .append(Text.literal(((r.remainingTicks + 19) / 20) + " Sekunden")
                        .formatted(r.remainingTicks <= 600 ? Formatting.RED : Formatting.YELLOW));
    }

    private static NbtCompound labelNbt(PlayerRecord r) {
        NbtCompound nbt = new NbtCompound();
        nbt.putString("id", "minecraft:text_display");
        nbt.putString("text", Text.Serializer.toJson(labelText(r)));
        nbt.putString("billboard", "center");
        nbt.putBoolean("see_through", true);
        nbt.putInt("background", 0x90000000);
        return nbt;
    }
}
