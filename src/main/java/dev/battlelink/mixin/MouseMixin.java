package dev.battlelink.mixin;

import dev.battlelink.BattleLinkClient;
import net.minecraft.client.Mouse;
import net.minecraft.client.input.MouseInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public abstract class MouseMixin {
  @Inject(method = "onMouseButton", at = @At("HEAD"), cancellable = true)
  private void battlelink$middle(long window, MouseInput input, int action, CallbackInfo ci) {
    var mod = BattleLinkClient.INSTANCE;
    if (input.button() == 2 && mod != null && mod.mouseButton(action)) ci.cancel();
  }
}
