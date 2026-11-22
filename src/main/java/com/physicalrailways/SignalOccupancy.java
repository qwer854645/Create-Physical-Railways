package com.physicalrailways;

import java.util.*;
import java.util.function.Predicate;

/** Server-thread ledger: occupation and short route claims have separate lifetimes. */
public final class SignalOccupancy {
  public record Claim(UUID owner, UUID boundary, long expires) {}

  private final Map<UUID, Set<UUID>> occupants = new HashMap<>();
  private final Map<UUID, Claim> claims = new HashMap<>();
  private final Map<UUID, Set<UUID>> byOwner = new HashMap<>();
  private final Map<UUID, Set<UUID>> claimsByOwner = new HashMap<>();
  private final Map<UUID, Set<UUID>> claimSnapshots = new HashMap<>();

  private void removeClaim(UUID group, Claim claim) {
    var owned = claimsByOwner.get(claim.owner);
    if (owned != null) {
      owned.remove(group);
      if (owned.isEmpty()) claimsByOwner.remove(claim.owner);
    }
    claimSnapshots.remove(claim.owner);
  }

  public void refresh(Map<UUID, Set<UUID>> groupsByOwner, Set<UUID> running, long tick) {
    occupants.clear();
    byOwner.clear();
    groupsByOwner.forEach((owner, groups) -> byOwner.put(owner, Set.copyOf(groups)));
    groupsByOwner.forEach(
        (owner, groups) ->
            groups.forEach(
                group -> occupants.computeIfAbsent(group, k -> new HashSet<>()).add(owner)));
    var iterator = claims.entrySet().iterator();
    while (iterator.hasNext()) {
      var entry = iterator.next();
      var claim = entry.getValue();
      if (claim.expires < tick || !running.contains(claim.owner)
          || occupants.getOrDefault(entry.getKey(), Set.of()).contains(claim.owner)) {
        removeClaim(entry.getKey(), claim);
        iterator.remove();
      }
    }
  }

  public Set<UUID> occupiedBy(UUID owner) {
    return byOwner.getOrDefault(owner, Set.of());
  }

  public Set<UUID> claimedBy(UUID owner) {
    if (!claimsByOwner.containsKey(owner)) return Set.of();
    return claimSnapshots.computeIfAbsent(
        owner, key -> Set.copyOf(claimsByOwner.getOrDefault(key, Set.of())));
  }

  public boolean blocked(UUID group, UUID owner) {
    if (occupants.getOrDefault(group, Set.of()).stream().anyMatch(id -> !id.equals(owner)))
      return true;
    var claim = claims.get(group);
    return claim != null && !claim.owner.equals(owner);
  }

  public boolean nativeBlocked(UUID group, UUID boundary) {
    if (!occupants.getOrDefault(group, Set.of()).isEmpty()) return true;
    var claim = claims.get(group);
    return claim != null && (boundary == null || !boundary.equals(claim.boundary));
  }

  public boolean claim(
      UUID owner, Map<UUID, UUID> requested, long tick, Predicate<UUID> nativeBlocked) {
    for (var group : requested.keySet())
      if (blocked(group, owner) || nativeBlocked.test(group)) return false;
    requested.forEach((group, boundary) -> {
      var previous = claims.put(group, new Claim(owner, boundary, tick + 10));
      if (previous == null) {
        claimsByOwner.computeIfAbsent(owner, key -> new HashSet<>()).add(group);
        claimSnapshots.remove(owner);
      }
    });
    return true;
  }
}
