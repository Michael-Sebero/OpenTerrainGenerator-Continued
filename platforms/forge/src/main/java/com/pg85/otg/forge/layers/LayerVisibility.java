package com.pg85.otg.forge.layers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.chunk.Chunk;

/**
 * Works out which layers a player can see. A player sees the layer they are
 * in, everywhere around them. They see the next layer up or down where the
 * ceiling or floor of their layer is open (dug through, an opening, or simply
 * air, as the top of an overworld is) and there is a clear line from their
 * eyes to that opening; and from there, the layers beyond, in the same way.
 * Under the open sky of their layer they see the layer above wherever the
 * ceiling of their layer is open, without checking each line of sight.
 * Which way the player is looking doesn't matter: turning around would make
 * terrain appear and disappear all the time.
 */
final class LayerVisibility
{
	private LayerVisibility() { }

	/** Chunks around an opening seen into a layer that the layer is made live in. */
	private static final int SIGHT_RADIUS = 2;
	/** Lines of sight checked per player and pass. */
	private static final int MAX_RAYS = 1200;

	/** Adds the layers a player is in or can see to the chunks they are wanted in. */
	static void addWanted(LayerResidency residency, EntityPlayer player, int radius, Map<Long, Integer> wanted)
	{
		LayeredWorld layered = residency.layered;
		int playerX = MathHelper.floor(player.posX) >> 4;
		int playerZ = MathHelper.floor(player.posZ) >> 4;
		int own = residency.ownLayers(player);
		for (int dx = -radius; dx <= radius; dx++)
		{
			for (int dz = -radius; dz <= radius; dz++)
			{
				add(wanted, ChunkPos.asLong(playerX + dx, playerZ + dz), own);
			}
		}
		// Layers the player can reach into, such as the top of the one below when digging down to it, in the chunks
		// within reach, so the blocks they break or place there aren't undone.
		int reach = residency.reachLayers(player) & ~own;
		if (reach != 0)
		{
			for (int dx = -1; dx <= 1; dx++)
			{
				for (int dz = -1; dz <= 1; dz++)
				{
					add(wanted, ChunkPos.asLong(playerX + dx, playerZ + dz), reach);
				}
			}
		}

		// Chunks of the player's view, nearest first.
		List<long[]> view = new ArrayList<long[]>();
		for (int dx = -radius; dx <= radius; dx++)
		{
			for (int dz = -radius; dz <= radius; dz++)
			{
				view.add(new long[] { ChunkPos.asLong(playerX + dx, playerZ + dz), dx * dx + dz * dz });
			}
		}
		Collections.sort(view, new Comparator<long[]>()
		{
			@Override
			public int compare(long[] a, long[] b)
			{
				return Long.compare(a[1], b[1]);
			}
		});

		Ray ray = new Ray(residency, player.posX, player.posY + player.getEyeHeight(), player.posZ);
		for (StackedLayer from : layered.getLayers())
		{
			if ((own & 1 << from.entry.index) == 0)
			{
				continue;
			}
			look(residency, player, ray, view, from, true, true, wanted, own);
			look(residency, player, ray, view, from, false, true, wanted, own);
		}
	}

	/**
	 * Looks from a layer through its ceiling (up) or floor (down) into the
	 * next layer that way, and on from there.
	 * @param fromOwn True if the player is in the layer looked from, so all of
	 *                it around them is visible; else only where it was seen.
	 */
	private static void look(LayerResidency residency, EntityPlayer player, Ray ray, List<long[]> view, StackedLayer from, boolean up, boolean fromOwn,
		Map<Long, Integer> wanted, int own)
	{
		LayeredWorld layered = residency.layered;
		StackedLayer next = up ? layered.getLayerAbove(from) : layered.getLayerBelow(from);
		if (next == null || (own & 1 << next.entry.index) != 0)
		{
			return;
		}
		int fromBit = 1 << from.entry.index;
		int nextBit = 1 << next.entry.index;
		boolean openSky = up && fromOwn && isUnderOpenSky(residency, player, from);
		int boundaryY = up ? from.config.maxY : from.config.minY;
		Set<Long> seenIn = new HashSet<Long>();
		for (long[] entry : view)
		{
			long key = entry[0];
			if (!fromOwn)
			{
				Integer layers = wanted.get(key);
				if (layers == null || (layers & fromBit) == 0)
				{
					continue;
				}
			}
			Chunk chunk = residency.world.getChunkProvider().getLoadedChunk(LayerResidency.keyX(key), LayerResidency.keyZ(key));
			LayerColumn column = LayerColumn.get(chunk);
			if (column == null || !column.isGenerated(from.entry.index))
			{
				continue;
			}
			long[] open = getOpenings(residency, chunk, column, from, up);
			if (isEmpty(open))
			{
				continue;
			}
			boolean seen;
			if (openSky)
			{
				seen = true;
			}
			else
			{
				if (ray.count >= MAX_RAYS)
				{
					break;
				}
				int cell = nearestOpenCell(open, chunk, player);
				double targetX = (chunk.x << 4) + (cell & 15) + 0.5;
				double targetZ = (chunk.z << 4) + (cell >> 4) + 0.5;
				seen = ray.isClear(targetX, boundaryY + 0.5, targetZ);
			}
			if (seen)
			{
				int sight = openSky ? 1 : SIGHT_RADIUS;
				for (int dx = -sight; dx <= sight; dx++)
				{
					for (int dz = -sight; dz <= sight; dz++)
					{
						long around = ChunkPos.asLong(chunk.x + dx, chunk.z + dz);
						add(wanted, around, nextBit);
						seenIn.add(around);
					}
				}
			}
		}
		if (!seenIn.isEmpty())
		{
			// On through the layer seen, in the same direction.
			look(residency, player, ray, view, next, up, false, wanted, own | nextBit);
		}
	}

	/** True if nothing opaque is above the player's eyes up to the top of the layer. */
	static boolean isUnderOpenSky(LayerResidency residency, EntityPlayer player, StackedLayer layer)
	{
		int x = MathHelper.floor(player.posX);
		int z = MathHelper.floor(player.posZ);
		Chunk chunk = residency.world.getChunkProvider().getLoadedChunk(x >> 4, z >> 4);
		if (chunk == null)
		{
			return false;
		}
		for (int y = Math.max(layer.config.minY, MathHelper.floor(player.posY + player.getEyeHeight()) + 1); y <= layer.config.maxY; y++)
		{
			if (chunk.getBlockState(x & 15, y, z & 15).isOpaqueCube())
			{
				return false;
			}
		}
		return true;
	}

	/** Columns of a chunk where a layer's ceiling (up) or floor can be seen through, a bit per z << 4 | x. */
	private static long[] getOpenings(LayerResidency residency, Chunk chunk, LayerColumn column, StackedLayer layer, boolean up)
	{
		int layers = residency.layered.getLayers().size();
		if (column.openingsDirty || column.openFloor == null)
		{
			column.openFloor = new long[layers][];
			column.openCeiling = new long[layers][];
			column.openingsDirty = false;
		}
		long[][] cache = up ? column.openCeiling : column.openFloor;
		long[] open = cache[layer.entry.index];
		if (open == null)
		{
			open = new long[4];
			int y = up ? layer.config.maxY : layer.config.minY;
			for (int z = 0; z < 16; z++)
			{
				for (int x = 0; x < 16; x++)
				{
					if (!chunk.getBlockState(x, y, z).isOpaqueCube())
					{
						int cell = z << 4 | x;
						open[cell >> 6] |= 1L << (cell & 63);
					}
				}
			}
			cache[layer.entry.index] = open;
		}
		return open;
	}

	private static boolean isEmpty(long[] bits)
	{
		return (bits[0] | bits[1] | bits[2] | bits[3]) == 0;
	}

	private static int nearestOpenCell(long[] open, Chunk chunk, EntityPlayer player)
	{
		int best = -1;
		double bestDistance = Double.MAX_VALUE;
		for (int cell = 0; cell < 256; cell++)
		{
			if ((open[cell >> 6] >>> (cell & 63) & 1) == 0)
			{
				continue;
			}
			double dx = (chunk.x << 4) + (cell & 15) + 0.5 - player.posX;
			double dz = (chunk.z << 4) + (cell >> 4) + 0.5 - player.posZ;
			double distance = dx * dx + dz * dz;
			if (distance < bestDistance)
			{
				bestDistance = distance;
				best = cell;
			}
		}
		return best;
	}

	private static void add(Map<Long, Integer> wanted, long key, int bits)
	{
		Integer old = wanted.get(key);
		wanted.put(key, old != null ? old | bits : bits);
	}

	/** Lines of sight from a player's eyes through the blocks, opaque blocks stopping them. */
	private static final class Ray
	{
		private final LayerResidency residency;
		private final double startX, startY, startZ;
		int count;
		private Chunk lastChunk;

		Ray(LayerResidency residency, double x, double y, double z)
		{
			this.residency = residency;
			this.startX = x;
			this.startY = y;
			this.startZ = z;
		}

		/** True if no opaque block is between the eyes and the target block (both left out). */
		boolean isClear(double toX, double toY, double toZ)
		{
			this.count++;
			int x = MathHelper.floor(this.startX);
			int y = MathHelper.floor(this.startY);
			int z = MathHelper.floor(this.startZ);
			int endX = MathHelper.floor(toX);
			int endY = MathHelper.floor(toY);
			int endZ = MathHelper.floor(toZ);
			double dx = toX - this.startX;
			double dy = toY - this.startY;
			double dz = toZ - this.startZ;
			int stepX = dx > 0 ? 1 : -1;
			int stepY = dy > 0 ? 1 : -1;
			int stepZ = dz > 0 ? 1 : -1;
			double deltaX = dx != 0 ? Math.abs(1 / dx) : Double.MAX_VALUE;
			double deltaY = dy != 0 ? Math.abs(1 / dy) : Double.MAX_VALUE;
			double deltaZ = dz != 0 ? Math.abs(1 / dz) : Double.MAX_VALUE;
			double maxX = dx != 0 ? (stepX > 0 ? x + 1 - this.startX : this.startX - x) * deltaX : Double.MAX_VALUE;
			double maxY = dy != 0 ? (stepY > 0 ? y + 1 - this.startY : this.startY - y) * deltaY : Double.MAX_VALUE;
			double maxZ = dz != 0 ? (stepZ > 0 ? z + 1 - this.startZ : this.startZ - z) * deltaZ : Double.MAX_VALUE;
			int steps = Math.abs(endX - x) + Math.abs(endY - y) + Math.abs(endZ - z);
			for (int i = 0; i < steps; i++)
			{
				if (maxX < maxY && maxX < maxZ)
				{
					x += stepX;
					maxX += deltaX;
				}
				else if (maxY < maxZ)
				{
					y += stepY;
					maxY += deltaY;
				}
				else
				{
					z += stepZ;
					maxZ += deltaZ;
				}
				if (x == endX && y == endY && z == endZ)
				{
					return true;
				}
				if (isOpaque(x, y, z))
				{
					return false;
				}
			}
			return true;
		}

		private boolean isOpaque(int x, int y, int z)
		{
			if (y < 0 || y >= this.residency.world.getHeight())
			{
				return false;
			}
			Chunk chunk = this.lastChunk;
			if (chunk == null || chunk.x != x >> 4 || chunk.z != z >> 4)
			{
				chunk = this.residency.world.getChunkProvider().getLoadedChunk(x >> 4, z >> 4);
				if (chunk == null)
				{
					// Can't see into what isn't loaded.
					return true;
				}
				this.lastChunk = chunk;
			}
			return chunk.getBlockState(x, y, z).isOpaqueCube();
		}
	}
}
