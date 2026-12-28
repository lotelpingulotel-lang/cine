package de.cumulus.data;

public class PlayerRecord {
    public String uuid;
    public String name;
    public PlayerState state = PlayerState.ALIVE;
    public int remainingTicks;
    public int totalTicks;
    public int deaths;

    public String dimension;
    public int x, y, z;
    public String graveBlock;

    /** Spielmodus vor dem Tod. */
    public String previousGameMode = "survival";
    /** Wiederbelebt, während der Spieler offline war. */
    public boolean pendingRevive;
}
