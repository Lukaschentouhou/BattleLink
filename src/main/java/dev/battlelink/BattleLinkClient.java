package dev.battlelink;

import com.google.gson.*;
import dev.battlelink.core.*;
import dev.battlelink.ui.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.*;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;
import org.slf4j.*;

public final class BattleLinkClient implements ClientModInitializer {
  public static final Logger LOG = LoggerFactory.getLogger("BattleLink");
  public static BattleLinkClient INSTANCE;
  public Config config;
  public final RelayClient relay = new RelayClient();
  public Snapshot snapshot = Snapshot.empty();
  private final Map<String, Relation> localRelations = new HashMap<>();
  public List<Snapshot.Contact> contacts = List.of();
  private final XaeroBridge maps = new XaeroBridge();
  private String context = "";
  private int ticks;
  private long pressedAt;
  private Target pressedTarget;
  private Snapshot.Marker localMarker;
  private List<java.util.regex.Pattern> killPatterns = List.of();

  public record Target(Vec3d pos, PlayerEntity player) {}

  public static long now() {
    return System.nanoTime() / 1000000;
  }

  @Override
  public void onInitializeClient() {
    INSTANCE = this;
    config = Config.load();
    compilePatterns();
    Commands.register(this);
    ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> reset());
    ClientReceiveMessageEvents.GAME.register(
        (text, overlay) -> {
          if (!overlay) deathMessage(text);
        });
    HudElementRegistry.attachElementBefore(
        VanillaHudElements.CHAT, Identifier.of("battlelink", "tactics"), new TacticalHud(this));
  }

  public void reload() {
    config = Config.load();
    compilePatterns();
    reset();
  }

  private void compilePatterns() {
    List<java.util.regex.Pattern> out = new ArrayList<>();
    for (String regex : config.killPatterns) {
      if (out.size() >= 8) break;
      try {
        if (regex.length() > 512) continue;
        out.add(java.util.regex.Pattern.compile(regex));
      } catch (Exception e) {
        LOG.warn("Invalid kill pattern: {}", e.getMessage());
      }
    }
    killPatterns = List.copyOf(out);
  }

  public void reset() {
    relay.disconnect();
    snapshot = Snapshot.empty();
    contacts = List.of();
    localRelations.clear();
    localMarker = null;
    pressedAt = 0;
    pressedTarget = null;
    context = "";
    maps.clear();
  }

  public String dimension() {
    MinecraftClient c = MinecraftClient.getInstance();
    return c.world == null ? "" : c.world.getRegistryKey().getValue().toString();
  }

  public String server() {
    MinecraftClient c = MinecraftClient.getInstance();
    return c.getCurrentServerEntry() == null
        ? "singleplayer"
        : c.getCurrentServerEntry().address.toLowerCase(Locale.ROOT);
  }

  public String self() {
    MinecraftClient c = MinecraftClient.getInstance();
    return c.player == null ? "" : c.player.getUuidAsString();
  }

  private void tick(MinecraftClient c) {
    if (c.world == null || c.player == null || !config.enabled) {
      if (!context.isEmpty()) reset();
      return;
    }
    String key = server() + "|" + dimension() + "|" + self();
    if (!key.equals(context)) {
      reset();
      context = key;
    }
    long time = now();
    if (config.networkEnabled && !config.token.isBlank())
      relay.connect(config, self(), c.player.getName().getString(), server());
    String raw = relay.state.getAndSet(null);
    if (raw != null) {
      try {
        snapshot = Snapshot.parse(raw, time);
        localMarker = null;
      } catch (Exception e) {
        LOG.warn("Rejected relay snapshot", e);
      }
    }
    if (!relay.ready() || time - snapshot.received > 3500) snapshot = Snapshot.empty();
    String notice;
    while ((notice = relay.notices.poll()) != null) chat(notice);
    if (localMarker != null && localMarker.expires() <= time) localMarker = null;
    if (pressedAt != 0) {
      if (!c.isWindowFocused()
          || (c.currentScreen != null && !(c.currentScreen instanceof WheelScreen))) {
        pressedAt = 0;
        pressedTarget = null;
      } else if (c.currentScreen == null && time - pressedAt >= config.holdMillis)
        c.setScreen(new WheelScreen(this));
    }
    if (++ticks % 5 == 0) scan(c);
    if (ticks % 10 == 0) {
      if (relay.ready()) observe(c);
      if (config.xaero) maps.update(contacts, markers());
      else maps.clear();
    }
  }

  private void scan(MinecraftClient c) {
    Map<String, Snapshot.Contact> merged = new LinkedHashMap<>();
    for (Snapshot.Contact p : snapshot.contacts) {
      Relation r =
          Relations.classify(
              p.uuid(),
              p.name(),
              p.name(),
              config.players,
              config.prefixes,
              snapshot.members,
              p.relation());
      merged.put(p.uuid(), new Snapshot.Contact(p.uuid(), p.name(), p.x(), p.y(), p.z(), r));
    }
    localRelations.clear();
    double range = range(c);
    int count = 0;
    for (PlayerEntity p : c.world.getPlayers()) {
      if (p == c.player
          || !p.isAlive()
          || p.isSpectator()
          || p.squaredDistanceTo(c.player) > range * range) continue;
      if (++count > 250) break;
      String id = p.getUuidAsString(),
          name = p.getName().getString(),
          display = p.getDisplayName().getString();
      if (c.getNetworkHandler() != null) {
        var entry = c.getNetworkHandler().getPlayerListEntry(p.getUuid());
        if (entry != null && entry.getDisplayName() != null)
          display = entry.getDisplayName().getString();
      }
      Relation r =
          Relations.classify(id, name, display, config.players, config.prefixes, snapshot.members);
      localRelations.put(id, r);
      merged.put(id, new Snapshot.Contact(id, name, p.getX(), p.getY(), p.getZ(), r));
    }
    contacts = List.copyOf(merged.values());
  }

  private void observe(MinecraftClient c) {
    JsonObject o = message("observe");
    o.addProperty("dim", dimension());
    JsonObject pos = new JsonObject();
    pos.addProperty("x", c.player.getX());
    pos.addProperty("y", c.player.getY());
    pos.addProperty("z", c.player.getZ());
    o.add("position", pos);
    JsonArray list = new JsonArray();
    for (PlayerEntity p : c.world.getPlayers()) {
      Relation r = localRelations.get(p.getUuidAsString());
      if (r == null) continue;
      JsonObject v = new JsonObject();
      v.addProperty("uuid", p.getUuidAsString());
      v.addProperty("name", p.getName().getString());
      v.addProperty("x", Math.round(p.getX() * 4) / 4.0);
      v.addProperty("y", Math.round(p.getY() * 4) / 4.0);
      v.addProperty("z", Math.round(p.getZ() * 4) / 4.0);
      v.addProperty("relation", r.name());
      list.add(v);
      if (list.size() == 250) break;
    }
    o.add("contacts", list);
    relay.send(o);
  }

  public static JsonObject message(String type) {
    JsonObject o = new JsonObject();
    o.addProperty("type", type);
    return o;
  }

  public Relation glow(Entity e) {
    if (!config.enabled
        || !config.glow
        || !(e instanceof PlayerEntity)
        || !e.getEntityWorld().isClient()) return null;
    return localRelations.get(e.getUuidAsString());
  }

  public Relation relation(PlayerEntity p) {
    return localRelations.getOrDefault(p.getUuidAsString(), Relation.NEUTRAL);
  }

  public double range(MinecraftClient c) {
    return Math.min(512, c.options.getViewDistance().getValue() * 16.0);
  }

  public List<Snapshot.Marker> markers() {
    long time = now();
    List<Snapshot.Marker> result = new ArrayList<>();
    for (var p : snapshot.markers) if (p.expires() > time) result.add(p);
    if (localMarker != null && localMarker.expires() > time) result.add(localMarker);
    return result;
  }

  public int allies() {
    return (int)
        contacts.stream()
            .filter(p -> p.relation() == Relation.ALLY && !p.uuid().equals(self()))
            .count();
  }

  public int enemies() {
    return (int)
        contacts.stream()
            .filter(p -> p.relation() == Relation.ENEMY && !p.uuid().equals(self()))
            .count();
  }

  public boolean mouseButton(int action) {
    MinecraftClient c = MinecraftClient.getInstance();
    if (!config.enabled || c.player == null) return false;
    if (action == 1 && c.currentScreen == null) {
      pressedAt = now();
      pressedTarget = target();
      return true;
    }
    if (action == 0 && pressedAt != 0) {
      boolean wheel = c.currentScreen instanceof WheelScreen;
      pressedAt = 0;
      if (wheel) {
        WheelScreen screen = (WheelScreen) c.currentScreen;
        String kind = screen.selection();
        c.setScreen(null);
        if (kind != null) ping(kind, pressedTarget);
      } else if (c.currentScreen == null) quick();
      pressedTarget = null;
      return true;
    }
    return false;
  }

  public void cancelWheel() {
    pressedAt = 0;
    pressedTarget = null;
  }

  public Target target() {
    MinecraftClient c = MinecraftClient.getInstance();
    if (c.world == null || c.player == null) return null;
    Vec3d start = c.gameRenderer.getCamera().getCameraPos(),
        dir =
            Vec3d.fromPolar(
                c.gameRenderer.getCamera().getPitch(), c.gameRenderer.getCamera().getYaw());
    double max = range(c);
    // Stop at the first unloaded chunk; never request or infer terrain beyond the client's world.
    for (double d = 0; d <= max; d += 4) {
      Vec3d p = start.add(dir.multiply(d));
      if (!c.world.isChunkLoaded(BlockPos.ofFloored(p))) {
        max = Math.max(0, d - 4);
        break;
      }
    }
    Vec3d end = start.add(dir.multiply(max));
    BlockHitResult block =
        c.world.raycast(
            new RaycastContext(
                start,
                end,
                RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.ANY,
                c.player));
    double distance =
        block.getType() == HitResult.Type.MISS
            ? max * max
            : start.squaredDistanceTo(block.getPos());
    PlayerEntity chosen = null;
    Vec3d point = block.getType() == HitResult.Type.MISS ? null : block.getPos();
    for (PlayerEntity p : c.world.getPlayers()) {
      if (p == c.player || !p.isAlive() || p.isSpectator()) continue;
      var hit = p.getBoundingBox().expand(0.15).raycast(start, end);
      if (hit.isPresent()) {
        double d = start.squaredDistanceTo(hit.get());
        if (d < distance) {
          distance = d;
          point = hit.get();
          chosen = p;
        }
      }
    }
    return point == null ? null : new Target(point, chosen);
  }

  public Snapshot.Marker aimedMarker() {
    MinecraftClient c = MinecraftClient.getInstance();
    Snapshot.Marker best = null;
    double score = 196;
    for (var p : markers()) {
      var xy = TacticalHud.project(c, new Vec3d(p.x(), p.y() + 0.12, p.z()));
      if (xy == null) continue;
      double d =
          Math.pow(xy[0] - c.getWindow().getScaledWidth() / 2.0, 2)
              + Math.pow(xy[1] - c.getWindow().getScaledHeight() / 2.0, 2);
      if (d < score) {
        score = d;
        best = p;
      }
    }
    return best;
  }

  private void quick() {
    var aimed = aimedMarker();
    Target target = pressedTarget;
    if (aimed == null && target != null && target.player() != null)
      for (var p : markers())
        if (p.owner().equals(target.player().getUuidAsString())) {
          aimed = p;
          break;
        }
    if (aimed != null) {
      if (aimed.owner().equals(self())) {
        if (localMarker != null && localMarker.id().equals(aimed.id())) localMarker = null;
        else sendId("cancel", aimed.id());
      } else sendId("ack", aimed.id());
      return;
    }
    ping(
        target != null && target.player() != null && relation(target.player()) == Relation.ENEMY
            ? "ENEMY"
            : "NORMAL",
        target);
  }

  private void sendId(String type, String id) {
    JsonObject o = message(type);
    o.addProperty("id", id);
    if (!relay.send(o)) chat("战术网络暂不可用，请重试");
  }

  private void ping(String kind, Target t) {
    if (t == null) {
      chat("请对准渲染范围内的地形或玩家");
      return;
    }
    MinecraftClient c = MinecraftClient.getInstance();
    Vec3d p = t.pos();
    if (c.world == null || !c.world.isChunkLoaded(BlockPos.ofFloored(p))) return;
    if (relay.ready()) {
      localMarker = null;
      JsonObject o = message("ping");
      o.addProperty("kind", kind);
      o.addProperty("x", p.x);
      o.addProperty("y", p.y);
      o.addProperty("z", p.z);
      if (!relay.send(o)) chat("发送繁忙，请重试");
    } else {
      localMarker =
          new Snapshot.Marker(
              UUID.randomUUID().toString(),
              self(),
              c.player.getName().getString(),
              kind,
              p.x,
              p.y,
              p.z,
              now() + 30000,
              0,
              0);
      chat("离线标点：仅自己可见");
    }
  }

  public void chat(String text) {
    MinecraftClient c = MinecraftClient.getInstance();
    if (c.player != null) c.inGameHud.getChatHud().addMessage(Text.literal("[BattleLink] " + text));
  }

  private void deathMessage(Text text) {
    if (!relay.ready() || !config.enabled) return;
    String victim = null, killer = null;
    if (text.getContent() instanceof TranslatableTextContent tc
        && tc.getKey().startsWith("death.attack.")) {
      Object[] args = tc.getArgs();
      if (args.length >= 2) {
        victim = playerId(args[0]);
        killer = playerId(args[1]);
      }
    }
    if (killer == null) {
      String plain = text.getString();
      if (plain.length() > 512) return;
      for (var pattern : killPatterns) {
        var m = pattern.matcher(plain);
        if (m.matches()) {
          try {
            victim = playerId(m.group("victim"));
            killer = playerId(m.group("killer"));
          } catch (IllegalArgumentException ignored) {
          }
          break;
        }
      }
    }
    if (killer != null
        && victim != null
        && (snapshot.members.contains(killer) || killer.equals(self()))) {
      JsonObject o = message("kill");
      o.addProperty("victim", victim);
      o.addProperty("killer", killer);
      relay.send(o);
    }
  }

  private String playerId(Object arg) {
    String name = arg instanceof Text t ? t.getString() : String.valueOf(arg);
    MinecraftClient c = MinecraftClient.getInstance();
    if (c.getNetworkHandler() == null) return null;
    for (var p : c.getNetworkHandler().getPlayerList())
      if (p.getProfile().name().equals(name)) return p.getProfile().id().toString();
    return null;
  }
}
