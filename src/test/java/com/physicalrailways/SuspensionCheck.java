package com.physicalrailways;

public final class SuspensionCheck {
  public static void main(String[] args) {
    var profile = SuspensionProfile.BENCH;
    var pitchedForward = new org.joml.Vector3d(0,0,1)
        .rotate(new org.joml.Quaterniond().rotateX(.05));
    if (Math.abs(pitchedForward.y) < .01 || Math.abs(pitchedForward.x) > 1e-10)
      throw new AssertionError("pitch axis must tilt the local-Z travel direction vertically");
    var rolledForward = new org.joml.Vector3d(0,0,1)
        .rotate(new org.joml.Quaterniond().rotateZ(.05));
    if (!rolledForward.equals(new org.joml.Vector3d(0,0,1),1e-10))
      throw new AssertionError("roll about travel axis must not pitch the forward direction");
    for (int supports = 1; supports <= 8; supports++) {
      if (Math.abs(PitchSuspension.damping(supports) * supports - 8) > 1e-10
          || Math.abs(PitchSuspension.maxTorque(supports) * supports - 1000) > 1e-10)
        throw new AssertionError("pitch damping budget multiplies with supports");
    }
    if (!(PitchSuspension.LIMIT > 0 && PitchSuspension.LIMIT < Math.PI / 4))
      throw new AssertionError("pitch experiment lacks a small finite limit");
    // Remove and restore supports without multiplying the per-carrier torque budget.
    for (int configured = 2; configured <= 8; configured++) {
      for (int ready = 1; ready < configured; ready++) {
        if (!PitchSuspension.degraded(configured, ready)
            || Math.abs(PitchSuspension.damping(configured, ready) * ready - 80) > 1e-10
            || Math.abs(PitchSuspension.maxTorque(configured, ready) * ready - PitchSuspension.RECOVERY_TORQUE) > 1e-10)
          throw new AssertionError("missing-support pitch brake budget");
      }
      if (PitchSuspension.degraded(configured, configured)
          || PitchSuspension.damping(configured, configured) != PitchSuspension.damping(configured)
          || PitchSuspension.maxTorque(configured, configured) != PitchSuspension.maxTorque(configured))
        throw new AssertionError("restored supports retain emergency pitch parameters");
    }
    for (double dt : new double[] {.05, .025, .0125}) {
      double blend = 0;
      for (int i = 0; i < 20; i++) blend = PitchSuspension.advanceRecovery(blend, true, dt);
      if (blend != 1) throw new AssertionError("pitch recovery never reaches full response");
      for (int ready = 1; ready <= 8; ready++) {
        if (Math.abs(PitchSuspension.recoveryStiffness(blend, ready, .02) * ready / .02
            * PitchSuspension.DESIGN_ANGLE - PitchSuspension.DESIGN_TORQUE) > 1e-8)
          throw new AssertionError("pitch recovery spring budget multiplies with supports");
      }
      for (int i = 0; i < 100; i++) blend = PitchSuspension.advanceRecovery(blend, false, dt);
      if (blend != 0 || PitchSuspension.recoveryStiffness(blend, 2, .02) != 0
          || PitchSuspension.recoveryDamping(blend, 2, 2, .02) != PitchSuspension.damping(2)
          || PitchSuspension.recoveryMaxTorque(blend, 2, 2) != PitchSuspension.maxTorque(2))
        throw new AssertionError("pitch recovery does not release normal articulation");
      double half = PitchSuspension.advanceRecovery(0, true, .05);
      if (half != .5 || PitchSuspension.advanceRecovery(half, false, .025) >= half)
        throw new AssertionError("pitch recovery switches discontinuously");
    }
    for (double mobility : new double[] {.005, .022706338, .1}) {
      double stiffness = PitchSuspension.recoveryStiffness(1, 1, mobility);
      double equilibrium = 1435 * mobility / stiffness;
      if (Math.abs(equilibrium - 1435 / PitchSuspension.DESIGN_TORQUE
          * PitchSuspension.DESIGN_ANGLE) > 1e-12 || equilibrium >= PitchSuspension.LIMIT)
        throw new AssertionError("physical pitch design changes with effective inertia");
      if (PitchSuspension.recoveryMaxTorque(1, 2, 1) < 2000
          || PitchSuspension.recoveryMaxTorque(.5, 2, 1)
              >= PitchSuspension.recoveryMaxTorque(1, 2, 1))
        throw new AssertionError("pitch torque ramp lacks design headroom");
    }
    for (double upper : new double[] {20, 92, 236}) {
      double lower = 80;
      double mobility = SuspensionProfile.translationalMobility(upper, lower);
      double effectiveMass = 1 / mobility;
      if (Math.abs(effectiveMass * profile.stiffness() * mobility - profile.stiffness()) > 1e-8)
        throw new AssertionError("two-body acceleration conversion changes design stiffness");
    }
    for (int count = 1; count <= 8; count++) {
      var share = profile.share(count);
      if (Math.abs(share.stiffness() * count - profile.stiffness()) > 1e-8
          || Math.abs(share.damping() * count - profile.damping()) > 1e-8
          || Math.abs(share.maxForce() * count - profile.maxForce()) > 1e-8
          || share.compression() != profile.compression())
        throw new AssertionError("carrier spring budget or stroke changed");
    }
    if (profile.force(.01, 0) <= 0 || profile.force(-.01, 0) >= 0)
      throw new AssertionError("restoring force sign");
    if (profile.force(0, .1) <= 0 || profile.force(0, -.1) >= 0)
      throw new AssertionError("damping opposes relative anchor motion");
    if (profile.force(100, 100) != profile.maxForce()) throw new AssertionError("force cap");
    for (double mass : new double[] {64, 128, 256}) {
      // Explicit test integrator, not the native solver: establish force-model load response.
      double position = 0, velocity = 0, dt = 1.0 / 1000;
      for (int i = 0; i < 10_000; i++) {
        double force = profile.force(-position, -velocity);
        velocity += (force / mass - 9.81) * dt;
        position += velocity * dt;
      }
      double sag = mass * 9.81 / profile.stiffness();
      if (Math.abs(position + sag) > 1e-5 || Math.abs(velocity) > 1e-5)
        throw new AssertionError("settling and mass-dependent sag");
    }
    try { profile.force(Double.NaN, 0); throw new AssertionError("NaN accepted"); }
    catch (IllegalArgumentException expected) {}
    for (double dt : new double[] {.05, .025, .0125})
      for (double mass : new double[] {20, 24, 256}) {
        double position = 0, velocity = 0;
        for (int i = 0; i < (int) (20 / dt); i++) {
          double impulse = profile.impulse(-position, -velocity, dt, 1 / mass);
          velocity += impulse / mass - 9.81 * dt;
          position += velocity * dt;
          if (!Double.isFinite(position) || Math.abs(position) > 1)
            throw new AssertionError("implicit step diverged");
        }
        if (Math.abs(velocity) > 1e-6) throw new AssertionError("implicit step did not settle");
      }
    try { SuspensionProfile.fromDesign(-1, 2, 1, .1, .1, 100); throw new AssertionError("mass accepted"); }
    catch (IllegalArgumentException expected) {}
    // A spring between two free bodies must dissipate relative energy without injecting
    // net momentum. This is a two-body model, still not a constrained Rapier trial.
    for (double dt : new double[] {.05, .025, .0125}) {
      double massA = 20, massB = 80, q = .02, va = 0, vb = 0;
      double initialEnergy = .5 * profile.stiffness() * q * q;
      for (int i = 0; i < 200; i++) {
        double impulse = profile.impulse(q, vb - va, dt, 1 / massA + 1 / massB);
        va += impulse / massA;
        vb -= impulse / massB;
        q += (vb - va) * dt;
        double energy = .5 * profile.stiffness() * q * q
            + .5 * massA * va * va + .5 * massB * vb * vb;
        if (energy > initialEnergy + 1e-8 || Math.abs(massA * va + massB * vb) > 1e-8)
          throw new AssertionError("spring injected energy or net momentum");
        initialEnergy = energy;
      }
      if (Math.abs(q) > 1e-6) throw new AssertionError("two-body spring did not settle");
    }
    for (double dt : new double[] {.05, .025, .0125}) {
      double mass = 20, position = 0, velocity = 0, gravity = 11;
      for (int i = 0; i < (int) (20 / dt); i++) {
        double freeVelocity = velocity - gravity * dt;
        double impulse = profile.impulse(-position, -freeVelocity, dt, 1 / mass);
        velocity = freeVelocity + impulse / mass;
        position += velocity * dt;
      }
      if (Math.abs(position + mass * gravity / profile.stiffness()) > 1e-6
          || Math.abs(velocity) > 1e-6)
        throw new AssertionError("guided support gravity prediction changes static sag");
    }
    System.out.println("SuspensionCheck: force sign, damping, caps, load sag and invalid values passed; native solver not tested");
  }
}
