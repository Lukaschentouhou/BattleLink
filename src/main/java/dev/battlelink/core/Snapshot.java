package dev.battlelink.core;

import com.google.gson.*;
import java.util.*;

public final class Snapshot {
  public record Contact(
      String uuid, String name, double x, double y, double z, Relation relation) {}

  public record Marker(
      String id,
      String owner,
      String name,
      String kind,
      double x,
      double y,
      double z,
      long expires,
      long pulse,
      int ackCount) {
    public int rgb() {
      return switch (kind) {
        case "ENEMY", "ENEMY_FLAG" -> Relation.ENEMY.rgb;
        case "ALLY_FLAG" -> Relation.ALLY.rgb;
        default -> Relation.NEUTRAL.rgb;
      };
    }

    public boolean flag() {
      return kind.endsWith("FLAG");
    }
  }

  public final List<Contact> contacts;
  public final List<Marker> markers;
  public final Set<String> members;
  public final String leader;
  public final long received;

  public Snapshot(List<Contact> c, List<Marker> p, Set<String> m, String l, long t) {
    contacts = List.copyOf(c);
    markers = List.copyOf(p);
    members = Set.copyOf(m);
    leader = l;
    received = t;
  }

  public static Snapshot empty() {
    return new Snapshot(List.of(), List.of(), Set.of(), "暂无", 0);
  }

  public static Snapshot parse(String text, long localNow) {
    JsonObject o = JsonParser.parseString(text).getAsJsonObject();
    long serverNow = o.get("now").getAsLong();
    List<Contact> contacts = new ArrayList<>();
    List<Marker> markers = new ArrayList<>();
    Set<String> members = new HashSet<>();
    for (JsonElement e : o.getAsJsonArray("contacts")) {
      if (contacts.size() >= 1000) break;
      JsonObject c = e.getAsJsonObject();
      contacts.add(
          new Contact(
              s(c, "uuid"),
              s(c, "name"),
              d(c, "x"),
              d(c, "y"),
              d(c, "z"),
              Relation.parse(s(c, "relation"))));
    }
    for (JsonElement e : o.getAsJsonArray("markers")) {
      if (markers.size() >= 250) break;
      JsonObject p = e.getAsJsonObject();
      long expires = localNow + Math.clamp(p.get("expires").getAsLong() - serverNow, 0, 120000);
      long pulse = p.get("pulse").getAsLong();
      markers.add(
          new Marker(
              s(p, "id"),
              s(p, "owner"),
              s(p, "name"),
              s(p, "kind"),
              d(p, "x"),
              d(p, "y"),
              d(p, "z"),
              expires,
              pulse == 0 ? 0 : localNow + Math.min(0, pulse - serverNow),
              p.get("ackCount").getAsInt()));
    }
    for (JsonElement e : o.getAsJsonArray("members")) {
      if (members.size() >= 250) break;
      members.add(s(e.getAsJsonObject(), "uuid"));
    }
    String leader = "暂无";
    if (o.has("leader") && !o.get("leader").isJsonNull()) {
      JsonObject l = o.getAsJsonObject("leader");
      leader = s(l, "name") + ": " + l.get("kills").getAsInt() + " kills";
    }
    return new Snapshot(contacts, markers, members, leader, localNow);
  }

  private static String s(JsonObject o, String k) {
    String s = o.get(k).getAsString();
    if (s.length() > 128) throw new IllegalArgumentException("oversized field");
    return s;
  }

  private static double d(JsonObject o, String k) {
    double n = o.get(k).getAsDouble();
    if (!Double.isFinite(n) || Math.abs(n) > 30000000)
      throw new IllegalArgumentException("invalid position");
    return n;
  }
}
