package com.physicalrailways;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.signal.SignalEdgeGroup;

/** Preserve optional mods' occupancy hooks and Create's exact train self-exclusion. */
final class SignalQueries {
  private SignalQueries() {}

  static boolean blocked(SignalEdgeGroup group, Train train) {
    return group == null || group.isOccupiedUnless(train);
  }
}
