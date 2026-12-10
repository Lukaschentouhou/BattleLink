package dev.battlelink.ui;

import dev.battlelink.BattleLinkClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

public final class WheelScreen extends Screen {
  private final BattleLinkClient mod;
  private static final String[] KINDS = {"NORMAL", "ENEMY", "ENEMY_FLAG", "ALLY_FLAG"};
  private static final String[] LABELS = {"普通标点", "敌人标点", "敌方旗帜", "友方旗帜"};
  private static final int[] COLORS = {0xFFFFD34E, 0xFFFF5555, 0xFFFF5555, 0xFF55FF77};

  public WheelScreen(BattleLinkClient mod) {
    super(Text.literal("战术轮盘"));
    this.mod = mod;
  }

  public String selection() {
    int i =
        selected(
            client.mouse.getScaledX(client.getWindow()),
            client.mouse.getScaledY(client.getWindow()));
    return i < 0 ? null : KINDS[i];
  }

  private int selected(double x, double y) {
    double dx = x - width / 2.0, dy = y - height / 2.0;
    if (dx * dx + dy * dy < 26 * 26) return -1;
    return Math.floorMod(
        (int) Math.floor((Math.atan2(dy, dx) + Math.PI / 2 + Math.PI / 4) / (Math.PI / 2)), 4);
  }

  @Override
  public boolean shouldPause() {
    return false;
  }

  @Override
  public void close() {
    mod.cancelWheel();
    super.close();
  }

  @Override
  public void renderBackground(DrawContext ctx, int mx, int my, float delta) {}

  @Override
  public void render(DrawContext ctx, int mx, int my, float delta) {
    int cx = width / 2, cy = height / 2, chosen = selected(mx, my), outer = 92, inner = 29;
    for (int y = -outer; y <= outer; y++) {
      int run = -outer, last = 0;
      for (int x = -outer; x <= outer + 1; x++) {
        int r = x * x + y * y, sector = selected(cx + x, cy + y);
        int color =
            r >= inner * inner && r < outer * outer
                ? (sector == chosen ? 0xD02C4254 : 0xB0131D28)
                : 0;
        if (color != last) {
          if (last != 0) ctx.fill(cx + run, cy + y, cx + x, cy + y + 1, last);
          run = x;
          last = color;
        }
      }
    }
    TacticalHud.ring(ctx, cx, cy, inner, 0xAA8294A8);
    TacticalHud.ring(ctx, cx, cy, outer, 0xAA8294A8);
    int[][] offsets = {{0, -63}, {62, 0}, {0, 63}, {-62, 0}};
    for (int i = 0; i < 4; i++) {
      int x = cx + offsets[i][0], y = cy + offsets[i][1];
      TacticalHud.icon(ctx, x, y - 8, i >= 2, COLORS[i], 5);
      ctx.drawCenteredTextWithShadow(
          textRenderer, LABELS[i], x, y + 4, chosen == i ? 0xFFFFFFFF : 0xFFABBACA);
    }
    ctx.drawCenteredTextWithShadow(
        textRenderer, "取消", cx, cy - 4, chosen < 0 ? 0xFFFFFFFF : 0xFF8C9CAE);
    ctx.drawCenteredTextWithShadow(textRenderer, "移动选择 · 松开中键发送", cx, cy + 108, 0xFFB6C6D6);
  }
}
