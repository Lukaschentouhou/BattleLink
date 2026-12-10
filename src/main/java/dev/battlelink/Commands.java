package dev.battlelink;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.*;

import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Locale;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;

public final class Commands {
  private Commands() {}

  public static void register(BattleLinkClient mod) {
    ClientCommandRegistrationCallback.EVENT.register(
        (dispatcher, access) -> {
          var root =
              literal("bl")
                  .executes(
                      ctx -> {
                        mod.chat(
                            "/bl ally|enemy|neutral|remove <ID或UUID>；/bl prefix"
                                + " <ally|enemy|neutral|remove> <前缀>；/bl"
                                + " on|off|reload|status|network|glow|hud|maps");
                        return 1;
                      });
          for (String mode : new String[] {"ally", "enemy", "neutral", "remove"}) {
            root.then(
                literal(mode)
                    .then(
                        argument("player", StringArgumentType.word())
                            .executes(
                                ctx -> {
                                  String key =
                                      StringArgumentType.getString(ctx, "player")
                                          .toLowerCase(Locale.ROOT);
                                  if (mode.equals("remove")) mod.config.players.remove(key);
                                  else
                                    mod.config.players.put(
                                        key,
                                        mode.equals("enemy")
                                            ? "ENEMY"
                                            : mode.equals("ally") ? "ALLY" : "NEUTRAL");
                                  mod.config.save();
                                  mod.chat("已更新玩家规则：" + key);
                                  return 1;
                                })));
          }
          var prefixes = literal("prefix");
          for (String mode : new String[] {"ally", "enemy", "neutral", "remove"})
            prefixes.then(
                literal(mode)
                    .then(
                        argument("prefix", StringArgumentType.greedyString())
                            .executes(
                                ctx -> {
                                  String key =
                                      StringArgumentType.getString(ctx, "prefix")
                                          .toLowerCase(Locale.ROOT);
                                  if (mode.equals("remove")) mod.config.prefixes.remove(key);
                                  else mod.config.prefixes.put(key, mode.toUpperCase(Locale.ROOT));
                                  mod.config.save();
                                  mod.chat("已更新前缀：" + key);
                                  return 1;
                                })));
          root.then(prefixes);
          root.then(
              literal("reload")
                  .executes(
                      ctx -> {
                        mod.reload();
                        mod.chat("已重新加载配置");
                        return 1;
                      }));
          root.then(
              literal("status")
                  .executes(
                      ctx -> {
                        mod.chat(
                            "网络："
                                + mod.relay.status
                                + "；服务器："
                                + mod.server()
                                + "；维度："
                                + mod.dimension()
                                + "；配置："
                                + Config.PATH);
                        return 1;
                      }));
          for (String action : new String[] {"on", "off", "network", "glow", "hud", "maps"})
            root.then(
                literal(action)
                    .executes(
                        ctx -> {
                          switch (action) {
                            case "on" -> mod.config.enabled = true;
                            case "off" -> {
                              mod.config.enabled = false;
                              mod.reset();
                            }
                            case "network" -> {
                              mod.config.networkEnabled = !mod.config.networkEnabled;
                              mod.reset();
                            }
                            case "glow" -> mod.config.glow = !mod.config.glow;
                            case "hud" -> mod.config.hud = !mod.config.hud;
                            case "maps" -> mod.config.xaero = !mod.config.xaero;
                          }
                          mod.config.save();
                          mod.chat("已更新开关：" + action);
                          return 1;
                        }));
          dispatcher.register(root);
        });
  }
}
