package com.physicalrailways;

/** Distributed springs restore normal pitch; missing-support recovery is a bounded motor. */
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

  /** Missing supports remove the distributed springs' restoring moment. */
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

  static double advanceRecovery(double blend, boolean degraded, double dt) {
    if (!Double.isFinite(blend) || blend < 0 || blend > 1
        || !Double.isFinite(dt) || dt <= 0)
      throw new IllegalArgumentException("Invalid pitch recovery step");
    return degraded ? Math.min(1, blend + dt / .1) : Math.max(0, blend - dt / .5);
  }

  // Acceleration-motor coefficients, not physical torque stiffness. Native torque remains capped.
  static double recoveryStiffness(double blend, int readySupports) {
    if (readySupports < 1) throw new IllegalArgumentException("No pitch supports");
    return 400 * blend / readySupports;
  }

  static double recoveryDamping(double blend, int configuredSupports, int readySupports) {
    return damping(configuredSupports)
        + blend * Math.max(0, 80.0 / readySupports - damping(configuredSupports));
  }
}
