package com.physicalrailways;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

/**
 * Publishes native identities and drains write-through commands without native carriage execution.
 */
public final class NativeTrainBridge {
  private record Registration(PhysicalTrainProxy train, Set<UUID> members) {}
  private record BogeyMeasurement(VehiclePhysics.Unit unit,
      dev.ryanhcode.sable.companion.math.Pose3d pose, Vector3d center) {}

  private static final Map<ServerLevel, Map<UUID, Registration>> BY_BOGEY = new WeakHashMap<>();
  private static final Map<ServerLevel, Set<UUID>> WARNED = new WeakHashMap<>();
  private static final Map<ServerLevel, Map<UUID, PhysicalTrainProxy>> LIVE = new WeakHashMap<>();
  private record Layout(
      Set<UUID> members, Set<ConsistLayout.Link> links,
      Set<VehiclePhysics.Unit> units,
      Map<UUID, dev.ryanhcode.sable.sublevel.ServerSubLevel> bodies,
      Map<UUID, List<VehiclePhysics.Unit>> byBody, List<UUID> order, long checked) {}
  private static final Map<ServerLevel, Map<UUID, Layout>> LAYOUTS = new WeakHashMap<>();

  public static Map<UUID, Train> nativeOnly(Map<UUID, Train> trains) {
    if (trains.values().stream().noneMatch(PhysicalTrainProxy.class::isInstance)) return trains;
    // Collision queries are hot: use a filtered view, not a copied registry per carriage.
    return Collections.unmodifiableMap(
        com.google.common.collect.Maps.filterValues(
            trains, train -> !(train instanceof PhysicalTrainProxy)));
  }

  static void observe(SubLevelContainer container) {
    container.addObserver(
        new dev.ryanhcode.sable.api.sublevel.SubLevelObserver() {
          @Override
          public void onSubLevelRemoved(
              dev.ryanhcode.sable.sublevel.SubLevel body, SubLevelRemovalReason reason) {
            if (reason != SubLevelRemovalReason.REMOVED
                || !(body.getLevel() instanceof ServerLevel level)) return;
            var data = TrainIdentityData.get(level);
            var before = Map.copyOf(data.ledger.records);
            data.ledger.removed(body.getUniqueId());
            if (!before.equals(data.ledger.records)) data.setDirty();
          }
        });
  }

  static void tick(ServerLevel level) {
    for (var proxy : LIVE.getOrDefault(level, Map.of()).values())
      proxy.controls.consume(level.getGameTime() % 5 == 0);
    TrainSyncMetrics.report(level);
    if (level.getGameTime() % 5 != 0 || SubLevelPhysicsSystem.get(level) == null) return;
    var groups =
        TrainConsists.get(level).groups().stream()
            .filter(
                g ->
                    !g.units().isEmpty()
                        && g.bodies().values().stream()
                            .noneMatch(dev.ryanhcode.sable.sublevel.SubLevel::isRemoved)
                        && g.units().stream()
                            .noneMatch(u -> u.bogie.isRemoved() || u.mount.isRemoved())
                        && CouplerConnections.cargoComplete(level, g.members()))
            .toList();
    var data = TrainIdentityData.get(level);
    var before = Map.copyOf(data.ledger.records);
    var memberships =
        groups.stream()
            .map(
                g ->
                    g.units().stream()
                        .map(u -> u.bogie.getUniqueId())
                        .collect(java.util.stream.Collectors.toUnmodifiableSet()))
            .toList();
    var eligible = new HashSet<Set<UUID>>();
    for (int i = 0; i < groups.size(); i++)
      if (hasConsole(level, groups.get(i))) eligible.add(memberships.get(i));
    // Keep uncontrolled groups in topology reconciliation: a detached unpowered trailer is not
    // an unloaded half of its former train. Only publication requires a primary console.
    var identities = data.ledger.reconcile(memberships, eligible);
    if (!before.equals(data.ledger.records)) data.setDirty();
    var live = LIVE.computeIfAbsent(level, l -> new HashMap<>());
    var seen = new HashSet<UUID>();
    var byBogie = new HashMap<UUID, Registration>();
    var warned = WARNED.computeIfAbsent(level, l -> new HashSet<>());
    warned.retainAll(identities.values());
    for (int i = 0; i < groups.size(); i++) {
      try {
        if (!eligible.contains(memberships.get(i))) continue;
        var id = identities.get(memberships.get(i));
        if (id == null) continue;
        if (TrainFaults.blocked(level, groups.get(i))) {
          if (live.containsKey(id)) {
            seen.add(id);
            var retained = new Registration(live.get(id), memberships.get(i));
            for (var member : retained.members()) byBogie.put(member, retained);
          }
          continue;
        }
        var snapshot = snapshot(level, id, groups.get(i));
        if (snapshot == null) {
          if (warned.add(id))
            org.slf4j.LoggerFactory.getLogger(PhysicalRailways.ID)
                .warn(
                    "[NativeTrainIdentity] query proxy deferred id={}; a linear consist with"
                        + " bogey-supported carriages is required",
                    id);
          continue;
        }
        warned.remove(id);
        seen.add(id);
        var proxy = live.get(id);
        boolean created = proxy == null;
        if (created) {
          proxy = new PhysicalTrainProxy(id);
          live.put(id, proxy);
        }
        if (proxy.currentStation != null && !snapshot.getBoolean("Derailed"))
          snapshot.putUUID("Station", proxy.currentStation);
        snapshot.put("Journey", proxy.journey.capture(groups.get(i), snapshot));
        proxy.controls.bind(level, groups.get(i));
        proxy.apply(snapshot, Create.RAILWAYS.trackNetworks, level.registryAccess());
        proxy.bindCargo(level, groups.get(i));
        var registration = new Registration(proxy, memberships.get(i));
        for (var member : registration.members()) byBogie.put(member, registration);
        var previous = Create.RAILWAYS.trains.get(id);
        if (previous != proxy) {
          if (previous != null)
            throw new IllegalStateException("Physical train identity collision: " + id);
          Create.RAILWAYS.addTrain(proxy);
          org.slf4j.LoggerFactory.getLogger(PhysicalRailways.ID)
              .info(
                  "[NativeTrainIdentity] registered id={} carriages={} dimension={}",
                  id,
                  proxy.carriages.size(),
                  level.dimension().location());
        }
        if (created || level.getGameTime() % 10 == 0) {
          var packet = proxy.snapshotSync.next(snapshot, level.getGameTime(), created);
          if (packet != null)
            PacketDistributor.sendToAllPlayers(new NativeTrainNetwork.Update(packet));
        }
      } catch (RuntimeException error) {
        TrainFaults.fail(level, groups.get(i), "native_publication", error);
        var identity = identities.get(memberships.get(i));
        if (identity != null && live.containsKey(identity)) {
          seen.add(identity);
          var retained = new Registration(live.get(identity), memberships.get(i));
          for (var member : retained.members()) byBogie.put(member, retained);
        }
      }
    }
    for (var id : List.copyOf(live.keySet())) if (!seen.contains(id)) remove(level, live, id);
    BY_BOGEY.put(level, Map.copyOf(byBogie));
    var layouts = LAYOUTS.get(level);
    if (layouts != null) layouts.keySet().retainAll(seen);
  }

  private static boolean hasConsole(ServerLevel level, TrainConsists.Group group) {
    for (var unit : group.units()) {
      var driver = unit.driver;
      if (driver == null
          || driver.isRemoved()
          || driver.getLevel() != level
          || !level.hasChunkAt(driver.getBlockPos())
          || level.getBlockEntity(driver.getBlockPos()) != driver) continue;
      var body = DriverControls.body(driver);
      if (body != null && group.members().contains(body.getUniqueId())) return true;
    }
    return false;
  }

  static void acceptCommands(ServerLevel level) {
    for (var proxy : LIVE.getOrDefault(level, Map.of()).values()) proxy.controls.consume();
  }

  static PhysicalTrainProxy registered(ServerLevel level, TrainConsists.Group group) {
    if (group == null || group.units().isEmpty() || !hasConsole(level, group)) return null;
    var record =
        BY_BOGEY.getOrDefault(level, Map.of()).get(group.units().getFirst().bogie.getUniqueId());
    if (record == null
        || record.members().size() != group.units().size()
        || LIVE.getOrDefault(level, Map.of()).get(record.train().id) != record.train()) return null;
    for (var unit : group.units())
      if (!record.members().contains(unit.bogie.getUniqueId())) return null;
    return record.train();
  }

  static void sync(PhysicalTrainProxy proxy) {
    PacketDistributor.sendToAllPlayers(
        new NativeTrainNetwork.Update(proxy.snapshotSync.force(proxy.snapshot())));
  }

  private static void remove(ServerLevel level, Map<UUID, PhysicalTrainProxy> live, UUID id) {
    var proxy = live.remove(id);
    proxy.clearJourney();
    StationPresence.releaseTrain(level, proxy);
    if (Create.RAILWAYS.trains.get(id) == proxy) Create.RAILWAYS.removeTrain(id);
    var removed = new CompoundTag();
    removed.putUUID("Id", id);
    removed.putBoolean("Removed", true);
    PacketDistributor.sendToAllPlayers(new NativeTrainNetwork.Update(removed));
    org.slf4j.LoggerFactory.getLogger(PhysicalRailways.ID)
        .info("[NativeTrainIdentity] unregistered id={}", id);
  }

  static void unload(ServerLevel level) {
    LAYOUTS.remove(level);
    TrainSyncMetrics.reset(level);
    WARNED.remove(level);
    BY_BOGEY.remove(level);
    var live = LIVE.remove(level);
    if (live != null) for (var id : List.copyOf(live.keySet())) remove(level, live, id);
  }

  static void login(net.minecraft.server.level.ServerPlayer player) {
    for (var live : LIVE.values())
      for (var proxy : live.values()) {
        var baseline = proxy.snapshotSync.baseline();
        if (baseline != null)
          PacketDistributor.sendToPlayer(player, new NativeTrainNetwork.Update(baseline));
        PacketDistributor.sendToPlayer(
            player, new NativeTrainNetwork.Update(proxy.signals.packet()));
      }
  }

  private static CompoundTag snapshot(ServerLevel level, UUID id, TrainConsists.Group group) {
    var layout = layout(level, id, group);
    if (layout.order == null) return null;
    var byBody = layout.byBody;
    var order = layout.order;
    var centers = new HashMap<UUID, Vector3d>();
    for (var body : group.bodies().values())
      centers.put(body.getUniqueId(), body.boundingBox().center(new Vector3d()));
    return measure(level, id, group, byBody, order, centers);
  }

  private static Layout layout(ServerLevel level, UUID id, TrainConsists.Group group) {
    var cache = LAYOUTS.computeIfAbsent(level, ignored -> new HashMap<>());
    var links = new HashSet<ConsistLayout.Link>();
    for (var link : group.links())
      links.add(new ConsistLayout.Link(link.a().getUniqueId(), link.b().getUniqueId()));
    var old = cache.get(id);
    long now = level.getGameTime();
    if (old != null && now >= old.checked && now - old.checked < 200
        && old.members.equals(group.members()) && old.links.equals(links)
        && old.bodies.equals(group.bodies()) && old.units.size() == group.units().size()
        && old.units.containsAll(group.units())) return old;
    var byBody = new HashMap<UUID, List<VehiclePhysics.Unit>>();
    for (var u : group.units())
      byBody.computeIfAbsent(u.carrier.getUniqueId(), k -> new ArrayList<>()).add(u);
    byBody.replaceAll((body, units) -> List.copyOf(units));
    var result = new Layout(Set.copyOf(group.members()), Set.copyOf(links),
        Set.copyOf(group.units()), Map.copyOf(group.bodies()), Map.copyOf(byBody),
        ConsistLayout.order(group.members(), links), now);
    cache.put(id, result);
    return result;
  }

  private static CompoundTag measure(ServerLevel level, UUID id, TrainConsists.Group group,
      Map<UUID, List<VehiclePhysics.Unit>> byBody, List<UUID> order, Map<UUID, Vector3d> centers) {
    var tag = new CompoundTag();
    tag.putUUID("Id", id);
    var driver = group.units().getFirst().driver;
    tag.putString("Name", driver == null ? "" : driver.trainName());
    if (driver != null) {
      tag.putString("Icon", driver.trainIcon.toString());
      tag.putBoolean("HasController", true);
      tag.putInt("MapColor", driver.trainMapColor);
      tag.putDouble("Throttle", driver.schedule.throttle());
    }
    var owner = driver == null ? TrainOwner.UNKNOWN : driver.trainOwner();
    if (owner.known()) {
      tag.putUUID("Owner", owner.id());
      tag.putString("OwnerName", owner.name());
    }
    tag.putString("Dimension", level.dimension().location().toString());
    var carriages = new ListTag();
    UUID graph = null;
    boolean detached = false;
    double totalLength = 0, speed = 0;
    Vector3d lastBack = null;
    for (int index = 0; index < order.size(); index++) {
      var bodyId = order.get(index);
      var units = byBody.getOrDefault(bodyId, List.of());
      var body = group.bodies().get(bodyId);
      var center = centers.get(bodyId);
      var axis = new Vector3d(0, 0, 1).rotate(body.logicalPose().orientation());
      if (order.size() > 1) {
        var direction =
            index == 0
                ? new Vector3d(center).sub(centers.get(order.get(1)))
                : new Vector3d(centers.get(order.get(index - 1))).sub(center);
        if (direction.lengthSquared() > 1e-8 && axis.dot(direction) < 0) axis.negate();
      }
      var forward = axis;
      // Only the two extremal supports enter the query snapshot. Measure each support
      // once instead of performing native pose reads inside a sorting comparator.
      BogeyMeasurement front = null, rear = null;
      double frontRank = 0, rearRank = 0;
      for (var unit : units) {
        var pose = SubLevelPhysicsSystem.get(level).getPipeline()
            .readPose(unit.bogie, new dev.ryanhcode.sable.companion.math.Pose3d());
        var measurement = new BogeyMeasurement(unit, pose,
            VehiclePhysics.world(unit.bogie, unit.localCenter, pose));
        double rank = measurement.center.dot(forward);
        // Stable sorting previously picked the first maximum and the last minimum.
        if (front == null || Double.compare(rank, frontRank) > 0) {
          front = measurement;
          frontRank = rank;
        }
        if (rear == null || Double.compare(rank, rearRank) <= 0) {
          rear = measurement;
          rearRank = rank;
        }
      }
      var part = new CompoundTag();
      part.putUUID("Body", bodyId);
      if (front != null) {
        part.put("Front", bogey(front, forward));
        if (units.size() > 1) part.put("Rear", bogey(rear, forward));
      } else return null;
      for (var u : units) {
        detached |= u.detached;
        for (var sample : u.samples) {
          if (sample == null) {
            detached = true;
            continue;
          }
          if (graph == null) graph = sample.path().graph();
          else if (!graph.equals(sample.path().graph())) detached = true;
        }
      }
      var boxes = new ArrayList<dev.ryanhcode.sable.companion.math.BoundingBox3dc>();
      boxes.add(body.boundingBox());
      for (var unit : units) boxes.add(unit.bogie.boundingBox());
      double low = Double.POSITIVE_INFINITY, high = -low;
      for (var bounds : boxes)
        for (double x : new double[] {bounds.minX(), bounds.maxX()})
          for (double y : new double[] {bounds.minY(), bounds.maxY()})
            for (double z : new double[] {bounds.minZ(), bounds.maxZ()}) {
              double d = new Vector3d(x, y, z).sub(center).dot(forward);
              low = Math.min(low, d);
              high = Math.max(high, d);
            }
      var ahead = new Vector3d(center).fma(high, forward);
      var back = new Vector3d(center).fma(low, forward);
      vector(part, "Ahead", ahead);
      vector(part, "Back", back);
      totalLength += high - low;
      if (lastBack != null) totalLength += lastBack.distance(ahead);
      lastBack = back;
      if (index == 0)
        speed =
            SubLevelPhysicsSystem.get(level)
                .getPipeline()
                .getLinearVelocity(body, new Vector3d())
                .dot(forward);
      carriages.add(part);
    }
    if (graph != null && !detached) tag.putUUID("Graph", graph);
    tag.putBoolean("Derailed", detached || graph == null);
    tag.putDouble("Speed", speed);
    tag.putInt("Length", (int) Math.ceil(totalLength));
    tag.put("Carriages", carriages);
    return tag;
  }

  private static CompoundTag bogey(BogeyMeasurement measurement, Vector3d forward) {
    var unit = measurement.unit;
    var tag = new CompoundTag();
    tag.putInt("Variant", unit.mount.variant.ordinal());
    tag.putString("Support", unit.bogie.getUniqueId().toString());
    vector(tag, "Center", measurement.center);
    var a = VehiclePhysics.world(unit.bogie, unit.axle(0), measurement.pose);
    var b = VehiclePhysics.world(unit.bogie, unit.axle(1), measurement.pose);
    int first = new Vector3d(a).sub(b).dot(forward) >= 0 ? 0 : 1;
    for (int i = 0; i < 2; i++) {
      var sample = unit.samples[i == 0 ? first : 1 - first];
      var point = new CompoundTag();
      if (sample != null && !unit.detached) {
        var path = sample.path();
        boolean reverse = sample.tangent().dot(forward) < 0;
        point.putInt("From", reverse ? path.b() : path.a());
        point.putInt("To", reverse ? path.a() : path.b());
        point.putDouble(
            "Offset", (reverse ? 1 - sample.t() : sample.t()) * path.edge().getLength());
      }
      tag.put("P" + i, point);
    }
    return tag;
  }

  private static void vector(CompoundTag tag, String key, Vector3d value) {
    var vector = new CompoundTag();
    vector.putDouble("X", value.x);
    vector.putDouble("Y", value.y);
    vector.putDouble("Z", value.z);
    tag.put(key, vector);
  }

  private NativeTrainBridge() {}
}
