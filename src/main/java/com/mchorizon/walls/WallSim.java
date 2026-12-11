package com.mchorizon.walls;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mchorizon.mixin.BlockDisplayAccessor;
import com.mchorizon.mixin.DisplayAccessor;
import com.mojang.math.Transformation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Walls, played on your own client. MCEvents still decides the walls and sends a tick-stamped timeline
 * (mchorizon:walls, see PROTOCOL.md); this plays it back a few ticks behind (so nothing arrives late) and does
 * everything you feel locally: the smooth sliding walls (client-only block displays), the collision (client-only
 * barrier blocks) and the knockback. No rubberbanding: what you see is exactly what hits you.
 */
public final class WallSim {

	private static final class Wall {
		final int id, dir, mul;
		int plane, hold, age;
		boolean[][] solid;
		BlockState block;
		String special;
		int glow = -1;
		boolean flash;
		final List<Display.BlockDisplay> shown = new ArrayList<>();
		final List<int[]> runs = new ArrayList<>();   // col, base row, length

		Wall(int id, int dir, int mul) {
			this.id = id;
			this.dir = dir;
			this.mul = mul;
		}
	}

	private static boolean active;
	private static boolean axisX;
	private static int axisMin, axisMax, crossMin, floorY, width, height, thick, riseTicks, delay = 3;
	private static double kb = 1.0, frac;
	private static int localTick, appliedTick, phantomTicks, knockCooldown;
	private static final Map<Integer, JsonObject> buffer = new HashMap<>();
	private static final Map<Integer, Wall> walls = new LinkedHashMap<>();
	private static final Set<BlockPos> barriers = new HashSet<>();
	private static int nextEntityId = -2_000_000;

	private WallSim() {
	}

	public static void handle(String json) {
		JsonObject o;
		try {
			o = JsonParser.parseString(json).getAsJsonObject();
		} catch (Exception e) {
			return;
		}
		Minecraft.getInstance().execute(() -> handle(o));
	}

	private static void handle(JsonObject o) {
		if (o.has("start")) {
			reset();
			JsonObject g = o.getAsJsonObject("start");
			axisX = g.get("axisX").getAsBoolean();
			axisMin = g.get("axisMin").getAsInt();
			axisMax = g.get("axisMax").getAsInt();
			crossMin = g.get("crossMin").getAsInt();
			floorY = g.get("floorY").getAsInt();
			width = g.get("width").getAsInt();
			height = g.get("height").getAsInt();
			thick = g.get("thick").getAsInt();
			riseTicks = g.has("rise") ? g.get("rise").getAsInt() : 15;
			delay = g.has("delay") ? Math.max(1, g.get("delay").getAsInt()) : 3;
			active = true;
			return;
		}
		if (o.has("end")) {
			reset();
			return;
		}
		if (active && o.has("t")) buffer.put(o.get("t").getAsInt(), o);
	}

	public static void reset() {
		ClientLevel level = Minecraft.getInstance().level;
		for (Wall w : walls.values()) removeShown(w);
		walls.clear();
		if (level != null) {
			for (BlockPos p : barriers) if (level.getBlockState(p).is(Blocks.BARRIER)) level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
		}
		barriers.clear();
		buffer.clear();
		active = false;
		localTick = 0;
		appliedTick = 0;
		phantomTicks = 0;
		knockCooldown = 0;
		kb = 1.0;
		frac = 0;
	}

	public static void tick(Minecraft mc) {
		if (!active || mc.level == null || mc.player == null) return;
		localTick++;
		// play the timeline `delay` ticks behind; catch up at most 2 ticks per frame tick, wait if a tick hasn't arrived
		int target = localTick - delay;
		int steps = 0;
		while (appliedTick < target && steps < 2) {
			JsonObject next = buffer.remove(appliedTick + 1);
			if (next == null) {
				if (target - appliedTick > 40) {
					appliedTick++;          // a tick got lost: skip it instead of freezing forever
					continue;
				}
				break;
			}
			appliedTick++;
			apply(next);
			steps++;
		}
		if (localTick - appliedTick > delay + 4 && buffer.containsKey(appliedTick + 1)) localTick--;   // we fell behind: slow our clock a little
		updateBarriers(mc);
		updateShown(mc);
		knockback(mc);
	}

	private static void apply(JsonObject t) {
		phantomTicks++;
		for (Wall w : walls.values()) {
			if (w.hold > 0) w.hold--;
			w.age++;
		}
		frac = t.has("f") ? t.get("f").getAsDouble() : 0;
		JsonArray ops = t.getAsJsonArray("ops");
		if (ops == null) return;
		for (JsonElement e : ops) {
			JsonObject op = e.getAsJsonObject();
			if (op.has("sp")) spawn(op.getAsJsonObject("sp"));
			if (op.has("rm")) {
				Wall w = walls.remove(op.get("rm").getAsInt());
				if (w != null) removeShown(w);
			}
			if (op.has("pl")) {
				for (Map.Entry<String, JsonElement> en : op.getAsJsonObject("pl").entrySet()) {
					Wall w = walls.get(Integer.parseInt(en.getKey()));
					if (w != null) w.plane = en.getValue().getAsInt();
				}
			}
			if (op.has("sh")) {
				JsonObject sh = op.getAsJsonObject("sh");
				Wall w = walls.get(sh.get("id").getAsInt());
				if (w != null) {
					w.solid = rows(sh.getAsJsonArray("rows"));
					w.flash = false;
					removeShown(w);
					spawnShown(w);
				}
			}
			if (op.has("fl")) {
				Wall w = walls.get(op.get("fl").getAsInt());
				if (w != null) w.flash = true;
			}
			if (op.has("kb")) kb = op.get("kb").getAsDouble();
		}
	}

	private static boolean[][] rows(JsonArray a) {
		boolean[][] s = new boolean[height][width];
		for (int r = 0; r < Math.min(height, a.size()); r++) {
			String row = a.get(r).getAsString();
			for (int c = 0; c < Math.min(width, row.length()); c++) s[r][c] = row.charAt(c) == '1';
		}
		return s;
	}

	private static void spawn(JsonObject o) {
		Wall w = new Wall(o.get("id").getAsInt(), o.get("dir").getAsInt(), o.has("mul") ? o.get("mul").getAsInt() : 1);
		w.plane = o.get("plane").getAsInt();
		w.hold = o.has("hold") ? o.get("hold").getAsInt() : 0;
		w.solid = rows(o.getAsJsonArray("rows"));
		Identifier id = Identifier.tryParse(o.has("block") ? o.get("block").getAsString() : "minecraft:lime_concrete");
		Block b = id == null ? Blocks.LIME_CONCRETE : BuiltInRegistries.BLOCK.getOptional(id).orElse(Blocks.LIME_CONCRETE);
		w.block = b.defaultBlockState();
		if (o.has("special")) w.special = o.get("special").getAsString();
		if (o.has("glow")) w.glow = o.get("glow").getAsInt();
		walls.put(w.id, w);
		spawnShown(w);
	}

	// ------------------------------------------------------------------ visuals (client-only block displays)

	private static void spawnShown(Wall w) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return;
		w.runs.clear();
		for (int c = 0; c < width; c++) {
			int row = 0;
			while (row < height) {
				if (!w.solid[row][c]) { row++; continue; }
				int start = row;
				while (row < height && w.solid[row][c]) row++;
				int run = row - start;
				Display.BlockDisplay d = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level);
				((BlockDisplayAccessor) d).mchorizon$setBlockState(w.block);
				Vector3f scale = axisX ? new Vector3f(thick, run, 1) : new Vector3f(1, run, thick);
				((DisplayAccessor) d).mchorizon$setTransformation(new Transformation(new Vector3f(), null, scale, null));
				((DisplayAccessor) d).mchorizon$setBrightnessOverride(new net.minecraft.util.Brightness(15, 15));
				if (w.glow >= 0) {
					d.setGlowingTag(true);
					((DisplayAccessor) d).mchorizon$setGlowColorOverride(w.glow);
				}
				d.setId(nextEntityId--);
				double[] pos = shownAt(w, c, start);
				d.setPos(pos[0], pos[1], pos[2]);
				d.setOldPosAndRot();
				level.addEntity(d);
				w.shown.add(d);
				w.runs.add(new int[]{c, start, run});
			}
		}
	}

	private static void removeShown(Wall w) {
		ClientLevel level = Minecraft.getInstance().level;
		for (Display.BlockDisplay d : w.shown) {
			if (level != null) level.removeEntity(d.getId(), Entity.RemovalReason.DISCARDED);
		}
		w.shown.clear();
		w.runs.clear();
	}

	/** How far a moving wall has slid toward its next block (the server's step progress), in blocks. */
	private static double slide(Wall w) {
		if (w.hold > 0) return 0;
		return Math.max(0, Math.min(w.mul - 0.001, frac * w.mul));
	}

	private static double[] shownAt(Wall w, int col, int base) {
		double back = Math.min(w.plane, w.plane - (thick - 1) * w.dir) + slide(w) * w.dir;
		double cross = crossMin + col, y = floorY + 1 + base;
		// rising out of the floor for the first rise ticks
		if (riseTicks > 2 && w.age < riseTicks) {
			double k = Math.max(0, Math.min(1, (w.age - 2) / (double) Math.max(1, riseTicks - 2)));
			y -= (height + 0.2) * (1 - k);
		}
		return axisX ? new double[]{back, y, cross} : new double[]{cross, y, back};
	}

	private static void updateShown(Minecraft mc) {
		BlockState glass = Blocks.LIGHT_GRAY_STAINED_GLASS.defaultBlockState(), white = Blocks.WHITE_CONCRETE.defaultBlockState();
		for (Wall w : walls.values()) {
			BlockState want = w.flash ? white
					: ("PHANTOM".equals(w.special) && w.hold <= 0 && (phantomTicks / 10) % 3 == 2) ? glass : w.block;
			for (int i = 0; i < w.shown.size(); i++) {
				Display.BlockDisplay d = w.shown.get(i);
				int[] run = w.runs.get(i);
				double[] p = shownAt(w, run[0], run[1]);
				d.setPos(p[0], p[1], p[2]);
				if (d.getBlockState() != want) ((BlockDisplayAccessor) d).mchorizon$setBlockState(want);
			}
		}
	}

	// ------------------------------------------------------------------ collision (client-only barriers)

	private static void updateBarriers(Minecraft mc) {
		ClientLevel level = mc.level;
		LocalPlayer me = mc.player;
		Set<BlockPos> want = new HashSet<>();
		for (Wall w : walls.values()) {
			for (int row = 0; row < height; row++) {
				for (int c = 0; c < width; c++) {
					if (!w.solid[row][c]) continue;
					for (int k = 0; k < thick; k++) {
						int a = w.plane - k * w.dir, cross = crossMin + c, y = floorY + 1 + row;
						if (a < axisMin || a > axisMax) continue;
						want.add(axisX ? new BlockPos(a, y, cross) : new BlockPos(cross, y, a));
					}
				}
			}
		}
		for (Iterator<BlockPos> it = barriers.iterator(); it.hasNext(); ) {
			BlockPos p = it.next();
			if (want.contains(p)) continue;
			if (level.getBlockState(p).is(Blocks.BARRIER)) level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
			it.remove();
		}
		if (me.isSpectator()) return;
		AABB body = me.getBoundingBox().inflate(0.05, 0, 0.05).setMinY(me.getBoundingBox().minY + 0.1);
		for (BlockPos p : want) {
			if (barriers.contains(p)) continue;
			if (!level.getBlockState(p).isAir()) continue;
			if (body.intersects(new AABB(p))) continue;      // never inside you: placed once you've moved off
			level.setBlockAndUpdate(p, Blocks.BARRIER.defaultBlockState());
			barriers.add(p);
		}
	}

	// ------------------------------------------------------------------ knockback (same rule as the server's)

	private static void knockback(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p.isSpectator() || p.getAbilities().flying) return;
		if (knockCooldown > 0) knockCooldown--;
		double a = axisX ? p.getX() : p.getZ();
		double cross = axisX ? p.getZ() : p.getX();
		double halfWidth = Math.max(0.1, p.getBbWidth() / 2 - 0.05), tall = p.getBbHeight();
		for (Wall w : walls.values()) {
			double s = slide(w) * w.dir;
			double lo = Math.min(w.plane, w.plane - (thick - 1) * w.dir) + s, hi = Math.max(w.plane, w.plane - (thick - 1) * w.dir) + s;
			if (a + 0.3 <= lo || a - 0.3 >= hi + 1) continue;
			if (!hits(w, cross, p.getY(), tall, halfWidth)) continue;
			p.setDeltaMovement(axisX ? w.dir * kb : 0, 0.35, axisX ? 0 : w.dir * kb);
			if (knockCooldown <= 0) {
				p.playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1f, 0.6f);
				knockCooldown = 30;
			}
			break;
		}
	}

	private static boolean hits(Wall w, double cross, double y, double tall, double halfWidth) {
		int c1 = (int) Math.floor(cross - halfWidth) - crossMin, c2 = (int) Math.floor(cross + halfWidth) - crossMin;
		int r1 = (int) Math.floor(y + 0.46 * tall / 1.8) - (floorY + 1), r2 = (int) Math.floor(y + tall - 0.1) - (floorY + 1);
		for (int r = Math.max(0, r1); r <= Math.min(height - 1, r2); r++) {
			for (int c = Math.max(0, c1); c <= Math.min(width - 1, c2); c++) {
				if (w.solid[r][c]) return true;
			}
		}
		return false;
	}
}
