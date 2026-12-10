package dev.battlelink;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;

public final class Config {
  public boolean enabled = true, glow = true, hud = true, xaero = true, networkEnabled = false;
  public String relay = "ws://127.0.0.1:8765", room = "squad", token = "";
  public int holdMillis = 220, maxHudMarkers = 32, hudX = -1, hudY = 8;
  public double markerScale = 1.0;
  public Map<String, String> players = new LinkedHashMap<>(), prefixes = new LinkedHashMap<>();
  public List<String> killPatterns = new ArrayList<>();
  public static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
  public static final Path PATH =
      FabricLoader.getInstance().getConfigDir().resolve("battlelink.json");

  public static Config load() {
    try {
      Config c =
          Files.exists(PATH) ? JSON.fromJson(Files.readString(PATH), Config.class) : new Config();
      if (c == null) throw new IllegalArgumentException("empty config");
      c.validate();
      if (!Files.exists(PATH)) c.save();
      return c;
    } catch (Exception e) {
      BattleLinkClient.LOG.error(
          "Cannot read battlelink.json; using safe defaults without overwriting file", e);
      return new Config();
    }
  }

  public void validate() {
    if (players == null) players = new LinkedHashMap<>();
    if (prefixes == null) prefixes = new LinkedHashMap<>();
    if (killPatterns == null) killPatterns = new ArrayList<>();
    Map<String, String> normal = new LinkedHashMap<>();
    players.forEach(
        (k, v) -> {
          if (k != null && v != null) normal.put(k.toLowerCase(Locale.ROOT), v);
        });
    players = normal;
    prefixes
        .entrySet()
        .removeIf(e -> e.getKey() == null || e.getKey().isBlank() || e.getValue() == null);
    holdMillis = Math.clamp(holdMillis, 120, 800);
    maxHudMarkers = Math.clamp(maxHudMarkers, 1, 64);
    markerScale = Double.isFinite(markerScale) ? Math.clamp(markerScale, 0.5, 2) : 1;
    if (relay == null) relay = "";
    if (room == null) room = "";
    if (token == null) token = "";
  }

  public void save() {
    try {
      Files.createDirectories(PATH.getParent());
      Path tmp = PATH.resolveSibling("battlelink.json.tmp");
      Files.writeString(tmp, JSON.toJson(this));
      try {
        Files.move(tmp, PATH, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, PATH, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (Exception e) {
      throw new IllegalStateException("Cannot save BattleLink configuration", e);
    }
  }
}
