package com.physicalrailways;

import net.minecraft.nbt.*;

public final class SuspensionSettingsCheck {
  public static void main(String[] args) throws Exception {
    var root = new CompoundTag();
    if (!SuspensionSettings.read(root).equals(SuspensionProfile.BENCH))
      throw new AssertionError("legacy bench seed");
    var custom = SuspensionProfile.fromDesign(120, 1.5, .8, .02, .015, 9000);
    SuspensionSettings.write(root, true, custom);
    var bytes = new java.io.ByteArrayOutputStream();
    NbtIo.write(root, new java.io.DataOutputStream(bytes));
    var restored = NbtIo.read(new java.io.DataInputStream(
        new java.io.ByteArrayInputStream(bytes.toByteArray())));
    if (!SuspensionSettings.read(restored).equals(custom)) throw new AssertionError("saved coefficients changed");
    restored.getCompound("SuspensionProfile").putInt("Version", 99);
    try { SuspensionSettings.read(restored); throw new AssertionError("unknown version accepted"); }
    catch (IllegalArgumentException expected) {}
    root.getCompound("SuspensionProfile").putDouble("Stiffness", Double.NaN);
    try { SuspensionSettings.read(root); throw new AssertionError("invalid coefficient accepted"); }
    catch (IllegalArgumentException expected) {}
    SuspensionSettings.write(root, false, custom);
    if (root.contains("SuspensionProfile") || root.contains("VerticalSuspensionBench"))
      throw new AssertionError("disabled state retains stale settings");
    System.out.println("SuspensionSettingsCheck: binary profile roundtrip, legacy, unknown and invalid data passed");
  }
}
