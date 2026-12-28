package de.cumulus.game;

import de.cumulus.Cumulus;
import de.cumulus.data.CumulusData;
import de.cumulus.data.DataStore;
import de.cumulus.ui.Ui;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sound.SoundEvents;

/** Der Zähler läuft nur vorwärts, außer ein Admin setzt ihn. */
public class DayManager {
    private final MinecraftServer server;
    private final DataStore store;

    public DayManager(MinecraftServer server, DataStore store) {
        this.server = server;
        this.store = store;
    }

    public void tick() {
        CumulusData d = store.data();
        long vanillaDay = Math.floorDiv(server.getOverworld().getTimeOfDay(), 24000L);
        int length = Cumulus.config().dayLengthTicks;
        boolean next = false;
        if (length > 0) {
            if (++d.dayProgress >= length) next = true;
        } else if (d.lastVanillaDay >= 0 && vanillaDay > d.lastVanillaDay) {
            next = true; // natürlich oder durch Schlafen
        }
        d.lastVanillaDay = vanillaDay; // Zeitsprünge zurück zählen nicht
        if (next) set(d.day + 1, "automatisch");
    }

    public void set(int day, String by) {
        CumulusData d = store.data();
        d.day = day;
        d.dayProgress = 0;
        store.save();
        store.log("TAGESWECHSEL auf " + day + " (" + by + ")");
        Ui.announceDay(server, day);
        Ui.soundAll(server, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.5f, 1.0f);
    }

    public int day() {
        return store.data().day;
    }
}
