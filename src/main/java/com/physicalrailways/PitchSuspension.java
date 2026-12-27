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

  /** Missing supports remove the distributed springs' restoring moment. Brake rotation only. */
  static boolean degraded(int configuredSupports, int readySupports) {
    if (configuredSupports < 1 || readySupports < 1)
      throw new IllegalArgumentException("No pitch supports");
    return readySupports < configuredSupports;
  }

  static double damping(int configuredSupports, int readySupports) {
    return degraded(configuredSupports, readySupports)
        ? 80.0 / readySupports : damping(configuredSupports);
  }

  static double maxTorque(int configuredSupports, int readySupports) {
    return degraded(configuredSupports, readySupports)
        ? maxTorque(readySupports) : maxTorque(configuredSupports);
  }
}
