package dev.battlelink.ui;

import dev.battlelink.*;
import dev.battlelink.core.Snapshot;
import java.util.*;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector4f;

public final class TacticalHud implements HudElement {
  private final BattleLinkClient mod;

  public TacticalHud(BattleLinkClient mod) {
    this.mod = mod;
  }

  public static double[] project(MinecraftClient c, Vec3d pos) {
    if (c.player == null || System.nanoTime() - WorldProjection.frameTime > 1000000000L)
      return null;
    Vec3d v = pos.subtract(WorldProjection.origin);
    Vector4f p = new Vector4f((float) v.x, (float) v.y, (float) v.z, 1).mul(WorldProjection.MATRIX);
    if (p.w <= 0) return null;
    double x = p.x / p.w, y = p.y / p.w;
    if (Math.abs(x) > 1.1 || Math.abs(y) > 1.1) return null;
    return new double[] {
      (x + 1) * c.getWindow().getScaledWidth() / 2.0,
      (1 - y) * c.getWindow().getScaledHeight() / 2.0
    };
  }

  @Override
  public void render(DrawContext ctx, RenderTickCounter ticks) {
    MinecraftClient c = MinecraftClient.getInstance();
    if (c.player == null
        || !mod.config.enabled
        || c.options.hudHidden
        || (c.currentScreen != null && !(c.currentScreen instanceof WheelScreen))) return;
    long now = BattleLinkClient.now();
    if (mod.config.hud) {
      int x, y = Math.max(0, mod.config.hudY);
      String lead = "击杀王  " + mod.snapshot.leader;
      int w = Math.max(174, c.textRenderer.getWidth(lead) + 16);
      x = mod.config.hudX < 0 ? (c.getWindow().getScaledWidth() - w) / 2 : mod.config.hudX;
      x = Math.clamp(x, 0, Math.max(0, c.getWindow().getScaledWidth() - w));
      ctx.fill(x, y, x + w, y + 48, 0xA0121C27);
      ctx.fill(x, y, x + 2, y + 48, mod.relay.ready() ? 0xFF55DDAA : 0xFFFFBB55);
      ctx.drawTextWithShadow(
          c.textRenderer, "战术网络 · " + mod.relay.status, x + 8, y + 5, 0xFFCBD8E6);
      ctx.drawTextWithShadow(c.textRenderer, "友方 " + mod.allies(), x + 8, y + 18, 0xFF55FF77);
      ctx.drawTextWithShadow(c.textRenderer, "感应敌方 " + mod.enemies(), x + 84, y + 18, 0xFFFF6666);
      ctx.drawTextWithShadow(c.textRenderer, lead, x + 8, y + 33, 0xFFF1D68A);
    }
    List<Snapshot.Marker> markers = mod.markers();
    Vec3d camera = c.gameRenderer.getCamera().getCameraPos();
    markers.sort(Comparator.comparingDouble(p -> camera.squaredDistanceTo(p.x(), p.y(), p.z())));
    int shown = 0;
    Set<Long> cells = new HashSet<>();
    var aimed = mod.aimedMarker();
    for (var p : markers) {
      boolean focus = aimed != null && aimed.id().equals(p.id());
      double[] screen = project(c, new Vec3d(p.x(), p.y() + 0.12, p.z()));
      if (screen == null) continue;
      int x = (int) screen[0], y = (int) screen[1];
      long cell = ((long) (x / 20) << 32) | (y / 20 & 0xffffffffL);
      if (!focus && (!cells.add(cell) || shown >= mod.config.maxHudMarkers)) continue;
      shown++;
      int rgb = p.rgb(), color = (focus ? 0xFF000000 : 0xC0000000) | rgb;
      int size = (int) ((focus ? 7 : 5) * mod.config.markerScale);
      icon(ctx, x, y, p.flag(), color, size);
      long elapsed = now - p.pulse();
      if (p.pulse() > 0 && elapsed >= 0 && elapsed < 1000) {
        int radius = 8 + (int) (elapsed * 0.025);
        int alpha = (int) (200 * (1 - elapsed / 1000.0));
        ring(ctx, x, y, radius, (alpha << 24) | rgb);
      }
      if (focus) {
        String text =
            p.name()
                + " · "
                + Math.round(camera.distanceTo(new Vec3d(p.x(), p.y(), p.z())))
                + "m · "
                + Math.max(0, (p.expires() - now + 999) / 1000)
                + "s";
        int tx =
            Math.clamp(
                x + 12,
                2,
                Math.max(2, c.getWindow().getScaledWidth() - c.textRenderer.getWidth(text) - 4));
        ctx.drawTextWithShadow(c.textRenderer, text, tx, y - 9, 0xFFFFFFFF);
        ctx.drawTextWithShadow(
            c.textRenderer, p.owner().equals(mod.self()) ? "中键取消" : "中键响应", tx, y + 3, 0xFFB6C6D6);
      }
    }
  }

  public static void icon(DrawContext c, int x, int y, boolean flag, int color, int size) {
    if (flag) {
      c.fill(x - size / 2, y - size, x - size / 2 + 1, y + size + 2, color);
      c.fill(x - size / 2 + 1, y - size, x + size, y - 1, color);
    } else {
      for (int i = 0; i < size; i++) {
        c.fill(x - i, y - size + i, x - i + 1, y - size + i + 1, color);
        c.fill(x + i, y - size + i, x + i + 1, y - size + i + 1, color);
        c.fill(x - i, y + size - i, x - i + 1, y + size - i + 1, color);
        c.fill(x + i, y + size - i, x + i + 1, y + size - i + 1, color);
      }
      c.fill(x - 1, y - 1, x + 2, y + 2, color);
    }
  }

  public static void ring(DrawContext c, int cx, int cy, int r, int color) {
    int steps = Math.max(24, r * 5);
    for (int i = 0; i < steps; i++) {
      double a = i * Math.PI * 2 / steps;
      int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
      c.fill(x, y, x + 1, y + 1, color);
    }
  }
}
