package com.mchorizon.avalanche;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mchorizon.mixin.BlockDisplayAccessor;
import com.mchorizon.mixin.DisplayAccessor;
import com.mojang.math.Transformation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Avalanche, drawn by the mod: the server sends where every snowball is each tick and this draws them with
 * client-only block displays, so they glide smoothly however laggy the connection is (the server hides its
 * own copies from players with the mod). Hits are still decided by the server.
 * Messages: {"start":{b1,b2,ax,down,delay}}, {"t":tick,"b":[[id,x,y,z,r,angle,giant],...]}, {"end":true}.
 */
public final class AvalancheView {
	private AvalancheView() {}

	private static final class Ball {
		final Display.BlockDisplay a, b;
		final float size;

		Ball(Display.BlockDisplay a, Display.BlockDisplay b, float size) {
			this.a = a;
			this.b = b;
			this.size = size;
		}
	}

	private static boolean on;
	private static boolean alongX = true;
	private static int down = 1, delay = 1;
	private static BlockState block1 = Blocks.SNOW_BLOCK.defaultBlockState(), block2 = Blocks.POWDER_SNOW.defaultBlockState();
	private static final ArrayDeque<JsonArray> queue = new ArrayDeque<>();
	private static final Map<Integer, Ball> balls = new HashMap<>();
	private static int nextEntityId = -3_000_000;

	/** A message from the server (network thread): handled on the game thread. */
	public static void handle(String json) {
		Minecraft.getInstance().execute(() -> {
			try {
				JsonObject o = JsonParser.parseString(json).getAsJsonObject();
				if (o.has("start")) start(o.getAsJsonObject("start"));
				else if (o.has("end")) reset();
				else if (on && o.has("b")) {
					queue.addLast(o.getAsJsonArray("b"));
					// never fall far behind: drop old ticks
					while (queue.size() > delay + 4) queue.pollFirst();
				}
			} catch (Exception ignored) {
			}
		});
	}

	private static void start(JsonObject s) {
		reset();
		on = true;
		block1 = block(s, "b1", Blocks.SNOW_BLOCK);
		block2 = block(s, "b2", Blocks.POWDER_SNOW);
		alongX = !s.has("ax") || s.get("ax").getAsBoolean();
		down = s.has("down") ? s.get("down").getAsInt() : 1;
		delay = s.has("delay") ? Math.max(0, s.get("delay").getAsInt()) : 1;
	}

	private static BlockState block(JsonObject s, String key, Block fallback) {
		Identifier id = s.has(key) ? Identifier.tryParse(s.get(key).getAsString()) : null;
		return (id == null ? fallback : BuiltInRegistries.BLOCK.getOptional(id).orElse(fallback)).defaultBlockState();
	}

	/** Every client tick: play the next tick from the server (one tick behind, for smoothness). */
	public static void tick(Minecraft mc) {
		if (!on || mc.level == null) return;
		if (queue.size() <= delay) return;
		apply(mc.level, queue.pollFirst());
		// a burst after a lag spike: catch up a tick at a time
		if (queue.size() > delay + 2) apply(mc.level, queue.pollFirst());
	}

	private static void apply(ClientLevel level, JsonArray list) {
		Set<Integer> seen = new HashSet<>();
		for (JsonElement el : list) {
			JsonArray a = el.getAsJsonArray();
			int id = a.get(0).getAsInt();
			double x = a.get(1).getAsDouble(), y = a.get(2).getAsDouble(), z = a.get(3).getAsDouble();
			double r = a.get(4).getAsDouble(), angle = a.get(5).getAsDouble();
			boolean giant = a.get(6).getAsInt() == 1;
			seen.add(id);
			Ball ball = balls.get(id);
			boolean fresh = ball == null;
			if (fresh) {
				float s = (float) (r * 2);
				ball = new Ball(display(level, block1, s, x, y, z), display(level, giant ? block1 : block2, s * 0.93f, x, y, z), s);
				balls.put(id, ball);
			}
			// the same roll as the server: spin around the side axis, the second block turned 45°
			Vector3f axis = alongX ? new Vector3f(0, 0, -down) : new Vector3f(down, 0, 0);
			place(ball.a, new Quaternionf().rotationAxis((float) angle, axis), ball.size, x, y, z, fresh);
			Quaternionf q2 = new Quaternionf().rotationAxis((float) angle + (float) Math.PI / 4, axis);
			q2.rotateY((float) Math.PI / 4);
			place(ball.b, q2, ball.size * 0.93f, x, y, z, fresh);
		}
		Iterator<Map.Entry<Integer, Ball>> it = balls.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, Ball> e = it.next();
			if (seen.contains(e.getKey())) continue;
			remove(level, e.getValue());
			it.remove();
		}
	}

	private static Display.BlockDisplay display(ClientLevel level, BlockState state, float s, double x, double y, double z) {
		Display.BlockDisplay d = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level);
		((BlockDisplayAccessor) d).mchorizon$setBlockState(state);
		((DisplayAccessor) d).mchorizon$setBrightnessOverride(new net.minecraft.util.Brightness(15, 15));
		((DisplayAccessor) d).mchorizon$setTransformation(centered(new Quaternionf(), s));
		d.setId(nextEntityId--);
		d.setPos(x, y, z);
		d.setOldPosAndRot();
		level.addEntity(d);
		return d;
	}

	private static void place(Display.BlockDisplay d, Quaternionf q, float s, double x, double y, double z, boolean fresh) {
		// last position -> new one: the game blends between them every frame, so it glides
		if (!fresh) d.setOldPosAndRot();
		d.setPos(x, y, z);
		if (fresh) d.setOldPosAndRot();
		((DisplayAccessor) d).mchorizon$setTransformation(centered(q, s));
	}

	/** A block of size s rotated by q around its own middle (the same as the server's). */
	private static Transformation centered(Quaternionf q, float s) {
		Vector3f half = new Vector3f(s / 2, s / 2, s / 2);
		q.transform(half);
		return new Transformation(half.negate(), q, new Vector3f(s, s, s), new Quaternionf());
	}

	private static void remove(ClientLevel level, Ball b) {
		if (level == null) return;
		level.removeEntity(b.a.getId(), Entity.RemovalReason.DISCARDED);
		level.removeEntity(b.b.getId(), Entity.RemovalReason.DISCARDED);
	}

	/** The game ended, or the player left: take every snowball away. */
	public static void reset() {
		ClientLevel level = Minecraft.getInstance().level;
		for (Ball b : balls.values()) remove(level, b);
		balls.clear();
		queue.clear();
		on = false;
	}
}
