package dev.battlelink.core;

public enum Relation {
  ALLY(0x55FF77),
  NEUTRAL(0xFFD34E),
  ENEMY(0xFF5555);
  public final int rgb;

  Relation(int rgb) {
    this.rgb = rgb;
  }

  public static Relation parse(String s) {
    try {
      return valueOf(s);
    } catch (Exception e) {
      return NEUTRAL;
    }
  }
}
