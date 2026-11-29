package dev.cadence.metal.mixin.netprobe;

import dev.cadence.metal.net.NetProbe;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** NetProbe: each frame (runTick) and each client tick. */
@Mixin(Minecraft.class)
abstract class ProbeClientMixin {
	@Inject(method = "runTick", at = @At("HEAD"))
	private void cadence$frameStart(boolean advance, CallbackInfo ci) {
		NetProbe.frameStart();
	}

	@Inject(method = "runTick", at = @At("RETURN"))
	private void cadence$frameEnd(boolean advance, CallbackInfo ci) {
		NetProbe.frameEnd();
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void cadence$tickStart(CallbackInfo ci) {
		NetProbe.tickStart();
	}

	@Inject(method = "tick", at = @At("RETURN"))
	private void cadence$tickEnd(CallbackInfo ci) {
		NetProbe.tickEnd();
	}
}
