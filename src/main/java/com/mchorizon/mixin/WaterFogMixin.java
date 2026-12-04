package com.mchorizon.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.WaterFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clear water: underwater fog is pushed far out, so you can see across the water
 * almost as far as on land (it still has its blue tint).
 */
@Mixin(WaterFogEnvironment.class)
public class WaterFogMixin {
    @Inject(method = "setupFog", at = @At("TAIL"))
    private void mchorizon$clearWater(CallbackInfo ci, @Local(argsOnly = true) FogData data) {
        data.environmentalStart = 24.0F;
        data.environmentalEnd = Math.max(data.environmentalEnd, 192.0F);
    }
}
