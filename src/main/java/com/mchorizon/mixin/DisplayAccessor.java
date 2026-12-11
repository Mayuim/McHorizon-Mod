package com.mchorizon.mixin;

import com.mojang.math.Transformation;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lets the Walls client sim set up its own (client-only) block displays. */
@Mixin(Display.class)
public interface DisplayAccessor {
	@Invoker("setTransformation")
	void mchorizon$setTransformation(Transformation transformation);

	@Invoker("setBrightnessOverride")
	void mchorizon$setBrightnessOverride(net.minecraft.util.Brightness brightness);

	@Invoker("setGlowColorOverride")
	void mchorizon$setGlowColorOverride(int color);
}
