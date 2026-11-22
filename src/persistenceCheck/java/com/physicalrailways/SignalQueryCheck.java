package com.physicalrailways;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.signal.SignalEdgeGroup;
import java.util.*;

/** Exercise the production query with extension-only occupancy, without starting Minecraft. */
public final class SignalQueryCheck {
  private static int checks;

  private static void check(boolean value, String reason) {
    checks++;
    if (!value) throw new AssertionError(reason);
  }

  private static final class ExtendedGroup extends SignalEdgeGroup {
    boolean externallyOccupied;
    int queries;

    ExtendedGroup() {
      super(UUID.randomUUID());
      intersectingResolved.add(this);
    }

    @Override
    public boolean isOccupiedUnless(Train train) {
      queries++;
      return externallyOccupied || super.isOccupiedUnless(train);
    }
  }

  public static void main(String[] args) {
    var group = new ExtendedGroup();
    check(SignalQueries.blocked(null, null), "missing sections cannot grant entry");
    check(!SignalQueries.blocked(group, null), "empty section permits entry");
    group.externallyOccupied = true;
    check(group.trains.isEmpty() && group.reserved == null, "extension has no native field occupancy");
    check(SignalQueries.blocked(group, null), "extension-only occupancy blocks entry");
    group.externallyOccupied = false;
    check(!SignalQueries.blocked(group, null), "cleared extension resumes entry");
    // A null member is a fixture identity: Create excludes it by exact Set membership,
    // allowing its real self-exclusion algorithm to run without constructing a mod-loaded Train.
    group.trains.add(null);
    check(!SignalQueries.blocked(group, null), "native query excludes its exact requesting identity");
    check(group.trains.contains(null), "query preserves shared occupancy");
    group.externallyOccupied = true;
    check(SignalQueries.blocked(group, null), "self exclusion cannot hide extension occupancy");

    var owner = UUID.randomUUID();
    var other = UUID.randomUUID();
    var boundary = UUID.randomUUID();
    var free = new ExtendedGroup();
    var ledger = new SignalOccupancy();
    var groups = Map.of(group.id, group, free.id, free);
    check(!ledger.claim(owner, Map.of(group.id, boundary, free.id, boundary), 0,
        id -> SignalQueries.blocked(groups.get(id), null)), "extended query rejects route claim");
    check(ledger.claimedBy(owner).isEmpty(), "rejected route leaves no partial claims");
    group.externallyOccupied = false;
    check(ledger.claim(owner, Map.of(group.id, boundary), 1,
        id -> SignalQueries.blocked(groups.get(id), null)), "claim resumes after external release");
    check(!ledger.claim(other, Map.of(group.id, boundary), 1,
        id -> SignalQueries.blocked(groups.get(id), null)), "private claims still exclude other consists");
    check(group.queries > 0, "production adapter invokes the extension query");
    System.out.println("SignalQueryCheck: " + checks + " assertions passed");
  }
}
