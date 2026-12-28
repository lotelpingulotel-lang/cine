package de.cumulus;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class CumulusConfig {
    public int graveSeconds = 200;
    public int maxParticipants = 8;
    public int adminPermissionLevel = 2;
    /** 0 = folgt dem Minecraft-Tag (24000 Ticks), sonst eigene Länge in Ticks. */
    public int dayLengthTicks = 0;
    public boolean dropInventoryOnDeath = true;
    /** KICK = Zutritt gesperrt, SPECTATOR = darf nur zuschauen. */
    public String finalDeathMode = "KICK";
    public String graveBlock = "minecraft:lodestone";
    public boolean allowAdminReviveEliminated = false;

    public boolean kickEliminated() {
        return !"SPECTATOR".equalsIgnoreCase(finalDeathMode);
    }

    public static CumulusConfig load() throws IOException {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        Path path = FabricLoader.getInstance().getConfigDir().resolve("cumulus.json");
        CumulusConfig c = new CumulusConfig();
        if (Files.exists(path)) {
            c = gson.fromJson(Files.readString(path, StandardCharsets.UTF_8), CumulusConfig.class);
            if (c == null) throw new IOException("cumulus.json ist leer");
        }
        c.graveSeconds = Math.max(5, Math.min(c.graveSeconds, 86400));
        c.maxParticipants = Math.max(1, c.maxParticipants);
        c.adminPermissionLevel = Math.max(1, Math.min(c.adminPermissionLevel, 4));
        if (c.dayLengthTicks != 0) c.dayLengthTicks = Math.max(200, c.dayLengthTicks);
        if (c.finalDeathMode == null) c.finalDeathMode = "KICK";
        if (c.graveBlock == null) c.graveBlock = "minecraft:lodestone";
        Files.writeString(path, gson.toJson(c), StandardCharsets.UTF_8);
        return c;
    }
}
