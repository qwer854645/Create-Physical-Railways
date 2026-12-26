package com.physicalrailways;

import java.util.*;
import java.util.function.Function;

/** Phase-local lookup only; never caches coupling validity or persistent pairing facts. */
final class EndpointIndex<K, V> {
  private final Map<K, List<V>> byBody = new HashMap<>();
  private boolean valid;

  void invalidate() {
    valid = false;
    byBody.clear();
  }

  void prepare(Collection<V> endpoints, Function<V, K> body) {
    if (valid) return;
    byBody.clear();
    for (var endpoint : endpoints) {
      var key = body.apply(endpoint);
      if (key != null) byBody.computeIfAbsent(key, ignored -> new ArrayList<>()).add(endpoint);
    }
    valid = true;
  }

  List<V> forBody(K body) {
    return byBody.getOrDefault(body, List.of());
  }
}
