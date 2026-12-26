package com.physicalrailways;

import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import org.joml.Vector3d;

/** Vertical-only experiment. Angular axes and rail guidance retain their existing rules. */
final class VerticalSuspension {
  private VerticalSuspension() {}

  static Vector3d upper(VehiclePhysics.Unit unit) {
    var pos = unit.mount.getBlockPos();
    return new Vector3d(pos.getX() + .5, pos.getY() + BogieGeometry.MOUNT_UNDERSIDE,
        pos.getZ() + .5);
  }

  static Vector3d lower(VehiclePhysics.Unit unit) {
    return new Vector3d(unit.localCenter).add(0, unit.mount.pivotHeight(), 0);
  }

  static void step(SubLevelPhysicsSystem physics, VehiclePhysics.Unit unit, double dt) {
    var pipe = physics.getPipeline();
    var a = pipe.readPose(unit.carrier, new Pose3d());
    var b = pipe.readPose(unit.bogie, new Pose3d());
    var localA = upper(unit);
    var localB = lower(unit);
    var worldA = VehiclePhysics.world(unit.carrier, localA, a);
    var worldB = VehiclePhysics.world(unit.bogie, localB, b);
    var axis = new Vector3d(0, 1, 0).rotate(unit.mount.pivotReference).rotate(a.orientation());
    double displacement = new Vector3d(worldB).sub(worldA).dot(axis);
    var velocityA = velocity(physics, unit.carrier, a, worldA);
    var velocityB = velocity(physics, unit.bogie, b, worldB);
    double rate = velocityB.sub(velocityA).dot(axis);
    double massA = unit.carrier.getMassTracker().getMass();
    double massB = unit.bogie.getMassTracker().getMass();
    if (!(massA > 0 && massB > 0)) throw new IllegalStateException("Suspension body has no mass");
    // One carrier budget is shared by all supports. Native Rapier acceleration motors
    // scale by solver effective mass; convert the fixed design coefficients using this
    // angularly locked bench's translational mobility estimate, then solve with limits.
    var profile = unit.mount.suspensionProfile.share(unit.supports);
    // The motor normalizes against its own two-body Jacobian, not a body made fixed by
    // a different joint. Keep both inverse masses even when rail guides support the bogie.
    double mobility = SuspensionProfile.translationalMobility(massA, massB);
    unit.pivot.setMotor(dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis.LINEAR_Y,
        0, profile.stiffness() * mobility, profile.damping() * mobility, true, profile.maxForce());
    unit.suspensionDisplacement = displacement;
    unit.suspensionRate = rate;
    // Diagnostic design demand, not a measurement of the native joint impulse.
    unit.suspensionForce = profile.force(displacement, rate);
  }

  private static Vector3d velocity(SubLevelPhysicsSystem physics, ServerSubLevel body,
      Pose3d pose, Vector3d point) {
    var pipe = physics.getPipeline();
    var center = VehiclePhysics.world(body, body.getMassTracker().getCenterOfMass(), pose);
    return Frames.pointVelocity(pipe.getLinearVelocity(body, new Vector3d()),
        pipe.getAngularVelocity(body, new Vector3d()), point, center);
  }
}
