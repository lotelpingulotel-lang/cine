# Cinematic Camera (Fabric, Minecraft 1.20.1)

## JAR bauen (ohne lokale Installation)
1. Neues GitHub-Repo anlegen und den Inhalt dieses Ordners hochladen (inkl. `.github`).
2. Reiter **Actions** -> Workflow **Build** -> nach dem Lauf unter **Artifacts** `cinematic-camera-jar` laden.
3. Die `.jar` (ohne `-sources`) in den `mods`-Ordner legen. Fabric Loader + Fabric API (1.20.1) sind noetig.

Lokal: Java 17 + Gradle 8.5 installieren, dann `gradle build` -> `build/libs/cinematic-camera-1.0.0.jar`.

## Steuerung
- F8: Cinematic Camera an/aus (einzige Taste, die den Modus beendet)
- Pfeil links/rechts: horizontal um den Spieler schwenken; hoch/runter: Winkel vertikal
- Page Up/Down: Kamera hoeher/tiefer
- Mausrad: Abstand/Zoom
- F6: Auto-Orbit (langsames Kreisen), F7: Folgemodus (Kamera bleibt hinter der Laufrichtung)
- Numpad 1-6: 1 von oben, 2 seitlich, 3 von vorne, 4 von hinten, 5 schraeg von oben, 6 Reset
- Alle drei Tasten (F8/F6/F7) sind unter Steuerung neu belegbar.
