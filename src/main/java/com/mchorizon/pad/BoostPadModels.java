package com.mchorizon.pad;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.function.Predicate;

/**
 * MCC-style 3x3 boost pads. The server's resource pack gives each pad carpet (magenta = speed,
 * brown = jump, green = launch) its normal 1x1 pad on top, plus 9 hidden "big pad" tiles (tint
 * index 0..8, flat at the bottom). When pads are laid out in a 3x3 (or 6x6, 9x9...) square, this
 * swaps the 1x1 top for the right tile, so the whole square shows one big pad with a border.
 * Players without the mod just see the 1x1 pads.
 */
public final class BoostPadModels {
	public static final Set<Block> PADS = Set.of(Blocks.MAGENTA_CARPET, Blocks.BROWN_CARPET, Blocks.GREEN_CARPET);
	private static final int MAX_SCAN = 12;
	private static final float TOP = 1F / 16F;

	private BoostPadModels() {
	}

	public static void register() {
		ModelLoadingPlugin.register(ctx -> ctx.modifyBlockModelAfterBake().register((model, context) ->
				PADS.contains(context.state().getBlock()) ? new PadModel(model) : model));
	}

	/**
	 * Which way the pad's arrows point, as quarter turns clockwise from south (0 = south, 1 = west,
	 * 2 = north, 3 = east). Set by a glazed terracotta under the pad: the arrows point the way you
	 * were looking when you placed it. No terracotta = south.
	 */
	public static int turns(BlockAndTintGetter view, BlockPos pos) {
		Direction d = arrow(view.getBlockState(pos.below()));
		return d == null ? 0 : switch (d) {
			case WEST -> 1;
			case NORTH -> 2;
			case EAST -> 3;
			default -> 0;
		};
	}

	/**
	 * The block whose terracotta decides a pad's direction: for a big 3x3 pad its middle carpet
	 * (so all 9 pieces always turn together), otherwise the carpet itself.
	 */
	public static BlockPos anchor(BlockAndTintGetter view, BlockPos pos, Block block) {
		int grid = tile(view, pos, block);
		if (grid < 0) {
			return pos;
		}
		return pos.offset(1 - grid % 3, 0, 1 - grid / 3);
	}

	/** The direction a glazed terracotta under a pad points the pad (null if it isn't one). */
	public static @Nullable Direction arrow(BlockState below) {
		if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(below.getBlock()).getPath().endsWith("_glazed_terracotta")
				|| !below.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)) {
			return null;
		}
		// glazed terracotta faces the player who placed it, so the opposite is where they were looking
		return below.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING).getOpposite();
	}

	/** Which big-pad tile this block shows (0..8, row by row from the north-west corner), or -1 for the normal 1x1 pad. */
	static int tile(BlockAndTintGetter view, BlockPos pos, Block block) {
		int west = run(view, pos, block, Direction.WEST), east = run(view, pos, block, Direction.EAST);
		int north = run(view, pos, block, Direction.NORTH), south = run(view, pos, block, Direction.SOUTH);
		int w = west + 1 + east, h = north + 1 + south;
		if (w < 3 || h < 3 || w % 3 != 0 || h % 3 != 0) {
			return -1;
		}
		return (north % 3) * 3 + (west % 3);
	}

	private static int run(BlockAndTintGetter view, BlockPos pos, Block block, Direction dir) {
		int n = 0;
		BlockPos.MutableBlockPos p = pos.mutable();
		while (n < MAX_SCAN) {
			p.move(dir);
			if (view.getBlockState(p).getBlock() != block) {
				break;
			}
			n++;
		}
		return n;
	}

	private static final class PadModel extends WrapperBlockStateModel {
		PadModel(BlockStateModel wrapped) {
			super(wrapped);
		}

		@Override
		public void emitQuads(QuadEmitter emitter, BlockAndTintGetter view, BlockPos pos, BlockState state, RandomSource random,
				Predicate<@Nullable Direction> cullTest) {
			int grid = tile(view, pos, state.getBlock());
			int k = turns(view, anchor(view, pos, state.getBlock()));
			int tile = grid;
			if (grid >= 0 && k > 0) {
				// the big picture turns as a whole: this spot shows the tile that turned into it
				int gx = grid % 3, gz = grid / 3;
				for (int i = 0; i < k; i++) {
					int sx = gz, sz = 2 - gx;
					gx = sx;
					gz = sz;
				}
				tile = gz * 3 + gx;
			}
			final int want = tile;
			emitter.pushTransform(q -> {
				boolean keep = keep(q, want);
				if (keep && k > 0 && q.nominalFace() == Direction.UP) {
					for (int i = 0; i < 4; i++) {
						float dx = q.x(i) - 0.5F, dz = q.z(i) - 0.5F;
						for (int r = 0; r < k; r++) {
							float t = dx;
							dx = -dz;
							dz = t;
						}
						q.pos(i, 0.5F + dx, q.y(i), 0.5F + dz);
					}
				}
				return keep;
			});
			super.emitQuads(emitter, view, pos, state, random, cullTest);
			emitter.popTransform();
		}

		private static boolean keep(net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView q, int tile) {
			{
				int t = q.tintIndex();
				if (t >= 0) {
					if (t != tile) {
						return false;           // a big-pad tile we don't need here
					}
					q.tintIndex(-1);
					for (int i = 0; i < 4; i++) {
						q.pos(i, q.x(i), TOP, q.z(i));   // lift it from the bottom to the carpet's top
					}
					return true;
				}
				// the normal 1x1 top makes way for the big-pad tile
				return tile < 0 || q.nominalFace() != Direction.UP;
			}
		}

		@Override
		public @Nullable Object createGeometryKey(BlockAndTintGetter view, BlockPos pos, BlockState state, RandomSource random) {
			return null;   // depends on the neighbors
		}
	}
}
