package com.physicalrailways;

import java.util.*;

/** Structural order only. No positions, bounds, velocities or track samples are cached. */
final class ConsistLayout {
  record Link(UUID a, UUID b) {
    Link {
      if (a.compareTo(b) > 0) {
        var swap = a;
        a = b;
        b = swap;
      }
    }
  }

  static List<UUID> order(Set<UUID> members, Set<Link> links) {
    var adjacency = new TreeMap<UUID, Set<UUID>>();
    for (var member : members) adjacency.put(member, new TreeSet<>());
    for (var link : links) {
      if (!members.contains(link.a) || !members.contains(link.b) || link.a.equals(link.b)) return null;
      adjacency.get(link.a).add(link.b);
      adjacency.get(link.b).add(link.a);
    }
    if (adjacency.values().stream().anyMatch(s -> s.size() > 2)) return null;
    var current = adjacency.keySet().stream().filter(k -> adjacency.get(k).size() <= 1)
        .findFirst().orElse(null);
    if (current == null) return null;
    var order = new ArrayList<UUID>();
    var seen = new HashSet<UUID>();
    UUID previous = null;
    while (current != null) {
      if (!seen.add(current)) return null;
      order.add(current);
      var back = previous;
      var next = adjacency.get(current).stream().filter(k -> !k.equals(back)).findFirst().orElse(null);
      previous = current;
      current = next;
    }
    return order.size() == members.size() ? List.copyOf(order) : null;
  }
}
