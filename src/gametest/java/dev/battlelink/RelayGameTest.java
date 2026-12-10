package dev.battlelink;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

final class RelayGameTest {
  static void run(ClientGameTestContext context) {
    Process fixture = null;
    try {
      Path root = Path.of(System.getProperty("user.dir")).toAbsolutePath();
      while (root != null && !Files.exists(root.resolve("relay/test/java-fixture.mjs")))
        root = root.getParent();
      if (root == null) throw new AssertionError("relay fixture not found");
      String[] identity =
          context.computeOnClient(
              c -> new String[] {c.player.getUuidAsString(), c.player.getName().getString()});
      fixture =
          new ProcessBuilder(
                  "node",
                  root.resolve("relay/test/java-fixture.mjs").toString(),
                  identity[0],
                  identity[1])
              .redirectError(ProcessBuilder.Redirect.INHERIT)
              .start();
      int port =
          Integer.parseInt(
              new BufferedReader(new InputStreamReader(fixture.getInputStream())).readLine());
      context.runOnClient(
          c -> {
            var m = BattleLinkClient.INSTANCE;
            m.reset();
            m.config.networkEnabled = true;
            m.config.relay = "ws://127.0.0.1:" + port;
            m.config.room = "integration";
            m.config.token = "battlelink-test-credential-for-local-tests";
            c.player.setPitch(45);
            c.player.setYaw(0);
          });
      context.waitFor(
          c ->
              BattleLinkClient.INSTANCE.relay.ready()
                  && BattleLinkClient.INSTANCE.snapshot.members.size() == 2,
          400);
      context.getInput().pressMouse(2);
      context.waitFor(
          c -> BattleLinkClient.INSTANCE.snapshot.markers.stream().anyMatch(p -> p.ackCount() == 1),
          400);
      context.runOnClient(
          c -> {
            var marker = BattleLinkClient.INSTANCE.snapshot.markers.getFirst();
            if (marker.expires() - BattleLinkClient.now() < 35000)
              throw new AssertionError("response did not extend lifetime");
          });
      context.takeScreenshot("battlelink-network-response");
      context.getInput().pressMouse(2);
      context.waitFor(c -> BattleLinkClient.INSTANCE.snapshot.markers.isEmpty(), 400);
    } catch (Exception e) {
      throw new AssertionError("relay end-to-end test failed", e);
    } finally {
      context.runOnClient(
          c -> {
            var m = BattleLinkClient.INSTANCE;
            m.config.networkEnabled = false;
            m.reset();
          });
      if (fixture != null) fixture.destroyForcibly();
    }
  }
}
