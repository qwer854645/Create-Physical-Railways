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

  /** Positive separation is lower anchor above upper anchor: compression of the carrier. */
  double force(double separation, double relativeVelocity) {
    if (!Double.isFinite(separation) || !Double.isFinite(relativeVelocity))
      throw new IllegalArgumentException("Invalid suspension measurement");
    return Math.clamp(stiffness * separation + damping * relativeVelocity, -maxForce, maxForce);
  }
}
