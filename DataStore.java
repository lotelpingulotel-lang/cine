package de.cumulus.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import de.cumulus.Cumulus;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Speichert in <welt>/cumulus/ mit atomarem Schreiben und Sicherungskopie. */
public class DataStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file, backup, temp, log;
    private CumulusData data;

    private DataStore(Path dir) {
        file = dir.resolve("data.json");
        backup = dir.resolve("data.json.bak");
        temp = dir.resolve("data.json.tmp");
        log = dir.resolve("events.log");
    }

    public static DataStore open(MinecraftServer server) {
        Path dir = server.getSavePath(WorldSavePath.ROOT).resolve("cumulus");
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new IllegalStateException("Kann " + dir + " nicht anlegen", e);
        }
        DataStore store = new DataStore(dir);
        store.data = read(store.file);
        if (store.data == null) store.data = read(store.backup);
        if (store.data == null) {
            // Niemals stillschweigend bei Null anfangen: tote Spieler wären wieder am Leben.
            if (Files.exists(store.file) || Files.exists(store.backup)) {
                throw new IllegalStateException("Cumulus-Daten beschädigt. Bitte prüfen: " + dir);
            }
            store.data = new CumulusData();
            store.save();
        }
        return store;
    }

    private static CumulusData read(Path path) {
        if (!Files.exists(path)) return null;
        try {
            CumulusData d = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), CumulusData.class);
            return d != null && d.players != null ? d : null;
        } catch (Exception e) {
            Cumulus.LOG.error("Kann {} nicht lesen", path, e);
            return null;
        }
    }

    public CumulusData data() { return data; }

    public void save() {
        try {
            try (FileChannel ch = FileChannel.open(temp, StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer buf = ByteBuffer.wrap(GSON.toJson(data).getBytes(StandardCharsets.UTF_8));
                while (buf.hasRemaining()) ch.write(buf);
                ch.force(true);
            }
            // Nur eine lesbare Datei darf zur Sicherung werden.
            if (read(file) != null) Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            Cumulus.LOG.error("Speichern fehlgeschlagen, neuer Versuch folgt", e);
        }
    }

    public void log(String message) {
        String line = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                + " [Tag " + data.day + "] " + message + System.lineSeparator();
        try {
            Files.writeString(log, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            Cumulus.LOG.error("Protokoll nicht schreibbar", e);
        }
    }
}
