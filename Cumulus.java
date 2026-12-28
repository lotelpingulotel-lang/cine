package de.cumulus;

import de.cumulus.command.CumulusCommand;
import de.cumulus.data.DataStore;
import de.cumulus.game.DayManager;
import de.cumulus.game.DeathManager;
import de.cumulus.game.GraveVisuals;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.TypedActionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Cumulus implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("cumulus");

    private static CumulusConfig config = new CumulusConfig();
    private static DataStore store;
    private static DeathManager deaths;
    private static DayManager days;
    private static GraveVisuals visuals;

    public static CumulusConfig config() { return config; }
    public static DataStore store() { return store; }
    public static DeathManager deaths() { return deaths; }
    public static DayManager days() { return days; }

    /** Lädt die Konfiguration neu. Bei Fehlern bleibt die alte aktiv. */
    public static boolean reloadConfig() {
        try {
            config = CumulusConfig.load();
            return true;
        } catch (Exception e) {
            LOG.error("config/cumulus.json ist fehlerhaft", e);
            return false;
        }
    }

    @Override
    public void onInitialize() {
        reloadConfig();

        ServerLifecycleEvents.SERVER_STARTED.register(this::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (store != null) store.save();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            store = null;
            deaths = null;
            days = null;
            visuals = null;
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (store == null) return;
            days.tick();
            deaths.tick();
            visuals.tick();
            if (server.getTicks() % 100 == 0) store.save();
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (deaths != null) deaths.onJoin(handler.getPlayer());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (deaths != null) deaths.onDisconnect(handler.getPlayer());
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (visuals != null) visuals.onEntityLoad(entity);
        });

        // Grab abbauen = wiederbeleben. Der Vanilla-Abbau wird immer abgebrochen.
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (deaths == null || !(world instanceof ServerWorld sw) || !(player instanceof ServerPlayerEntity sp)) return true;
            if (deaths.isDowned(sp)) return false;
            return !deaths.tryBreakGrave(sw, pos, sp);
        });

        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (deaths != null && player instanceof ServerPlayerEntity sp
                    && (deaths.isDowned(sp) || deaths.graveAt((ServerWorld) world, hit.getBlockPos()) != null)) {
                return ActionResult.FAIL;
            }
            return ActionResult.PASS;
        });
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (deaths != null && player instanceof ServerPlayerEntity sp && deaths.isDowned(sp)) {
                return TypedActionResult.fail(player.getStackInHand(hand));
            }
            return TypedActionResult.pass(ItemStack.EMPTY);
        });
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
                deaths != null && player instanceof ServerPlayerEntity sp && deaths.isDowned(sp)
                        ? ActionResult.FAIL : ActionResult.PASS);

        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> CumulusCommand.register(dispatcher));
    }

    private void start(MinecraftServer server) {
        store = DataStore.open(server);
        visuals = new GraveVisuals(server);
        deaths = new DeathManager(server, store, visuals);
        days = new DayManager(server, store);
        visuals.bind(deaths);
        LOG.info("Minecraft Cumulus gestartet, Tag {}", store.data().day);
    }
}
