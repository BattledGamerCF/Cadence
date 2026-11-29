package dev.cadence.metal.mixin.netprobe;

import dev.cadence.metal.net.NetProbe;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** The net probe's hooks (NetProbe): applied only with -Dcadence.netprobe=true or the file config/cadence-netprobe. */
public final class NetProbeMixinPlugin implements IMixinConfigPlugin {
	private boolean apply;

	@Override
	public void onLoad(String mixinPackage) {
		apply = Boolean.getBoolean("cadence.netprobe") || Files.exists(FabricLoader.getInstance().getConfigDir().resolve("cadence-netprobe"));
		NetProbe.ON = apply;
		if (apply) System.out.println("[cadence] net probe on: logs/cadence-netprobe.log");
	}

	@Override public String getRefMapperConfig() { return null; }
	@Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return apply; }
	@Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
	@Override public List<String> getMixins() { return null; }
	@Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
	@Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
}
