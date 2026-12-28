package com.physicalrailways;

/** Distributed springs restore normal pitch; missing-support recovery is a bounded motor. */
final class PitchSuspension {
  static final double LIMIT = Math.toRadians(5);
  static final double DESIGN_TORQUE = 2000;
  static final double DESIGN_ANGLE = Math.toRadians(2);
  static final double RECOVERY_TORQUE = 3000;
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
        ? RECOVERY_TORQUE / readySupports : maxTorque(configuredSupports);
  }

  static double recoveryMaxTorque(double blend, int configuredSupports, int readySupports) {
    degraded(configuredSupports, readySupports); // Validate both counts.
    double normal = maxTorque(configuredSupports);
    return normal + blend * Math.max(0, RECOVERY_TORQUE / readySupports - normal);
  }

  static double advanceRecovery(double blend, boolean degraded, double dt) {
    if (!Double.isFinite(blend) || blend < 0 || blend > 1
        || !Double.isFinite(dt) || dt <= 0)
      throw new IllegalArgumentException("Invalid pitch recovery step");
    return degraded ? Math.min(1, blend + dt / .1) : Math.max(0, blend - dt / .5);
  }

  // Convert a fixed physical torque/angle design to the acceleration motor's coefficients.
  static double recoveryStiffness(double blend, int readySupports, double angularMobility) {
    if (readySupports < 1) throw new IllegalArgumentException("No pitch supports");
    if (!Double.isFinite(angularMobility) || angularMobility <= 0)
      throw new IllegalArgumentException("Invalid angular mobility");
    return DESIGN_TORQUE / DESIGN_ANGLE * blend / readySupports * angularMobility;
  }

  static double recoveryDamping(double blend, int configuredSupports, int readySupports,
      double angularMobility) {
    recoveryStiffness(blend, readySupports, angularMobility); // Validate mobility/count.
    return damping(configuredSupports)
        + blend * Math.max(0, 3500.0 * angularMobility / readySupports - damping(configuredSupports));
  }
}
