package com.physicalrailways;

import java.util.*;

public final class ConsistLayoutCheck {
  public static void main(String[] args) {
    var a = new UUID(0, 1); var b = new UUID(0, 2); var c = new UUID(0, 3); var d = new UUID(0, 4);
    if (!ConsistLayout.order(Set.of(a), Set.of()).equals(List.of(a))) throw new AssertionError("single");
    var ab = new ConsistLayout.Link(a, b); var bc = new ConsistLayout.Link(b, c);
    if (!ab.equals(new ConsistLayout.Link(b, a))) throw new AssertionError("undirected identity");
    if (!ConsistLayout.order(Set.of(c, a, b), Set.of(bc, ab)).equals(List.of(a, b, c)))
      throw new AssertionError("deterministic chain");
    if (ConsistLayout.order(Set.of(a, b, c), Set.of(ab)) != null) throw new AssertionError("disconnected");
    if (ConsistLayout.order(Set.of(a, b, c), Set.of(ab, bc, new ConsistLayout.Link(c, a))) != null)
      throw new AssertionError("cycle");
    if (ConsistLayout.order(Set.of(a,b,c,d), Set.of(ab,bc,new ConsistLayout.Link(b,d))) != null)
      throw new AssertionError("branch");
    if (ConsistLayout.order(Set.of(a), Set.of(ab)) != null) throw new AssertionError("missing body");
    System.out.println("ConsistLayoutCheck: deterministic chains, split, cycles and branches passed");
  }
}
