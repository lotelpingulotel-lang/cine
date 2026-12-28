package de.cumulus.data;

import java.util.LinkedHashMap;
import java.util.Map;

public class CumulusData {
    public int version = 1;
    public int day = 1;
    public long lastVanillaDay = -1;
    public int dayProgress = 0;
    public Map<String, PlayerRecord> players = new LinkedHashMap<>();
}
