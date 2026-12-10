package dev.battlelink.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import dev.battlelink.ui.WorldProjection;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.memory.ObjectAllocator;
import org.joml.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {
  @Inject(method = "render", at = @At("HEAD"))
  private void battlelink$projection(
      ObjectAllocator allocator,
      RenderTickCounter ticks,
      boolean blockOutline,
      Camera camera,
      Matrix4f view,
      Matrix4f projection,
      Matrix4f cullingProjection,
      GpuBufferSlice fog,
      Vector4f fogColor,
      boolean sky,
      CallbackInfo ci) {
    WorldProjection.capture(view, projection, camera.getCameraPos());
  }
}
