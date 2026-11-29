package dev.cadence.metal.mixin.netprobe;

import dev.cadence.metal.net.NetProbe;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** NetProbe: packets arriving from a server, and the client's own leaving (the integrated server's side is skipped). */
@Mixin(Connection.class)
abstract class ProbeConnectionMixin {
	private boolean cadence$client() {
		return ((Connection) (Object) this).getReceiving() == PacketFlow.CLIENTBOUND;
	}

	@Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"))
	private void cadence$arrived(ChannelHandlerContext ctx, Packet<?> packet, CallbackInfo ci) {
		if (cadence$client()) NetProbe.arrived(packet);
	}

	@Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"))
	private void cadence$send(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
		if (cadence$client()) NetProbe.sending(packet, flush);
	}

	@Inject(method = "doSendPacket", at = @At("HEAD"))
	private void cadence$written(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
		if (cadence$client()) NetProbe.written();
	}
}
