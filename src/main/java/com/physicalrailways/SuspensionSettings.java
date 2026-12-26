package com.physicalrailways;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Persist the design, never an observed compressed position or velocity. */
final class SuspensionSettings {
  private SuspensionSettings() {}

  static void write(CompoundTag root, boolean enabled, SuspensionProfile profile) {
    if (!enabled) {
      root.remove("VerticalSuspensionBench");
      root.remove("SuspensionProfile");
      return;
    }
    root.putInt("VerticalSuspensionBench", 1);
    var tag = new CompoundTag();
    tag.putInt("Version", 1);
    tag.putDouble("Stiffness", profile.stiffness());
    tag.putDouble("Damping", profile.damping());
    tag.putDouble("Compression", profile.compression());
    tag.putDouble("Extension", profile.extension());
    tag.putDouble("MaxForce", profile.maxForce());
    root.put("SuspensionProfile", tag);
  }

  static SuspensionProfile read(CompoundTag root) {
    // The original bench flag had no saved coefficients: migrate that exact seed.
    if (!root.contains("SuspensionProfile")) return SuspensionProfile.BENCH;
    var tag = root.getCompound("SuspensionProfile");
    if (tag.getInt("Version") != 1) throw new IllegalArgumentException("Unknown suspension profile version");
    for (var key : new String[] {"Stiffness", "Damping", "Compression", "Extension", "MaxForce"})
      if (!tag.contains(key, Tag.TAG_DOUBLE)) throw new IllegalArgumentException("Incomplete suspension profile");
    return new SuspensionProfile(tag.getDouble("Stiffness"), tag.getDouble("Damping"),
        tag.getDouble("Compression"), tag.getDouble("Extension"), tag.getDouble("MaxForce"));
  }
}
