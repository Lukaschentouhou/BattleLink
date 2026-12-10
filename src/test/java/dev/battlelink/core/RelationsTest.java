package dev.battlelink.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class RelationsTest {
  @Test
  void manualOverridesMembershipAndPrefix() {
    assertEquals(
        Relation.ENEMY,
        Relations.classify(
            "uuid",
            "Alice",
            "[A] Alice",
            Map.of("alice", "ENEMY"),
            Map.of("[A]", "ALLY"),
            Set.of("uuid")));
  }

  @Test
  void uuidOverridesName() {
    assertEquals(
        Relation.NEUTRAL,
        Relations.classify(
            "uuid",
            "Alice",
            "Alice",
            Map.of("uuid", "NEUTRAL", "alice", "ENEMY"),
            Map.of(),
            Set.of("uuid")));
  }

  @Test
  void longestPrefixWinsAndFormattingIsStripped() {
    assertEquals(
        Relation.ENEMY,
        Relations.classify(
            "u",
            "Alice",
            "§c[AB]Alice",
            Map.of(),
            Map.of("[A", "ALLY", "[AB]", "ENEMY"),
            Set.of()));
  }

  @Test
  void networkMembershipWinsOverPrefix() {
    assertEquals(
        Relation.ALLY,
        Relations.classify("u", "Alice", "Alice", Map.of(), Map.of("Alice", "ENEMY"), Set.of("u")));
  }

  @Test
  void unclassifiedNeutral() {
    assertEquals(
        Relation.NEUTRAL, Relations.classify("u", "Alice", "Alice", Map.of(), Map.of(), Set.of()));
  }

  @Test
  void namePrefixIsCaseInsensitive() {
    assertEquals(
        Relation.ALLY,
        Relations.classify(
            "u", "ABC_Alice", "[Rank] ABC_Alice", Map.of(), Map.of("abc_", "ALLY"), Set.of()));
  }

  @Test
  void explicitNeutralPrefixOverridesRemoteEnemy() {
    assertEquals(
        Relation.NEUTRAL,
        Relations.classify(
            "u",
            "ABC_Alice",
            "ABC_Alice",
            Map.of(),
            Map.of("abc_", "NEUTRAL"),
            Set.of(),
            Relation.ENEMY));
  }
}
