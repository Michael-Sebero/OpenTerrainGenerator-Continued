package com.pg85.otg.forge.layers;

import java.util.IdentityHashMap;
import java.util.Map;

import com.pg85.otg.forge.asm.excluded.IOTGLayeredChunk;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.chunk.Chunk;

/**
 * The state of the layers of one loaded chunk of a stacked world, kept on the
 * chunk itself (see {@link IOTGLayeredChunk}).
 * <p>
 * A layer of a chunk is generated or not. A generated layer is live or frozen.
 * A frozen layer keeps its blocks in place, so they are saved with the chunk
 * as usual and things around them collide with them, but they can't change:
 * nothing in them ticks, their mobs and items are put away (and saved with the
 * chunk), their block entities don't tick, and they aren't sent to players who
 * don't have them yet. Layers are live only where a player is in them or can
 * see them.
 */
public final class LayerColumn
{
	static final byte GENERATED = 1;
	static final byte POPULATED = 2;

	/** GENERATED and POPULATED of each layer, by layer index. */
	final byte[] flags;
	/** Frozen layers, a bit per layer index. */
	int frozenLayers;
	/** Chunk sections of the frozen layers, a bit per section; read by the Chunk.setBlockState hook. */
	volatile int frozenSections;
	/** Mobs, items and other entities of frozen layers, saved as NBT, by layer index. */
	final NBTTagList[] frozenEntities;
	/** Scheduled block updates of frozen layers, as saved in a chunk's TileTicks, by layer index. */
	final NBTTagList[] frozenTicks;
	/** World time at which each layer was last wanted live in this chunk, by layer index. */
	final long[] lastWanted;
	/** Layers whose block entities still have to be taken off the world's ticking list. */
	int untickPending;
	/** Layers each watching player has been sent, a bit per layer index. */
	final Map<EntityPlayerMP, Integer> sentLayers = new IdentityHashMap<EntityPlayerMP, Integer>(2);

	// Openings in the floors and ceilings of the layers, to see one layer from another.
	/** Floor (bottom block row) of each layer, a bit per column (z << 4 | x) where it can be seen through. */
	long[][] openFloor;
	/** Same for the ceilings (top block row). */
	long[][] openCeiling;
	boolean openingsDirty = true;

	/** Precipitation heights within each layer, worked out when needed. */
	PrecipitationCache precipitation;

	LayerColumn(int layerCount)
	{
		this.flags = new byte[layerCount];
		this.frozenEntities = new NBTTagList[layerCount];
		this.frozenTicks = new NBTTagList[layerCount];
		this.lastWanted = new long[layerCount];
	}

	/** The state of a chunk of a stacked world, or null. */
	public static LayerColumn get(Chunk chunk)
	{
		Object state = chunk == null ? null : ((IOTGLayeredChunk) chunk).otgGetLayerState();
		return state instanceof LayerColumn ? (LayerColumn) state : null;
	}

	static void set(Chunk chunk, LayerColumn column)
	{
		((IOTGLayeredChunk) chunk).otgSetLayerState(column);
	}

	public boolean isGenerated(int layer)
	{
		return (this.flags[layer] & GENERATED) != 0;
	}

	public boolean isPopulated(int layer)
	{
		return (this.flags[layer] & POPULATED) != 0;
	}

	public boolean isFrozen(int layer)
	{
		return (this.frozenLayers & 1 << layer) != 0;
	}

	/** True if the layer is generated and not frozen. */
	public boolean isLive(int layer)
	{
		return isGenerated(layer) && !isFrozen(layer);
	}

	public boolean isFrozenSection(int section)
	{
		return section >= 0 && section < 32 && (this.frozenSections >>> section & 1) != 0;
	}

	/** Layers that are generated and not frozen, a bit per layer. */
	int liveLayers()
	{
		int live = 0;
		for (int i = 0; i < this.flags.length; i++)
		{
			if (isLive(i))
			{
				live |= 1 << i;
			}
		}
		return live;
	}

	void invalidateCaches()
	{
		this.openingsDirty = true;
		this.precipitation = null;
	}
}
