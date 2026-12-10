package dev.battlelink;

import dev.battlelink.core.*;
import java.lang.reflect.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Identifier;

/**
 * Optional integration with Xaero Minimap 26.6.x third-party waypoint API. No saved user sets are
 * modified.
 */
public final class XaeroBridge {
  private Object points;
  private boolean failed;
  private final Map<String, Object> owned = new HashMap<>();
  private final Map<String, Method> methods = new HashMap<>();
  private Constructor<?> constructor;

  private Object call(Object object, String name, Object... args)
      throws ReflectiveOperationException {
    String key = object.getClass().getName() + "#" + name + "/" + args.length;
    Method method = methods.get(key);
    if (method == null) {
      method =
          Arrays.stream(object.getClass().getMethods())
              .filter(m -> m.getName().equals(name) && m.getParameterCount() == args.length)
              .findFirst()
              .orElseThrow(NoSuchMethodException::new);
      methods.put(key, method);
    }
    return method.invoke(object, args);
  }

  public void clear() {
    if (points != null)
      try {
        call(points, "clear");
      } catch (Exception ignored) {
      }
    points = null;
    owned.clear();
  }

  public void update(List<Snapshot.Contact> contacts, List<Snapshot.Marker> markers) {
    if (failed || !FabricLoader.getInstance().isModLoaded("xaerominimap")) return;
    try {
      Object session =
          Class.forName("xaero.common.XaeroMinimapSession")
              .getMethod("getCurrentSession")
              .invoke(null);
      if (session == null) {
        clear();
        return;
      }
      Object processor = call(session, "getMinimapProcessor");
      Object ms = call(processor, "getSession");
      Object world = call(call(ms, "getWorldManager"), "getCurrentWorld");
      if (world == null) {
        clear();
        return;
      }
      Object manager = call(call(world, "getContainer"), "getThirdPartyWaypointManager");
      Object next = call(manager, "get", Identifier.of("battlelink", "tactics"));
      if (next != points) {
        clear();
        points = next;
      }
      Set<String> live = new HashSet<>();
      for (var p : contacts) {
        if (p.uuid().equals(BattleLinkClient.INSTANCE.self())) continue;
        String key = "player:" + p.uuid();
        live.add(key);
        put(
            key,
            p.name(),
            "•",
            p.x(),
            p.y(),
            p.z(),
            p.relation() == Relation.ALLY ? 10 : p.relation() == Relation.ENEMY ? 12 : 14);
      }
      for (var p : markers) {
        String key = "ping:" + p.id();
        live.add(key);
        put(
            key,
            p.name() + " · " + p.kind(),
            p.flag() ? "F" : "!",
            p.x(),
            p.y(),
            p.z(),
            p.kind().equals("ALLY_FLAG") ? 10 : p.kind().contains("ENEMY") ? 12 : 14);
      }
      for (String key : new ArrayList<>(owned.keySet()))
        if (!live.contains(key)) {
          call(points, "remove", key);
          owned.remove(key);
        }
    } catch (ReflectiveOperationException | LinkageError e) {
      clear();
      failed = true;
      BattleLinkClient.LOG.warn("Xaero integration disabled: unsupported API", e);
      BattleLinkClient.INSTANCE.chat("Xaero 接口不兼容，地图同步已停用；其他功能继续工作");
    }
  }

  private void put(String id, String name, String symbol, double x, double y, double z, int color)
      throws ReflectiveOperationException {
    Object waypoint = owned.get(id);
    if (waypoint == null) {
      if (constructor == null)
        constructor =
            Class.forName("xaero.common.minimap.waypoints.Waypoint")
                .getConstructor(
                    int.class, int.class, int.class, String.class, String.class, int.class);
      waypoint =
          constructor.newInstance(
              (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z), name, symbol, color);
      call(waypoint, "setTemporary", true);
      call(points, "add", id, waypoint);
      owned.put(id, waypoint);
    } else {
      call(waypoint, "setX", (int) Math.floor(x));
      call(waypoint, "setY", (int) Math.floor(y));
      call(waypoint, "setZ", (int) Math.floor(z));
      call(waypoint, "setColor", color);
      call(waypoint, "setName", name);
    }
  }
}
