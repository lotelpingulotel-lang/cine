package de.cumulus.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import de.cumulus.Cumulus;
import de.cumulus.data.PlayerRecord;
import de.cumulus.data.PlayerState;
import de.cumulus.ui.Ui;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class CumulusCommand {
    private CumulusCommand() {}

    private static boolean admin(ServerCommandSource s) {
        return s.hasPermissionLevel(Cumulus.config().adminPermissionLevel);
    }

    private static void reply(ServerCommandSource s, String text, Formatting color) {
        s.sendFeedback(() -> Ui.prefixed(Text.literal(text).formatted(color)), false);
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(literal("cumulus")
                .executes(c -> info(c.getSource()))
                .then(literal("day").executes(c -> {
                    reply(c.getSource(), "Aktuell: " + Ui.dayLabel(Cumulus.days().day()), Formatting.WHITE);
                    return Cumulus.days().day();
                }))
                .then(literal("setday").requires(CumulusCommand::admin)
                        .then(argument("zahl", IntegerArgumentType.integer(1, 100000)).executes(c -> {
                            Cumulus.days().set(IntegerArgumentType.getInteger(c, "zahl"), c.getSource().getName());
                            return 1;
                        })))
                .then(literal("revive").requires(CumulusCommand::admin)
                        .then(argument("spieler", StringArgumentType.word())
                                .suggests((c, b) -> CommandSource.suggestMatching(
                                        Cumulus.deaths().records().stream()
                                                .filter(r -> r.state != PlayerState.ALIVE)
                                                .map(r -> r.name), b))
                                .executes(c -> revive(c.getSource(), StringArgumentType.getString(c, "spieler")))))
                .then(literal("status").requires(CumulusCommand::admin).executes(c -> status(c.getSource())))
                .then(literal("reload").requires(CumulusCommand::admin).executes(c -> {
                    boolean ok = Cumulus.reloadConfig();
                    reply(c.getSource(), ok ? "Konfiguration neu geladen." : "Fehler in cumulus.json, alte Werte bleiben aktiv.",
                            ok ? Formatting.GREEN : Formatting.RED);
                    return ok ? 1 : 0;
                })));
    }

    private static int info(ServerCommandSource s) {
        long alive = Cumulus.deaths().records().stream().filter(r -> r.state == PlayerState.ALIVE).count();
        reply(s, "MINECRAFT CUMULUS · " + Ui.dayLabel(Cumulus.days().day()), Formatting.AQUA);
        reply(s, "Am Leben: " + alive + " von " + Cumulus.deaths().records().size() + " Teilnehmern", Formatting.WHITE);
        reply(s, "/cumulus day" + (admin(s) ? " | setday | revive | status | reload" : ""), Formatting.GRAY);
        return 1;
    }

    private static int status(ServerCommandSource s) {
        if (Cumulus.deaths().records().isEmpty()) reply(s, "Noch keine Teilnehmer.", Formatting.GRAY);
        for (PlayerRecord r : Cumulus.deaths().records()) {
            String online = s.getServer().getPlayerManager().getPlayer(r.name) != null ? "online" : "offline";
            String state = switch (r.state) {
                case ALIVE -> "lebt";
                case DOWNED -> "wartet (" + Ui.time(r.remainingTicks) + ")";
                case ELIMINATED -> "endgültig tot";
            };
            reply(s, r.name + ": " + state + " · " + online + " · Tode: " + r.deaths,
                    r.state == PlayerState.ALIVE ? Formatting.GREEN
                            : r.state == PlayerState.DOWNED ? Formatting.YELLOW : Formatting.RED);
        }
        return 1;
    }

    private static int revive(ServerCommandSource s, String name) {
        PlayerRecord r = Cumulus.deaths().findByName(name);
        if (r == null || r.state == PlayerState.ALIVE) {
            reply(s, name + " ist kein toter Teilnehmer.", Formatting.RED);
            return 0;
        }
        if (r.state == PlayerState.ELIMINATED && !Cumulus.config().allowAdminReviveEliminated) {
            reply(s, r.name + " ist endgültig tot. Wiederbelebung ist gesperrt.", Formatting.RED);
            return 0;
        }
        Cumulus.deaths().revive(r, s.getName());
        return 1;
    }
}
