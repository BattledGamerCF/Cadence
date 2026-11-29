package dev.cadence.metal.mixin.netprobe;

import dev.cadence.metal.net.NetProbe;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** NetProbe: a server packet queued for the render thread (made on the network thread), then handled there, in order. */
@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
abstract class ProbePacketMixin {
	@Shadow @Final private PacketListener listener;
	@Shadow @Final private Packet<?> packet;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void cadence$queued(CallbackInfo ci) {
		if (this.listener.flow() == PacketFlow.CLIENTBOUND) NetProbe.queued();
	}

	@Inject(method = "handle", at = @At("HEAD"))
	private void cadence$handleStart(CallbackInfo ci) {
		if (this.listener.flow() == PacketFlow.CLIENTBOUND) NetProbe.handleStart(this.packet);
	}

	@Inject(method = "handle", at = @At("RETURN"))
	private void cadence$handleEnd(CallbackInfo ci) {
		if (this.listener.flow() == PacketFlow.CLIENTBOUND) NetProbe.handleEnd();
	}
}
