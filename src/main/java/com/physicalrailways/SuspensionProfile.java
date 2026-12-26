package com.physicalrailways;

/** Fixed force-based vertical test profile. No live-mass retuning or gravity cancellation. */
record SuspensionProfile(double stiffness, double damping, double compression,
    double extension, double maxForce) {
  static final SuspensionProfile BENCH = fromDesign(256, 2.5, .9, 1.0 / 32, 1.0 / 32, 50_000);

  SuspensionProfile {
    for (double value : new double[] {stiffness, damping, compression, extension, maxForce})
      if (!Double.isFinite(value) || value <= 0) throw new IllegalArgumentException("Invalid suspension profile");
  }

  static SuspensionProfile fromDesign(double designMass, double frequencyHz, double dampingRatio,
      double compression, double extension, double maxForce) {
    if (!Double.isFinite(designMass) || designMass <= 0
        || !Double.isFinite(frequencyHz) || frequencyHz <= 0
        || !Double.isFinite(dampingRatio) || dampingRatio <= 0)
      throw new IllegalArgumentException("Invalid suspension design");
    double omega = 2 * Math.PI * frequencyHz;
    return new SuspensionProfile(designMass * omega * omega,
        2 * dampingRatio * designMass * omega, compression, extension, maxForce);
  }

  /** Share one carrier's design budget, not its changing live cargo mass. */
  SuspensionProfile share(int supports) {
    if (supports < 1) throw new IllegalArgumentException("No suspension supports");
    return new SuspensionProfile(stiffness / supports, damping / supports,
        compression, extension, maxForce / supports);
  }

  static double translationalMobility(double upperMass, double lowerMass) {
    if (!Double.isFinite(upperMass) || !Double.isFinite(lowerMass)
        || upperMass <= 0 || lowerMass <= 0)
      throw new IllegalArgumentException("Invalid suspension body mass");
    return 1 / upperMass + 1 / lowerMass;
  }

  /** Positive separation is lower anchor above upper anchor: compression of the carrier. */
  double force(double separation, double relativeVelocity) {
    if (!Double.isFinite(separation) || !Double.isFinite(relativeVelocity))
      throw new IllegalArgumentException("Invalid suspension measurement");
    return Math.clamp(stiffness * separation + damping * relativeVelocity, -maxForce, maxForce);
  }

  /** Backward-Euler spring impulse; mobility is relative anchor acceleration per unit force. */
  double impulse(double separation, double relativeVelocity, double dt, double mobility) {
    if (!Double.isFinite(separation) || !Double.isFinite(relativeVelocity)
        || !Double.isFinite(dt) || dt <= 0 || !Double.isFinite(mobility) || mobility <= 0)
      throw new IllegalArgumentException("Invalid suspension step");
    double impulse = dt * (stiffness * separation + (damping + stiffness * dt) * relativeVelocity)
        / (1 + dt * (damping + stiffness * dt) * mobility);
    return Math.clamp(impulse, -maxForce * dt, maxForce * dt);
  }
}
