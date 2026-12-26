package com.physicalrailways;

import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Native AddTrainPacket decodes an ordinary Train; proxy snapshots preserve the query-only type.
 */
public final class NativeTrainNetwork {
  static final int SIGNAL_BATCH_LIMIT = 16;
  static final long SIGNAL_BATCH_BYTES = 256 * 1024;
  static Consumer<CompoundTag> client = tag -> {};

  /** Complete per-train frames; batching never changes revision or baseline semantics. */
  static final class SignalBatch {
    private final net.minecraft.nbt.ListTag frames = new net.minecraft.nbt.ListTag();
    private final Consumer<CompoundTag> send;
    private long bytes;

    SignalBatch(Consumer<CompoundTag> send) {
      this.send = send;
    }

    void add(CompoundTag frame) {
      long size = NbtWireSize.packet(frame);
      if (!frames.isEmpty() && (frames.size() >= SIGNAL_BATCH_LIMIT
          || bytes + size > SIGNAL_BATCH_BYTES)) flush();
      frames.add(frame);
      bytes += size;
    }

    void flush() {
      if (frames.isEmpty()) return;
      var packet = new CompoundTag();
      packet.put("SignalFrames", frames.copy());
      send.accept(packet);
      frames.clear();
      bytes = 0;
    }
  }

  static void receive(CompoundTag packet) {
    if (!packet.contains("SignalFrames")) {
      client.accept(packet);
      return;
    }
    var frames = packet.getList("SignalFrames", net.minecraft.nbt.Tag.TAG_COMPOUND);
    if (frames.size() > SIGNAL_BATCH_LIMIT) throw new IllegalArgumentException("Signal batch too large");
    for (var frame : frames) {
      var tag = (CompoundTag) frame;
      if (!tag.getBoolean("SignalOnly") || !tag.hasUUID("Id"))
        throw new IllegalArgumentException("Invalid signal batch entry");
    }
    for (var frame : frames) client.accept((CompoundTag) frame);
  }

  public record Update(CompoundTag data) implements CustomPacketPayload {
    static final Type<Update> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(PhysicalRailways.ID, "train_identity"));
    static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC =
        StreamCodec.of(
            (b, value) -> {
              int start = b.writerIndex();
              b.writeNbt(value.data);
              TrainSyncMetrics.encoded(value.data, b.writerIndex() - start);
            },
            b -> new Update(java.util.Objects.requireNonNull(b.readNbt())));

    @Override
    public Type<Update> type() {
      return TYPE;
    }
  }

  static void register(RegisterPayloadHandlersEvent event) {
    event
        .registrar("4")
        .playToClient(
            Update.TYPE,
            Update.CODEC,
            (packet, context) -> context.enqueueWork(() -> receive(packet.data)));
  }

  private NativeTrainNetwork() {}
}
