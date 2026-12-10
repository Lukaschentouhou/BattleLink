package dev.battlelink.mixin;

import dev.battlelink.BattleLinkClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {
  @Inject(method = "isGlowing", at = @At("HEAD"), cancellable = true)
  private void battlelink$glow(CallbackInfoReturnable<Boolean> cir) {
    var mod = BattleLinkClient.INSTANCE;
    if (mod != null && mod.glow((Entity) (Object) this) != null) cir.setReturnValue(true);
  }

  @Inject(method = "getTeamColorValue", at = @At("HEAD"), cancellable = true)
  private void battlelink$color(CallbackInfoReturnable<Integer> cir) {
    var mod = BattleLinkClient.INSTANCE;
    if (mod != null) {
      var r = mod.glow((Entity) (Object) this);
      if (r != null) cir.setReturnValue(r.rgb);
    }
  }
}
