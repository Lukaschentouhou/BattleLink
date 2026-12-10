package dev.battlelink.ui;

import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/** Exact last rendered camera transform, including bobbing, sprint FOV and damage tilt. */
public final class WorldProjection {
  private WorldProjection() {}

  public static final Matrix4f MATRIX = new Matrix4f();
  public static Vec3d origin = Vec3d.ZERO;
  public static long frameTime;

  public static void capture(Matrix4f view, Matrix4f projection, Vec3d camera) {
    MATRIX.set(projection).mul(view);
    origin = camera;
    frameTime = System.nanoTime();
  }
}
