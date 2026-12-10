package dev.battlelink;

import com.mojang.authlib.GameProfile;
import dev.battlelink.ui.WheelScreen;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.network.OtherClientPlayerEntity;

public final class BattleLinkGameTest implements FabricClientGameTest {
  public void runTest(ClientGameTestContext context) {
    try (var world = context.worldBuilder().create()) {
      context.waitTicks(20);
      context.runOnClient(
          c -> {
            if (BattleLinkClient.INSTANCE == null)
              throw new AssertionError("entrypoint not initialized");
            var mod = BattleLinkClient.INSTANCE;
            mod.config.players.put("testenemy", "ENEMY");
            var enemy =
                new OtherClientPlayerEntity(
                    c.world,
                    new GameProfile(
                        UUID.fromString("00000000-0000-4000-8000-000000000099"), "TestEnemy"));
            enemy.setPosition(c.player.getX() + 2, c.player.getY(), c.player.getZ() + 4);
            enemy.setId(99999);
            c.world.addEntity(enemy);
          });
      context.waitTicks(10);
      context.runOnClient(
          c -> {
            var e = c.world.getEntityById(99999);
            if (!e.isGlowing()) throw new AssertionError("glow not active");
            if (e.getTeamColorValue() != 0xFF5555)
              throw new AssertionError("enemy color incorrect");
          });
      context.takeScreenshot("battlelink-hud");
      context.runOnClient(
          c -> {
            c.player.setPitch(45);
            c.player.setYaw(0);
          });
      context.waitTicks(3);
      context.getInput().pressMouse(2);
      context.runOnClient(
          c -> {
            if (BattleLinkClient.INSTANCE.markers().size() != 1)
              throw new AssertionError("quick middle click failed");
          });
      context.takeScreenshot("battlelink-ping");
      context.getInput().pressMouse(2);
      context.runOnClient(
          c -> {
            if (!BattleLinkClient.INSTANCE.markers().isEmpty())
              throw new AssertionError("own ping cancellation failed");
          });
      context.getInput().pressMouse(2);

      context.waitTicks(15);
      if (context.computeOnClient(
          c -> net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("xaeroworldmap"))) {
        context.getInput().pressKey(77);
        context.waitTicks(3);
        context.takeScreenshot("battlelink-world-map");
        context.setScreen(() -> null);
      }

      context.runOnClient(
          c -> {
            try {
              if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("xaerominimap")) {
                Object xs =
                    Class.forName("xaero.common.XaeroMinimapSession")
                        .getMethod("getCurrentSession")
                        .invoke(null);
                Object processor = xs.getClass().getMethod("getMinimapProcessor").invoke(xs);
                Object session = processor.getClass().getMethod("getSession").invoke(processor);
                Object manager = session.getClass().getMethod("getWorldManager").invoke(session);
                Object current = manager.getClass().getMethod("getCurrentWorld").invoke(manager);
                Object container = current.getClass().getMethod("getContainer").invoke(current);
                Object third =
                    container
                        .getClass()
                        .getMethod("getThirdPartyWaypointManager")
                        .invoke(container);
                Object points =
                    third
                        .getClass()
                        .getMethod("get", net.minecraft.util.Identifier.class)
                        .invoke(third, net.minecraft.util.Identifier.of("battlelink", "tactics"));
                int count = (Integer) points.getClass().getMethod("getCount").invoke(points);
                if (count < 2)
                  throw new AssertionError("Xaero expected contact and ping; got " + count);
                BattleLinkClient.INSTANCE.reset();
                if ((Integer) points.getClass().getMethod("getCount").invoke(points) != 0)
                  throw new AssertionError("Xaero cleanup failed");
              }
            } catch (ReflectiveOperationException e) {
              throw new AssertionError(e);
            }
          });
      context.waitTicks(3);
      context.runOnClient(c -> c.onWindowFocusChanged(true));
      context.getInput().holdMouse(2);
      context.waitForScreen(WheelScreen.class);

      context.waitTick();
      context.takeScreenshot("battlelink-wheel");
      context.getInput().releaseMouse(2);
      context.waitForScreen(null);
      if (Boolean.getBoolean("battlelink.testRelay")) RelayGameTest.run(context);
      context.runOnClient(
          c -> {
            c.setScreen(null);
            BattleLinkClient.INSTANCE.config.glow = false;
            var e = c.world.getEntityById(99999);
            if (e.isGlowing()) throw new AssertionError("glow not restored");
            BattleLinkClient.INSTANCE.config.glow = true;
          });
    }
  }
}
