package com.mchorizon.pad;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Jump and launch pads run right here on your own client: the moment you touch one you're
 * launched, no waiting for the server, so everyone gets the same timing whatever their ping.
 * The server sends the settings when you join (mchorizon:gun "pads") and still does the sounds,
 * particles and fall-damage protection. Does nothing until the server sends settings.
 */
public final class PadPhysics {
	private static boolean enabled;
	private static Block jumpCarpet = Blocks.BROWN_CARPET, launchCarpet = Blocks.GREEN_CARPET;
	private static double jumpPower = 1.15, launchUp = 0.55, launchForward = 2.0, launchLift = 0.25;
	private static int launchDelay = 4;

	private static int cooldown, launchIn = -1;
	private static net.minecraft.core.Direction launchDir;

	private PadPhysics() {
	}

	public static void configure(JsonObject o) {
		enabled = !o.has("enabled") || o.get("enabled").getAsBoolean();
		jumpCarpet = block(o, "jumpCarpet", jumpCarpet);
		launchCarpet = block(o, "launchCarpet", launchCarpet);
		if (o.has("jumpPower")) jumpPower = o.get("jumpPower").getAsDouble();
		if (o.has("launchUp")) launchUp = o.get("launchUp").getAsDouble();
		if (o.has("launchForward")) launchForward = o.get("launchForward").getAsDouble();
		if (o.has("launchLift")) launchLift = o.get("launchLift").getAsDouble();
		if (o.has("launchDelay")) launchDelay = Math.max(1, o.get("launchDelay").getAsInt());
	}

	private static Block block(JsonObject o, String key, Block def) {
		if (!o.has(key)) return def;
		Identifier id = Identifier.tryParse(o.get(key).getAsString().toLowerCase(Locale.ROOT));
		if (id == null) return def;
		return BuiltInRegistries.BLOCK.getOptional(id).orElse(def);
	}

	public static void reset() {
		enabled = false;
		cooldown = 0;
		launchIn = -1;
	}

	public static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || !enabled) {
			return;
		}
		if (cooldown > 0) cooldown--;
		if (launchIn > 0 && --launchIn == 0) {
			// second half of a launch: the throw forward
			Vec3 look = p.getLookAngle();
			Vec3 dir = new Vec3(look.x, 0, look.z);
			if (launchDir != null) {
				dir = new Vec3(launchDir.getStepX(), 0, launchDir.getStepZ());   // the pad's arrows decide
			}
			dir = dir.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : dir.normalize();
			p.setDeltaMovement(dir.x * launchForward, Math.max(p.getDeltaMovement().y, 0) + launchLift, dir.z * launchForward);
			launchIn = -1;
		}
		if (cooldown > 0 || p.isSpectator() || p.getAbilities().flying) {
			return;
		}
		Block under = p.level().getBlockState(p.blockPosition()).getBlock();
		if (under == jumpCarpet) {
			Vec3 v = p.getDeltaMovement();
			p.setDeltaMovement(v.x, jumpPower, v.z);
			cooldown = 8;
		} else if (under == launchCarpet) {
			Vec3 v = p.getDeltaMovement();
			p.setDeltaMovement(v.x * 0.3, launchUp, v.z * 0.3);
			launchDir = BoostPadModels.arrow(p.level().getBlockState(BoostPadModels.anchor(p.level(), p.blockPosition(), under).below()));
			launchIn = launchDelay;
			cooldown = 8 + launchDelay;
		}
	}
}
