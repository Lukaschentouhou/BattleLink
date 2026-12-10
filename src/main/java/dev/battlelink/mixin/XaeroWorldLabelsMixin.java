package dev.battlelink.mixin;

import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep our dynamic contacts on Xaero maps without duplicating large in-world labels. */
@Pseudo
@Mixin(targets = "xaero.hud.minimap.waypoint.render.world.WaypointWorldRenderReader", remap = false)
public abstract class XaeroWorldLabelsMixin {
  private static java.lang.reflect.Method battlelink$origin;

  @Inject(
      method =
          "isHidden(Lxaero/common/minimap/waypoints/Waypoint;Lxaero/hud/minimap/waypoint/render/world/WaypointWorldRenderContext;)Z",
      at = @At("HEAD"),
      cancellable = true,
      require = 0,
      remap = false)
  private void battlelink$hideOwnLabels(
      @Coerce Object waypoint, @Coerce Object context, CallbackInfoReturnable<Boolean> cir) {
    try {
      if (battlelink$origin == null)
        battlelink$origin = waypoint.getClass().getMethod("getThirdPartyOrigin");
      if (Identifier.of("battlelink", "tactics").equals(battlelink$origin.invoke(waypoint)))
        cir.setReturnValue(true);
    } catch (ReflectiveOperationException ignored) {
    }
  }
}
