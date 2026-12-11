package com.pg85.otg.forge.layers;

import java.util.Arrays;

import net.minecraft.block.material.Material;
import net.minecraft.world.chunk.Chunk;

/**
 * Where rain and snow stop in each column of a chunk, within each layer: one
 * above the highest block in the layer that blocks movement or is liquid, as
 * vanilla's precipitation height but counting only the layer's own blocks.
 */
final class PrecipitationCache
{
	private static final int UNKNOWN = -999;

	private final int[][] byLayer;

	PrecipitationCache(int layers)
	{
		this.byLayer = new int[layers][];
	}

	int get(Chunk chunk, int layer, int minY, int maxY, int x, int z)
	{
		if (layer < 0 || layer >= this.byLayer.length)
		{
			return compute(chunk, minY, maxY, x, z);
		}
		int[] heights = this.byLayer[layer];
		if (heights == null)
		{
			heights = new int[256];
			Arrays.fill(heights, UNKNOWN);
			this.byLayer[layer] = heights;
		}
		int index = (z & 15) << 4 | (x & 15);
		if (heights[index] == UNKNOWN)
		{
			heights[index] = compute(chunk, minY, maxY, x, z);
		}
		return heights[index];
	}

	/** Forgets a column, whose blocks are changing. */
	void invalidate(int x, int z)
	{
		int index = (z & 15) << 4 | (x & 15);
		for (int[] heights : this.byLayer)
		{
			if (heights != null)
			{
				heights[index] = UNKNOWN;
			}
		}
	}

	private static int compute(Chunk chunk, int minY, int maxY, int x, int z)
	{
		for (int y = maxY; y >= minY; y--)
		{
			Material material = chunk.getBlockState(x, y, z).getMaterial();
			if (material.blocksMovement() || material.isLiquid())
			{
				return y + 1;
			}
		}
		return minY;
	}
}
