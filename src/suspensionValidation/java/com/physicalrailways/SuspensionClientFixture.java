package com.physicalrailways;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;

/** Integrated-client-only disposable bench; excluded from production artifacts. */
@net.neoforged.fml.common.EventBusSubscriber(modid = PhysicalRailways.ID,
    value = net.neoforged.api.distmarker.Dist.CLIENT)
public final class SuspensionClientFixture {
  private static int age;
  private static VehiclePhysics.Unit unit;
  private static boolean failed, done;
  private static int readinessHolds;
  private static dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelData unloadedSupport;

  @net.neoforged.bus.api.SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
  public static void readinessProbe(net.neoforged.neoforge.event.tick.LevelTickEvent.Pre event) {
    if (!Boolean.getBoolean("physicalrailways.suspensionReadinessProbe")
        || failed || done || second == null || event.getLevel() != unit.carrier.getLevel()
        || age < 180 || age >= 200) return;
    var level = (ServerLevel) event.getLevel();
    try {
      // Control/readiness fault injection only: bodies and mechanical joints remain alive.
      // Production initialization refreshes this timestamp next tick before this late probe.
      second.lastSeen = level.getGameTime() - 3;
      var snapshot = TrainConsists.refresh(level, VehiclePhysics.cargoUnits(level));
      TrainFaults.begin(level, snapshot);
      if (!TrainFaults.blocked(level,unit.carrier.getUniqueId())
          || VehicleTraction.requestedSpeed(unit) != 0
          || VehicleTraction.requestedSpeed(second) != 0)
        throw new IllegalStateException("Readiness probe did not hold both traction requests");
      readinessHolds++;
    } catch (Exception error) {
      failed = true;
      org.slf4j.LoggerFactory.getLogger("SuspensionBench").error("BENCH_READINESS_FAILED",error);
      net.minecraft.client.Minecraft.getInstance().execute(
          () -> net.minecraft.client.Minecraft.getInstance().stop());
    }
  }
  private static final List<String> rows = new ArrayList<>(List.of(
      "tick,phase,carrierMass,displacement,relativeSpeed,designForceDemand,verticalVelocity,detached"));
  private static long substep;
  private static VehiclePhysics.Unit second;
  private static final Map<UUID, dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle> fixtures = new HashMap<>();
  private static final Map<BlockPos, net.minecraft.world.level.block.state.BlockState> loadBaseline = new HashMap<>();
  private static final List<String> dualRows = new ArrayList<>(List.of(
      "tick,phase,mass,supports,primaryDisplacement,secondaryDisplacement,verticalSpeed,detached"));
  private static final List<String> identityRows = new ArrayList<>(List.of(
      "tick,phase,bogieId,mountPosition,carrierId,displacement,worldX,worldY,worldZ,speed,detached"));

  private static int finishTick() {
    return Boolean.getBoolean("physicalrailways.suspensionDynamic") ? 2800 : 2400;
  }
  private static final List<String> physicsRows = new ArrayList<>(List.of(
      "tick,substep,dt,phase,mass,displacement,relativeAnchorSpeed,carrierVerticalSpeed,bogieVerticalSpeed"));
  private static final List<String> jointRows = new ArrayList<>(List.of(
      "tick,substep,dt,phase,centered,mass,comLocalX,comLocalY,comLocalZ,angularX,angularY,angularZ,primaryDisplacement,secondaryDisplacement,primaryJointImpulseY,secondaryJointImpulseY,primaryAngularImpulseX,primaryAngularImpulseZ,secondaryAngularImpulseX,secondaryAngularImpulseZ"));
  private static final List<String> pitchRows = new ArrayList<>(List.of(
      "tick,substep,phase,bogieId,pitchEnabled,relativePitchRadians,relativePitchRate,angularMobility,carrierGravityTorquePerGravity,configuredMaxTorque,recoveryStiffness,recoveryDamping,gravityMagnitudeAtTorqueBudget,motorErrorRadians,staticRestoringTorqueEstimate,staticTorqueAtLimitEstimate"));
  private static final List<String> lifecycleRows = new ArrayList<>(List.of(
      "tick,substep,secondaryPresent,blocked,primarySupports,primaryPivotValid,primaryDisplacement,carrierSpeed,carrierAngularSpeed,primaryDetached,pitchSupportDegraded,pitchRecoveryBlend"));
  private static int absentSubsteps;
  private static int degradedAbsentSubsteps, recoveredNormalSubsteps;

  @net.neoforged.bus.api.SubscribeEvent
  public static void postPhysics(dev.ryanhcode.sable.neoforge.event.ForgeSablePostPhysicsTickEvent event) {
    if (failed || done || unit == null || age < 120) return;
    var system = event.getPhysicsSystem();
    if (system.getLevel() != unit.carrier.getLevel()) return;
    try {
      var pipe = system.getPipeline();
      var a = pipe.readPose(unit.carrier, new Pose3d());
      var b = pipe.readPose(unit.bogie, new Pose3d());
      var wa = VehiclePhysics.world(unit.carrier, VerticalSuspension.upper(unit), a);
      var wb = VehiclePhysics.world(unit.bogie, VerticalSuspension.lower(unit), b);
      var axis = new Vector3d(0,1,0).rotate(unit.mount.pivotReference).rotate(a.orientation());
      var va = pipe.getLinearVelocity(unit.carrier,new Vector3d());
      var vb = pipe.getLinearVelocity(unit.bogie,new Vector3d());
      var ca = VehiclePhysics.world(unit.carrier,unit.carrier.getMassTracker().getCenterOfMass(),a);
      var cb = VehiclePhysics.world(unit.bogie,unit.bogie.getMassTracker().getCenterOfMass(),b);
      var pa = Frames.pointVelocity(va,pipe.getAngularVelocity(unit.carrier,new Vector3d()),wa,ca);
      var pb = Frames.pointVelocity(vb,pipe.getAngularVelocity(unit.bogie,new Vector3d()),wb,cb);
      physicsRows.add(String.format(Locale.ROOT,"%d,%d,%.9f,%s,%.9f,%.9f,%.9f,%.9f,%.9f",
          age,substep++,event.getTimeStep(),phase(),unit.carrier.getMassTracker().getMass(),
          wb.sub(wa).dot(axis),pb.sub(pa).dot(axis),va.y,vb.y));
      boolean secondaryPresent = second != null && !second.bogie.isRemoved();
      if (Boolean.getBoolean("physicalrailways.suspensionUnloadProbe")) {
        double q = displacement(unit);
        double speed = va.length();
        double angularSpeed = pipe.getAngularVelocity(unit.carrier,new Vector3d()).length();
        if (!Double.isFinite(q) || !Double.isFinite(speed) || !Double.isFinite(angularSpeed))
          throw new IllegalStateException("Nonfinite remaining-support mechanics");
        if (second != null && !secondaryPresent) {
          absentSubsteps++;
          if (unit.pitchSupportDegraded) degradedAbsentSubsteps++;
        }
        if (age < 180 && unit.pitchSupportDegraded)
          throw new IllegalStateException("Complete dual support unexpectedly uses emergency pitch damping");
        if (age >= 350 && secondaryPresent && !unit.pitchSupportDegraded
            && !second.pitchSupportDegraded && unit.pitchRecoveryBlend == 0
            && second.pitchRecoveryBlend == 0) recoveredNormalSubsteps++;
        lifecycleRows.add(String.format(Locale.ROOT,"%d,%d,%s,%s,%d,%s,%.9f,%.9f,%.9f,%s,%s,%.9f",
            age,substep-1,secondaryPresent,
            TrainFaults.blocked((ServerLevel)system.getLevel(),unit.carrier.getUniqueId()),
            unit.supports,unit.pivot != null && unit.pivot.isValid(),q,speed,angularSpeed,unit.detached,
            unit.pitchSupportDegraded,unit.pitchRecoveryBlend));
      }
      for (var target : secondaryPresent ? List.of(unit,second) : List.of(unit)) {
        var upperPose = pipe.readPose(target.carrier,new Pose3d());
        var lowerPose = pipe.readPose(target.bogie,new Pose3d());
        var jointFrame = new org.joml.Quaterniond(upperPose.orientation()).mul(target.mount.pivotReference);
        var relative = new org.joml.Quaterniond(jointFrame).conjugate().mul(lowerPose.orientation());
        // Bogie travel is local Z: pitch is twist about joint-local X.
        double twist = 2 * Math.atan2(relative.x,relative.w);
        twist = Math.atan2(Math.sin(twist),Math.cos(twist));
        var relativeAngular = pipe.getAngularVelocity(target.bogie,new Vector3d())
            .sub(pipe.getAngularVelocity(target.carrier,new Vector3d()))
            .rotate(new org.joml.Quaterniond(jointFrame).conjugate());
        var worldAxis = new Vector3d(1,0,0).rotate(jointFrame);
        var axisA = new Vector3d(worldAxis).rotate(new org.joml.Quaterniond(upperPose.orientation()).conjugate());
        var axisB = new Vector3d(worldAxis).rotate(new org.joml.Quaterniond(lowerPose.orientation()).conjugate());
        double mobility = new Vector3d(axisA).mul(target.carrier.getMassTracker().getInverseInertiaTensor()).dot(axisA)
            + new Vector3d(axisB).mul(target.bogie.getMassTracker().getInverseInertiaTensor()).dot(axisB);
        var anchor = VehiclePhysics.world(target.carrier,VerticalSuspension.upper(target),upperPose);
        var center = VehiclePhysics.world(target.carrier,target.carrier.getMassTracker().getCenterOfMass(),upperPose);
        // Multiply by actual downward gravity magnitude to obtain carrier-only torque.
        // This is not the native motor impulse or the full constrained load balance.
        double gravityTorque = center.sub(anchor).cross(new Vector3d(0,-target.carrier.getMassTracker().getMass(),0)).dot(worldAxis);
        int ready = (int)VehiclePhysics.cargoUnits((ServerLevel)system.getLevel()).stream()
            .filter(u -> u.carrier == target.carrier && u.ready(system.getLevel().getGameTime())).count();
        if (ready < 1 || !Double.isFinite(mobility) || mobility <= 0 || !Double.isFinite(gravityTorque))
          throw new IllegalStateException("Invalid pitch torque diagnostics");
        double torqueBudget = PitchSuspension.recoveryMaxTorque(target.pitchRecoveryBlend,target.supports,ready);
        // Infinity at zero lever arm means gravity supplies no pitch torque in this estimate.
        double gravityAtBudget = gravityTorque == 0 ? Double.POSITIVE_INFINITY
            : torqueBudget / Math.abs(gravityTorque);
        // Rapier's angular motor uses 2*asin(imaginary error component), not twist.
        double motorError = 2 * Math.asin(Math.max(-1,Math.min(1,relative.x)));
        motorError = Math.atan2(Math.sin(motorError),Math.cos(motorError));
        double stiffness = PitchSuspension.recoveryStiffness(target.pitchRecoveryBlend,ready,mobility);
        double staticTorque = Math.min(torqueBudget,Math.abs(motorError) * stiffness / mobility);
        double limitTorque = Math.min(torqueBudget,PitchSuspension.LIMIT * stiffness / mobility);
        pitchRows.add(String.format(Locale.ROOT,"%d,%d,%s,%s,%s,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f",
            age,substep-1,phase(),target.bogie.getUniqueId(),target.mount.pitchSuspensionBench,twist,relativeAngular.x,
            mobility,gravityTorque,torqueBudget,
            stiffness,PitchSuspension.recoveryDamping(target.pitchRecoveryBlend,target.supports,ready,mobility),
            gravityAtBudget,motorError,staticTorque,limitTorque));
      }
      if (secondaryPresent && age >= 180) {
        var linearA = new Vector3d(); var angularA = new Vector3d();
        var linearB = new Vector3d(); var angularB = new Vector3d();
        unit.pivot.getJointImpulses(linearA,angularA);
        second.pivot.getJointImpulses(linearB,angularB);
        var com = new Vector3d(unit.carrier.getMassTracker().getCenterOfMass())
            .sub(VerticalSuspension.upper(unit));
        var angular = pipe.getAngularVelocity(unit.carrier,new Vector3d());
        jointRows.add(String.format(Locale.ROOT,
            "%d,%d,%.9f,%s,%s,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f,%.9f",
            age,substep-1,event.getTimeStep(),phase(),Boolean.getBoolean("physicalrailways.suspensionCentered"),
            unit.carrier.getMassTracker().getMass(),com.x,com.y,com.z,angular.x,angular.y,angular.z,
            displacement(unit),displacement(second),linearA.y,linearB.y,angularA.x,angularA.z,angularB.x,angularB.z));
      }
    } catch (Exception error) {
      failed = true;
      org.slf4j.LoggerFactory.getLogger("SuspensionBench").error("BENCH_PHYSICS_FAILED",error);
      try { Files.write(Path.of("suspension-substeps-partial.csv"),physicsRows); } catch(Exception ignored) {}
      try { Files.write(Path.of("suspension-lifecycle-partial.csv"),lifecycleRows); } catch(Exception ignored) {}
      net.minecraft.client.Minecraft.getInstance().execute(
          () -> net.minecraft.client.Minecraft.getInstance().stop());
    }
  }

  @net.neoforged.bus.api.SubscribeEvent
  public static void tick(ServerTickEvent.Post event) {
    if (failed || done) return;
    var level = event.getServer().overworld();
    try {
      age++;
      if (Boolean.getBoolean("physicalrailways.suspensionResume")) {
        resume(level);
        return;
      }
      if (age == 20) {
        boolean slope = Boolean.getBoolean("physicalrailways.suspensionSlope");
        for (int x = -1; x <= 1; x++) for (int z = -3; z <= 3; z++)
          level.setChunkForced(x,z,true);
        for (int x = -3; x <= 3; x++) for (int z = -40; z <= 40; z++) {
          int trackY = 100 + (slope ? z : 0);
          level.setBlock(new BlockPos(x, trackY-1, z), Blocks.STONE.defaultBlockState(), 3);
          for (int y = trackY; y <= trackY+12; y++)
            level.setBlock(new BlockPos(x,y,z), Blocks.AIR.defaultBlockState(),3);
        }
        TrackShape shape = TrackShape.ZO;
        if (slope) shape = Arrays.stream(TrackShape.values())
            .filter(s -> s.getAxes().size() == 1 && s.getAxes().stream()
                .anyMatch(v -> Math.abs(v.x) < 1e-8 && v.y * v.z > 0 && Math.abs(v.y) > .1))
            .findFirst().orElseThrow();
        for (int z = -40; z <= 40; z++) level.setBlock(new BlockPos(0,100+(slope?z:0),z),
            AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE,shape),3);
        org.slf4j.LoggerFactory.getLogger("SuspensionBench").info("BENCH_TRACK slope={} shape={} axes={}",slope,shape,shape.getAxes());
        for (var player : event.getServer().getPlayerList().getPlayers()) {
          player.setGameMode(GameType.SPECTATOR);
          player.connection.teleport(5,104,5,135,25);
        }
      }
      if (age == 100) {
        var player = FakePlayerFactory.getMinecraft(level);
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().instabuild=true;
        player.setPos(.5,102,.5); player.setYRot(0); player.setXRot(90);
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Content.BOGIE_ITEM.get()));
        VehiclePlacement.placeAimed(player);
        unit = VehiclePhysics.cargoUnits(level).stream().findFirst().orElseThrow();
        unit.mount.braking=true;
        if (Boolean.getBoolean("physicalrailways.suspensionLongitudinalFixture")) fixLongitudinal(unit);
        org.slf4j.LoggerFactory.getLogger("SuspensionBench").info("BENCH_CREATED bogie={}",unit.bogie.getUniqueId());
      }
      if (age == 180) {
        if (Boolean.getBoolean("physicalrailways.suspensionSlope")
            && (unit.samples[0] == null || Math.abs(unit.samples[0].tangent().y) < .1))
          throw new IllegalStateException("Slope fixture did not acquire a sloped track");
        enable();
      }
      if (Boolean.getBoolean("physicalrailways.suspensionDual") && age == 130) installSecond(level);
      if (Boolean.getBoolean("physicalrailways.suspensionDual") && age == 160) {
        for (var fixture : fixtures.values()) if (fixture.isValid()) fixture.remove();
        fixtures.clear();
        var pipe = SubLevelPhysicsSystem.get(level).getPipeline();
        pipe.resetVelocity(unit.carrier); pipe.resetVelocity(unit.bogie); pipe.resetVelocity(second.bogie);
        var sample = unit.samples[0];
        if (sample == null) throw new IllegalStateException("No track for dual carriage rerail");
        VehiclePlacement.reraileCarriage(unit, sample);
        if (Boolean.getBoolean("physicalrailways.suspensionLongitudinalFixture")) {
          fixLongitudinal(unit);
          fixLongitudinal(second);
        }
      }
      if (age == 180 || age == 380 || age == 580)
        org.slf4j.LoggerFactory.getLogger("SuspensionBench").info("BENCH_PHASE age={} no manual input requested",age);
      if (age == 380) {
        var pipe=SubLevelPhysicsSystem.get(level).getPipeline();
        var pose=pipe.readPose(unit.carrier,new Pose3d());
        var impulse=new Vector3d(0,unit.carrier.getMassTracker().getMass()*.15,0)
            .rotate(new org.joml.Quaterniond(pose.orientation()).conjugate());
        pipe.applyImpulse(unit.carrier,unit.carrier.getMassTracker().getCenterOfMass(),impulse);
      }
      if (age == 580) {
        level.setBlock(unit.mount.getBlockPos().above(),Blocks.IRON_BLOCK.defaultBlockState(),3);
        unit.carrier.buildMassTracker(); unit.carrier.updateMergedMassData(1);
        SubLevelPhysicsSystem.get(level).getPipeline().onStatsChanged(unit.carrier);
      }
      if (age == 1000 || age == 1200 || age == 1400 || age == 1600 || age == 1800 || age == 2000) {
        // All blocks belong to the existing carrier plot; symmetric load avoids deliberately
        // introducing the angular suspension that this bench has not implemented.
        int layers = age == 1000 || age == 1600 ? 2 : age == 1200 || age == 1800 ? 6 : 0;
        for (int y = 1; y <= 6; y++)
          for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            int loadOffset = Boolean.getBoolean("physicalrailways.suspensionCentered") ? 3 : 0;
            var pos = unit.mount.getBlockPos().offset(x,y,z+loadOffset).immutable();
            var baseline = loadBaseline.computeIfAbsent(pos, level::getBlockState);
            // Payload can occupy only previously empty cells. Never replace/remove the
            // carrier's structural beam or count it as disposable cargo.
            if (!baseline.isAir()) continue;
            level.setBlock(pos, y <= layers ? Blocks.IRON_BLOCK.defaultBlockState() : baseline,3);
          }
        unit.carrier.buildMassTracker(); unit.carrier.updateMergedMassData(1);
        SubLevelPhysicsSystem.get(level).getPipeline().onStatsChanged(unit.carrier);
        org.slf4j.LoggerFactory.getLogger("SuspensionBench").info(
            "BENCH_LOAD age={} layers={} mass={}", age,layers,unit.carrier.getMassTracker().getMass());
      }
      if (Boolean.getBoolean("physicalrailways.suspensionDynamic") && age == 2400) {
        var pipe = SubLevelPhysicsSystem.get(level).getPipeline();
        var targets = second == null ? List.of(unit) : List.of(unit, second);
        var tangent = new Vector3d(unit.samples[0].tangent());
        var bodies = new HashSet<dev.ryanhcode.sable.sublevel.ServerSubLevel>();
        bodies.add(unit.carrier);
        for (var target : targets) {
          target.mount.braking = false;
          target.mount.setChanged();
          bodies.add(target.bogie);
        }
        for (var body : bodies) {
          var pose = pipe.readPose(body,new Pose3d());
          var impulse = new Vector3d(tangent).mul(body.getMassTracker().getMass() * 2)
              .rotate(new org.joml.Quaterniond(pose.orientation()).conjugate());
          pipe.applyImpulse(body,body.getMassTracker().getCenterOfMass(),impulse);
        }
        org.slf4j.LoggerFactory.getLogger("SuspensionBench").info("BENCH_COAST age=2400 commandedDeltaSpeed=2");
      }
      if (Boolean.getBoolean("physicalrailways.suspensionDynamic") && age == 2410) {
        var pipe = SubLevelPhysicsSystem.get(level).getPipeline();
        double speed = pipe.getLinearVelocity(unit.bogie,new Vector3d()).length();
        if (speed < .25) throw new IllegalStateException("Braking trial already stopped before brake");
        unit.mount.braking = true;
        unit.mount.setChanged();
        if (second != null) { second.mount.braking = true; second.mount.setChanged(); }
        org.slf4j.LoggerFactory.getLogger("SuspensionBench").info("BENCH_BRAKE age=2410 speed={}",speed);
      }
      if (unit != null && age >= 120 && age % 2 == 0) { sample(level); sampleIdentities(level); }
      if (second != null && age >= 180 && age % 2 == 0) {
        if (unit.carrier != second.carrier || unit.supports != 2 || second.supports != 2)
          throw new IllegalStateException("Dual bench lost shared carrier or support count");
        boolean expectedElastic = !Boolean.getBoolean("physicalrailways.suspensionRigidControl");
        if (unit.mount.verticalSuspensionBench != expectedElastic
            || second.mount.verticalSuspensionBench != expectedElastic)
          throw new IllegalStateException("Dual bench support mode differs from trial selection");
        var pipe = SubLevelPhysicsSystem.get(level).getPipeline();
        dualRows.add(String.format(Locale.ROOT,"%d,%s,%.9f,%d,%.9f,%.9f,%.9f,%s",
            age,phase(),unit.carrier.getMassTracker().getMass(),unit.supports,
            displacement(unit),displacement(second),pipe.getLinearVelocity(unit.carrier,new Vector3d()).y,
            unit.detached || second.detached));
      }
      if (unit != null && age >= 120 && age % 20 == 0) {
        Files.write(Path.of("suspension-bench-progress.csv"), rows);
        Files.write(Path.of("suspension-substeps-progress.csv"),physicsRows);
        Files.write(Path.of("suspension-pitch-progress.csv"),pitchRows);
        Files.write(Path.of("suspension-identities-progress.csv"),identityRows);
        if (second != null) Files.write(Path.of("suspension-joints-progress.csv"),jointRows);
        if (second != null) Files.write(Path.of("suspension-dual-progress.csv"),dualRows);
        Files.writeString(Path.of("suspension-bench-status.txt"),
            "IN_PROGRESS tick=" + age + " / " + finishTick() + "; observe only; do not drag or pause\n");
      }
      if (age == 800 || age == 2200) {
        // Same-session joint reconstruction only, not a substitute for world reload.
        var saved = new net.minecraft.nbt.CompoundTag();
        SuspensionSettings.write(saved, true, unit.mount.suspensionProfile);
        unit.mount.suspensionProfile = SuspensionSettings.read(saved);
        enable();
        org.slf4j.LoggerFactory.getLogger("SuspensionBench").info("BENCH_REBUILD age={} profile roundtrip and original anchors",age);
      }
      if (age == finishTick()) {
        var path=Path.of("suspension-bench.csv");
        Files.write(path,rows);
        Files.write(Path.of("suspension-substeps.csv"),physicsRows);
        Files.write(Path.of("suspension-pitch.csv"),pitchRows);
        Files.write(Path.of("suspension-identities.csv"),identityRows);
        if (second != null) Files.write(Path.of("suspension-joints.csv"),jointRows);
        if (second != null) Files.write(Path.of("suspension-dual.csv"),dualRows);
        event.getServer().saveEverything(false,true,true);
        done=true;
        Files.writeString(Path.of("suspension-bench-status.txt"),
            "COMPLETE tick=" + age + "; automated sampling finished; manual test not started\n");
        org.slf4j.LoggerFactory.getLogger("SuspensionBench").info("BENCH_DONE samples={} file={}",rows.size()-1,path.toAbsolutePath());
        net.minecraft.client.Minecraft.getInstance().execute(
            () -> net.minecraft.client.Minecraft.getInstance().stop());
      }
    } catch (Exception error) {
      failed=true;
      org.slf4j.LoggerFactory.getLogger("SuspensionBench").error("BENCH_FAILED age={}",age,error);
      try { Files.write(Path.of("suspension-bench-partial.csv"),rows); } catch(Exception ignored) {}
      net.minecraft.client.Minecraft.getInstance().execute(
          () -> net.minecraft.client.Minecraft.getInstance().stop());
    }
  }

  private static void enable() throws Exception {
    var method=VehiclePhysics.class.getDeclaredMethod("connectPivot",VehiclePhysics.Unit.class);
    method.setAccessible(true);
    // Prepare both while server ticking is paused in this fixture callback.
    var targets = second == null ? List.of(unit) : List.of(unit, second);
    if (Boolean.getBoolean("physicalrailways.suspensionPitch") && second == null)
      throw new IllegalStateException("Pitch bench requires two separated supports");
    for (var target : targets) {
      target.mount.verticalSuspensionBench=!Boolean.getBoolean("physicalrailways.suspensionRigidControl");
      target.mount.pitchSuspensionBench=target.mount.verticalSuspensionBench
          && Boolean.getBoolean("physicalrailways.suspensionPitch");
      target.mount.suspensionProfile=unit.mount.suspensionProfile;
      target.mount.setChanged();
    }
    for (var target : targets) {
      target.pivot.remove();
      method.invoke(null,target);
    }
  }

  private static void fixLongitudinal(VehiclePhysics.Unit target) {
    var pipe = SubLevelPhysicsSystem.get(target.bogie.getLevel()).getPipeline();
    var previous = fixtures.remove(target.bogie.getUniqueId());
    if (previous != null && previous.isValid()) previous.remove();
    var pose = pipe.readPose(target.bogie,new Pose3d());
    var world = VehiclePhysics.world(target.bogie,target.localCenter,pose);
    var worldFrame = new org.joml.Quaterniond(pose.orientation())
        .mul(new org.joml.Quaterniond().rotateY(-Math.PI/2));
    var guide = pipe.addConstraint(null,target.bogie,
        new dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration(
            world,target.localCenter,worldFrame,new org.joml.Quaterniond().rotateY(-Math.PI/2),
            EnumSet.of(dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis.LINEAR_X)));
    if (guide == null || !guide.isValid()) throw new IllegalStateException("Fixture joint unavailable");
    guide.setContactsEnabled(false);
    fixtures.put(target.bogie.getUniqueId(),guide);
    org.slf4j.LoggerFactory.getLogger("SuspensionBench").info(
        "BENCH_FIXTURE age={} bogie={} world={} locked=longitudinal_only",age,target.bogie.getUniqueId(),world);
  }

  private static void installSecond(ServerLevel level) {
    var origin = unit.mount.getBlockPos();
    for (int z = 0; z <= 6; z++)
      level.setBlock(origin.offset(0,1,z),Blocks.OAK_PLANKS.defaultBlockState(),3);
    unit.carrier.buildMassTracker(); unit.carrier.updateMergedMassData(1);
    SubLevelPhysicsSystem.get(level).getPipeline().onStatsChanged(unit.carrier);
    var player = FakePlayerFactory.getMinecraft(level);
    player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Content.BOGIE_ITEM.get()));
    var block = origin.offset(0,1,6);
    var hit = new net.minecraft.world.phys.BlockHitResult(
        new net.minecraft.world.phys.Vec3(block.getX()+.5,block.getY(),block.getZ()+.5),
        Direction.DOWN,block,false);
    VehiclePlacement.place(level,new net.minecraft.world.item.context.UseOnContext(
        player,InteractionHand.MAIN_HAND,hit));
    second = VehiclePhysics.cargoUnits(level).stream()
        .filter(u -> u != unit && u.carrier == unit.carrier).findFirst().orElseThrow();
    second.mount.braking=true;
    org.slf4j.LoggerFactory.getLogger("SuspensionBench").info(
        "BENCH_SECOND carrier={} bogie={} mount={}",second.carrier.getUniqueId(),second.bogie.getUniqueId(),second.mount.getBlockPos());
  }

  private static double displacement(VehiclePhysics.Unit target) {
    var pipe=SubLevelPhysicsSystem.get(target.carrier.getLevel()).getPipeline();
    var a=pipe.readPose(target.carrier,new Pose3d());var b=pipe.readPose(target.bogie,new Pose3d());
    var axis=new Vector3d(0,1,0).rotate(target.mount.pivotReference).rotate(a.orientation());
    return VehiclePhysics.world(target.bogie,VerticalSuspension.lower(target),b)
        .sub(VehiclePhysics.world(target.carrier,VerticalSuspension.upper(target),a)).dot(axis);
  }

  private static void resume(ServerLevel level) throws Exception {
    if (age == 20) {
      for (int x = -1; x <= 1; x++) for (int z = -2; z <= 2; z++)
        level.setChunkForced(x, z, true);
      for (var player : level.getServer().getPlayerList().getPlayers())
        player.setGameMode(GameType.SPECTATOR);
    }
    if (unit == null) {
      var restored = VehiclePhysics.cargoUnits(level).stream()
          .filter(u -> u.mount.verticalSuspensionBench)
          .sorted(Comparator.comparing(u -> u.mount.getBlockPos())) .toList();
      int expected = Boolean.getBoolean("physicalrailways.suspensionDual") ? 2 : 1;
      if (restored.size() == expected) {
        unit = restored.getFirst();
        if (expected == 2) second = restored.getLast();
      }
      if (age >= 400 && unit == null) throw new IllegalStateException("Saved suspension did not restore");
    }
    if (Boolean.getBoolean("physicalrailways.suspensionUnloadProbe") && unit != null) {
      var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level);
      if (age == 180) {
        if (second == null || !unit.mount.pitchSuspensionBench || !second.mount.pitchSuspensionBench)
          throw new IllegalStateException("Unload probe requires two restored pitch supports");
        unloadedSupport = dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelSerializer
            .toData(second.bogie,List.of());
        container.removeSubLevel(second.bogie,
            dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason.UNLOADED);
        org.slf4j.LoggerFactory.getLogger("SuspensionBench").info("BENCH_SUPPORT_UNLOADED uuid={}",unloadedSupport.uuid());
      }
      if (age == 190) {
        if (container.getSubLevel(unloadedSupport.uuid()) != null
            || !TrainFaults.blocked(level,unit.carrier.getUniqueId()))
          throw new IllegalStateException("Actual support unload did not persist and hold consist");
        dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelSerializer.fullyLoad(level,unloadedSupport);
      }
      if (age > 190 && second.bogie.isRemoved()) {
        var restored = VehiclePhysics.unit(level,unloadedSupport.uuid());
        if (restored != null && !restored.bogie.isRemoved()) second = restored;
      }
      if (age == 400) {
        if (second.bogie.isRemoved() || TrainFaults.blocked(level,unit.carrier.getUniqueId())
            || !second.mount.pitchSuspensionBench || absentSubsteps == 0
            || unit.pitchSupportDegraded || second.pitchSupportDegraded
            || unit.pitchRecoveryBlend != 0 || second.pitchRecoveryBlend != 0
            || degradedAbsentSubsteps == 0 || recoveredNormalSubsteps == 0)
          throw new IllegalStateException("Support lifecycle did not recover before deadline");
        org.slf4j.LoggerFactory.getLogger("SuspensionBench").info(
            "BENCH_UNLOAD_DONE uuid={} recovered=true absentSubsteps={} degradedAbsentSubsteps={} recoveredNormalSubsteps={}",
            second.bogie.getUniqueId(),absentSubsteps,degradedAbsentSubsteps,recoveredNormalSubsteps);
      }
      if (second.bogie.isRemoved() || TrainFaults.blocked(level,unit.carrier.getUniqueId())) {
        Files.write(Path.of("suspension-lifecycle-progress.csv"),lifecycleRows);
        if (age < 400) return;
      }
    }
    if (unit != null && age % 2 == 0) { sample(level); sampleIdentities(level); }
    if (second != null && age % 2 == 0) {
      if (unit.carrier != second.carrier || unit.supports != 2 || second.supports != 2
          || !second.mount.suspensionProfile.equals(unit.mount.suspensionProfile))
        throw new IllegalStateException("Saved dual carrier/support/profile mismatch");
      boolean expectedPitch = Boolean.getBoolean("physicalrailways.suspensionPitch");
      if (unit.mount.pitchSuspensionBench != expectedPitch
          || second.mount.pitchSuspensionBench != expectedPitch)
        throw new IllegalStateException("Saved pitch mode did not restore");
      var pipe = SubLevelPhysicsSystem.get(level).getPipeline();
      dualRows.add(String.format(Locale.ROOT,"%d,reload,%.9f,%d,%.9f,%.9f,%.9f,%s",
          age,unit.carrier.getMassTracker().getMass(),unit.supports,
          displacement(unit),displacement(second),pipe.getLinearVelocity(unit.carrier,new Vector3d()).y,
          unit.detached || second.detached));
    }
    if (age % 20 == 0) Files.write(Path.of("suspension-reload-progress.csv"), rows);
    if (age == 400) {
      if (Boolean.getBoolean("physicalrailways.suspensionReadinessProbe")) {
        if (readinessHolds == 0 || TrainFaults.blocked(level,unit.carrier.getUniqueId())
            || !unit.mount.pitchSuspensionBench || !second.mount.pitchSuspensionBench)
          throw new IllegalStateException("Readiness hold failed to recover without changing pitch mode");
        org.slf4j.LoggerFactory.getLogger("SuspensionBench").info(
            "BENCH_READINESS_DONE heldTicks={} recovered=true mechanicalRemoval=false",readinessHolds);
      }
      if (unit == null || !unit.mount.suspensionProfile.equals(SuspensionProfile.BENCH))
        throw new IllegalStateException("Saved design did not restore exactly");
      Files.write(Path.of("suspension-reload.csv"), rows);
      Files.write(Path.of("suspension-reload-substeps.csv"), physicsRows);
      Files.write(Path.of("suspension-reload-identities.csv"),identityRows);
      Files.write(Path.of("suspension-reload-pitch.csv"),pitchRows);
      if (Boolean.getBoolean("physicalrailways.suspensionUnloadProbe"))
        Files.write(Path.of("suspension-lifecycle.csv"),lifecycleRows);
      if (second != null) Files.write(Path.of("suspension-reload-dual.csv"),dualRows);
      level.getServer().saveEverything(false, true, true);
      done = true;
      org.slf4j.LoggerFactory.getLogger("SuspensionBench").info(
          "BENCH_RELOAD_DONE samples={} bogie={} profile={}", rows.size()-1,
          unit.bogie.getUniqueId(), unit.mount.suspensionProfile);
      net.minecraft.client.Minecraft.getInstance().execute(
          () -> net.minecraft.client.Minecraft.getInstance().stop());
    }
  }

  private static void sample(ServerLevel level) {
    var pipe=SubLevelPhysicsSystem.get(level).getPipeline();
    var a=pipe.readPose(unit.carrier,new Pose3d()); var b=pipe.readPose(unit.bogie,new Pose3d());
    var axis=new Vector3d(0,1,0).rotate(unit.mount.pivotReference).rotate(a.orientation());
    double displacement=VehiclePhysics.world(unit.bogie,VerticalSuspension.lower(unit),b)
        .sub(VehiclePhysics.world(unit.carrier,VerticalSuspension.upper(unit),a)).dot(axis);
    String phase=phase();
    rows.add(String.format(Locale.ROOT,"%d,%s,%.9f,%.9f,%.9f,%.9f,%.9f,%s",age,phase,
        unit.carrier.getMassTracker().getMass(),displacement,unit.suspensionRate,unit.suspensionForce,
        pipe.getLinearVelocity(unit.carrier,new Vector3d()).y,unit.detached));
  }

  private static String phase() {
    return Boolean.getBoolean("physicalrailways.suspensionResume") ? "reload"
        : age<180?"rigid":age<380?"settle":age<580?"disturbance":age<800?"loaded"
        : age<1000?"rebuilt":age<1200?"medium_load":age<1400?"heavy_load"
        : age<1600?"unloaded":age<1800?"medium_repeat":age<2000?"heavy_repeat"
        : age<2200?"unloaded_repeat"
        : !Boolean.getBoolean("physicalrailways.suspensionDynamic") || age<2400?"unloaded_rebuilt"
        : age<2410?"coasting":"braking";
  }

  private static void sampleIdentities(ServerLevel level) {
    var pipe = SubLevelPhysicsSystem.get(level).getPipeline();
    for (var target : second == null ? List.of(unit) : List.of(unit,second)) {
      var position = VehiclePhysics.world(target.bogie,target.localCenter);
      identityRows.add(String.format(Locale.ROOT,"%d,%s,%s,%d,%s,%.9f,%.9f,%.9f,%.9f,%.9f,%s",
          age,phase(),target.bogie.getUniqueId(),target.mount.getBlockPos().asLong(),
          target.carrier.getUniqueId(),displacement(target),position.x,position.y,position.z,
          pipe.getLinearVelocity(target.bogie,new Vector3d()).length(),target.detached));
    }
  }
}
