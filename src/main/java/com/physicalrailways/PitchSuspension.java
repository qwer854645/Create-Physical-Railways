package com.physicalrailways;

/** Bounded pitch experiment. Distributed vertical springs restore pitch; no extra angular spring. */
final class PitchSuspension {
  static final double LIMIT = Math.toRadians(5);
  private PitchSuspension() {}

  static double damping(int supports) {
    if (supports < 1) throw new IllegalArgumentException("No pitch supports");
    return 8.0 / supports;
  }

  static double maxTorque(int supports) {
    if (supports < 1) throw new IllegalArgumentException("No pitch supports");
    return 1000.0 / supports;
  }
}
