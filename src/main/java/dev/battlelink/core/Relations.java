package dev.battlelink.core;

import java.util.*;

public final class Relations {
  private Relations() {}

  public static Relation classify(
      String uuid,
      String name,
      String display,
      Map<String, String> overrides,
      Map<String, String> prefixes,
      Set<String> members) {
    return classify(uuid, name, display, overrides, prefixes, members, Relation.NEUTRAL);
  }

  public static Relation classify(
      String uuid,
      String name,
      String display,
      Map<String, String> overrides,
      Map<String, String> prefixes,
      Set<String> members,
      Relation fallback) {
    String explicit = overrides.get(uuid.toLowerCase(Locale.ROOT));
    if (explicit == null) explicit = overrides.get(name.toLowerCase(Locale.ROOT));
    if (explicit != null) return Relation.parse(explicit);
    if (members.contains(uuid)) return Relation.ALLY;
    String plain = display.replaceAll("§.", "").toLowerCase(Locale.ROOT),
        id = name.toLowerCase(Locale.ROOT);
    return prefixes.entrySet().stream()
        .filter(
            e ->
                !e.getKey().isEmpty()
                    && (plain.startsWith(e.getKey().toLowerCase(Locale.ROOT))
                        || id.startsWith(e.getKey().toLowerCase(Locale.ROOT))))
        .max(Comparator.comparingInt(e -> e.getKey().length()))
        .map(e -> Relation.parse(e.getValue()))
        .orElse(fallback);
  }
}
