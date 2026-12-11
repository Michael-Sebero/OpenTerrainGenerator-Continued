package com.pg85.otg.forge.layers;

import com.pg85.otg.forge.asm.excluded.IOTGLayeredChunk;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldEntitySpawner;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/**
 * What the hooks OTG's class transformer puts in vanilla code do for stacked
 * worlds (called through OTGHooks). Each returns quickly for other worlds.
 * Runs on both sides: no client classes are used here.
 */
public final class LayerHooks
{
	private LayerHooks() { }

	// Client state, set by ClientLayers: where the camera is and the weather of each layer.

	/** Y of the camera in the client world, NaN if unknown. */
	public static volatile double clientCameraY = Double.NaN;
	/** Rain and thunder of each layer of the client world (thunder not yet multiplied by rain), by layer index. */
	public static volatile float[] clientRain = new float[0];
	public static volatile float[] clientThunder = new float[0];

	/** Chunk.setBlockState: true if the block is in a frozen or not yet generated layer, which can't change. */
	public static boolean isLayerFrozen(Object chunk, Object pos)
	{
		Object state = ((IOTGLayeredChunk) chunk).otgGetLayerState();
		if (state == null)
		{
			return false;
		}
		BlockPos blockPos = (BlockPos) pos;
		if (state instanceof LayerColumn)
		{
			LayerColumn column = (LayerColumn) state;
			if (column.isFrozenSection(blockPos.getY() >> 4))
			{
				return true;
			}
			if (column.precipitation != null)
			{
				column.precipitation.invalidate(blockPos.getX(), blockPos.getZ());
			}
		}
		else if (state instanceof PrecipitationCache)
		{
			((PrecipitationCache) state).invalidate(blockPos.getX(), blockPos.getZ());
		}
		return false;
	}

	/** Chunk.read on the client: the blocks are replaced, so what was worked out from them is forgotten. */
	public static void onChunkRead(Object chunk)
	{
		if (((IOTGLayeredChunk) chunk).otgGetLayerState() instanceof PrecipitationCache)
		{
			((IOTGLayeredChunk) chunk).otgSetLayerState(null);
		}
	}

	/** Precipitation height of a column within a layer, on the server. */
	static int getPrecipitationY(Chunk chunk, LayerColumn column, StackedLayer layer, int x, int z)
	{
		if (column.precipitation == null)
		{
			column.precipitation = new PrecipitationCache(column.flags.length);
		}
		return column.precipitation.get(chunk, layer.entry.index, layer.config.minY, layer.config.maxY, x, z);
	}

	/**
	 * Chunk.getPrecipitationHeight on the client: within the layer the camera
	 * is in, where rain and snow are drawn. Null to leave it to vanilla.
	 */
	public static Object getPrecipitationHeight(Object chunkObject, Object posObject)
	{
		Chunk chunk = (Chunk) chunkObject;
		World world = chunk.getWorld();
		if (world == null || !world.isRemote)
		{
			return null;
		}
		LayerLayout layout = LayerManager.getClientLayout(world.provider.getDimension());
		double cameraY = clientCameraY;
		if (layout == null || Double.isNaN(cameraY))
		{
			return null;
		}
		LayerLayout.Entry entry = layout.getNearestLayer(cameraY);
		if (entry == null)
		{
			return null;
		}
		Object state = ((IOTGLayeredChunk) chunk).otgGetLayerState();
		PrecipitationCache cache;
		if (state instanceof PrecipitationCache)
		{
			cache = (PrecipitationCache) state;
		}
		else if (state == null)
		{
			cache = new PrecipitationCache(layout.getEntries().length);
			((IOTGLayeredChunk) chunk).otgSetLayerState(cache);
		}
		else
		{
			return null;
		}
		BlockPos pos = (BlockPos) posObject;
		return new BlockPos(pos.getX(), cache.get(chunk, entry.index, entry.minY, entry.maxY, pos.getX(), pos.getZ()), pos.getZ());
	}

	/**
	 * World.isRainingAt, for the layer at the position: from that layer's
	 * weather, under that layer's own sky. -1 to leave it to vanilla.
	 */
	public static int isRainingAt(Object worldObject, Object posObject)
	{
		World world = (World) worldObject;
		LayerLayout layout = LayerManager.getLayout(world);
		if (layout == null)
		{
			return -1;
		}
		BlockPos pos = (BlockPos) posObject;
		LayerLayout.Entry entry = layout.getLayerAt(pos.getY());
		if (entry == null)
		{
			// Between layers there is no sky to rain from.
			return 0;
		}
		if (getRainStrength(world, layout, entry) <= 0.2F || !world.isBlockLoaded(pos))
		{
			return 0;
		}
		Chunk chunk = world.getChunk(pos);
		int top;
		LayerColumn column = LayerColumn.get(chunk);
		LayeredWorld layered = world.isRemote ? null : LayerManager.get(world);
		if (column != null && layered != null)
		{
			top = getPrecipitationY(chunk, column, layered.getLayers().get(entry.index), pos.getX(), pos.getZ());
		}
		else
		{
			Object height = getPrecipitationHeightIn(chunk, layout, entry, pos);
			top = height != null ? (Integer) height : pos.getY();
		}
		if (top > pos.getY())
		{
			return 0;
		}
		Biome biome = world.getBiome(pos);
		if (biome.getEnableSnow() || world.canSnowAt(pos, false))
		{
			return 0;
		}
		return biome.canRain() ? 1 : 0;
	}

	private static Object getPrecipitationHeightIn(Chunk chunk, LayerLayout layout, LayerLayout.Entry entry, BlockPos pos)
	{
		Object state = ((IOTGLayeredChunk) chunk).otgGetLayerState();
		PrecipitationCache cache = state instanceof PrecipitationCache ? (PrecipitationCache) state : null;
		if (cache == null)
		{
			if (state != null)
			{
				return null;
			}
			cache = new PrecipitationCache(layout.getEntries().length);
			if (chunk.getWorld().isRemote)
			{
				((IOTGLayeredChunk) chunk).otgSetLayerState(cache);
			}
		}
		return cache.get(chunk, entry.index, entry.minY, entry.maxY, pos.getX(), pos.getZ());
	}

	private static float getRainStrength(World world, LayerLayout layout, LayerLayout.Entry entry)
	{
		if (!world.isRemote)
		{
			LayeredWorld layered = LayerManager.get(world);
			return layered != null ? layered.weather.getRainStrength(layered.getLayers().get(entry.index)) : world.getRainStrength(1.0F);
		}
		float[] rain = clientRain;
		// The main layer's is the world's own; the world's strength may be the camera layer's, so the server's copy is used.
		return entry.index < rain.length ? rain[entry.index] : entry.index == layout.mainIndex ? world.getRainStrength(1.0F) : 0;
	}

	/** SPacketChunkData: the sections of a chunk to send, leaving out those of frozen layers. */
	public static Object getPacketSections(Object chunkObject)
	{
		Chunk chunk = (Chunk) chunkObject;
		ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
		LayerColumn column = LayerColumn.get(chunk);
		int frozen = column != null ? column.frozenSections : 0;
		if (frozen == 0)
		{
			return sections;
		}
		ExtendedBlockStorage[] live = sections.clone();
		for (int s = 0; s < live.length && s < 32; s++)
		{
			if ((frozen >>> s & 1) != 0)
			{
				live[s] = Chunk.NULL_BLOCK_STORAGE;
			}
		}
		return live;
	}

	/** WorldServer.tick: spawns the mobs of each layer of a stacked world, each with its own mob cap. */
	public static int findChunksForSpawning(Object spawner, Object worldObject, boolean hostile, boolean peaceful, boolean animals)
	{
		WorldServer world = (WorldServer) worldObject;
		LayeredWorld layered = LayerManager.get(world);
		if (layered != null)
		{
			return LayerSpawner.findChunksForSpawning(layered, hostile, peaceful, animals);
		}
		return ((WorldEntitySpawner) spawner).findChunksForSpawning(world, hostile, peaceful, animals);
	}

	/**
	 * Chunk.getBiome at y = 0 on the client: vanilla asks there for "the biome
	 * of the column", for rain and snow, so it gets the biome of the layer the
	 * camera is in. Returns the section to use, or -1.
	 */
	public static int getClientColumnBiomeSection(Chunk chunk)
	{
		World world = chunk.getWorld();
		if (world == null || !world.isRemote)
		{
			return -1;
		}
		LayerLayout layout = LayerManager.getClientLayout(world.provider.getDimension());
		double cameraY = clientCameraY;
		if (layout == null || Double.isNaN(cameraY))
		{
			return -1;
		}
		LayerLayout.Entry entry = layout.getNearestLayer(cameraY);
		return entry != null ? entry.minY >> 4 : -1;
	}
}
