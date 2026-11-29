package dev.cadence.metal.mixin.netprobe;

import dev.cadence.metal.net.NetProbe;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** NetProbe: render-thread time in the sound system (the Apple sound engine runs under these). */
@Mixin(SoundManager.class)
abstract class ProbeSoundMixin {
	@Inject(method = "tick", at = @At("HEAD"))
	private void cadence$tickStart(boolean paused, CallbackInfo ci) {
		NetProbe.soundStart();
	}

	@Inject(method = "tick", at = @At("RETURN"))
	private void cadence$tickEnd(boolean paused, CallbackInfo ci) {
		NetProbe.soundEnd("tick");
	}

	@Inject(method = "play", at = @At("HEAD"))
	private void cadence$playStart(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
		NetProbe.soundStart();
	}

	@Inject(method = "play", at = @At("RETURN"))
	private void cadence$playEnd(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
		NetProbe.soundEnd("play");
	}
}
