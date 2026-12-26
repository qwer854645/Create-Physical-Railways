package com.physicalrailways;

import java.util.*;

public final class EndpointIndexCheck {
  public static void main(String[] args) {
    var index = new EndpointIndex<Integer, Integer>();
    var endpoints = new ArrayList<Integer>();
    for (int i = 0; i < 1000; i++) endpoints.add(i);
    int[] visits = {0};
    index.prepare(endpoints, e -> { visits[0]++; return e / 10; });
    if (visits[0] != 1000 || index.forBody(4).size() != 10)
      throw new AssertionError("one initial scan and body-local lookup");
    index.prepare(endpoints, e -> { throw new AssertionError("unchanged phase rescanned"); });
    if (!index.forBody(101).isEmpty()) throw new AssertionError("unknown body");
    index.invalidate();
    endpoints.remove(Integer.valueOf(40));
    index.prepare(endpoints, e -> e == 41 ? null : e / 10);
    if (index.forBody(4).size() != 8) throw new AssertionError("unload and unreadable owner");
    index.invalidate();
    index.prepare(endpoints, e -> e == 42 ? 50 : e / 10);
    if (index.forBody(4).contains(42) || !index.forBody(50).contains(42))
      throw new AssertionError("moved endpoint must change owner");
    index.invalidate();
    try {
      index.prepare(endpoints, e -> { throw new IllegalStateException("unavailable"); });
      throw new AssertionError("lookup failure swallowed");
    } catch (IllegalStateException expected) {
      index.prepare(endpoints, e -> e / 10);
    }
    if (index.forBody(4).size() != 9) throw new AssertionError("failed build retried");
    System.out.println("EndpointIndexCheck: phase reuse, local lookup, unload, move and failed-build recovery passed");
  }
}
