package de.cumulus.ui;

import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** Einheitliches Cumulus-Design. */
public final class Ui {
    private Ui() {}

    public static MutableText prefixed(Text message) {
        return Text.empty()
                .append(Text.literal("☁ CUMULUS ").formatted(Formatting.AQUA, Formatting.BOLD))
                .append(Text.literal("» ").formatted(Formatting.DARK_GRAY))
                .append(message);
    }

    public static void broadcast(MinecraftServer server, Text message) {
        server.getPlayerManager().broadcast(prefixed(message), false);
    }

    public static void title(ServerPlayerEntity p, Text title, Text subtitle) {
        p.networkHandler.sendPacket(new TitleFadeS2CPacket(15, 60, 20));
        p.networkHandler.sendPacket(new SubtitleS2CPacket(subtitle));
        p.networkHandler.sendPacket(new TitleS2CPacket(title));
    }

    public static String dayLabel(int day) {
        return String.format("TAG %02d", day);
    }

    public static void announceDay(MinecraftServer server, int day) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            title(p, Text.literal("MINECRAFT CUMULUS").formatted(Formatting.AQUA, Formatting.BOLD),
                    Text.literal("— " + dayLabel(day) + " —").formatted(Formatting.WHITE));
        }
        broadcast(server, Text.literal(dayLabel(day) + " beginnt.").formatted(Formatting.WHITE));
    }

    public static void soundAll(MinecraftServer server, SoundEvent sound, float volume, float pitch) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            p.playSound(sound, SoundCategory.MASTER, volume, pitch);
        }
    }

    public static String time(int ticks) {
        int s = (ticks + 19) / 20;
        return String.format("%d:%02d", s / 60, s % 60);
    }
}
