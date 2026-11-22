package com.physicalrailways;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TrainIconType;
import com.simibubi.create.content.trains.signal.SignalEdgeGroup;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.network.chat.Component;

/** Preserve optional mods' occupancy hooks and Create's exact train self-exclusion. */
final class SignalQueries {
  private SignalQueries() {}

  /** Query-only identity for a consist outside the native projection's supported shape.
   * Never registered, ticked, saved or used as a carriage controller. */
  static final class Request extends Train {
    final SignalOccupancy ledger;
    final UUID physicalOwner;

    Request(SignalOccupancy ledger, UUID owner) {
      super(UUID.randomUUID(), null, null, new ArrayList<>(), new ArrayList<>(), true,
          Component.empty(), TrainIconType.getDefault(), 0);
      this.ledger = ledger;
      this.physicalOwner = owner;
    }
  }

  static boolean blocked(SignalEdgeGroup group, Train train) {
    return group == null || group.isOccupiedUnless(train);
  }
}
