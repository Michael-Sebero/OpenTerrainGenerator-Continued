package com.pg85.otg.forge.layers;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.pg85.otg.OTG;
import com.pg85.otg.logging.LogMarker;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.play.server.SPacketChunkData;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ITickable;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.IWorldEventListener;
import net.minecraft.world.NextTickListEntry;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.AnvilChunkLoader;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;

/**
 * Keeps the layers of a stacked world live only where players are in them or
 * can see them, and frozen everywhere else; generates them where they are
 * first seen, and populates each layer on its own. See {@link LayerColumn}
 * for what frozen means.
 * <p>
 * Every half second the layers each player is in and can see are worked out
 * ({@link LayerVisibility}). Layers that are wanted are made live (generated
 * first if needed) nearest first, within a time budget per tick; layers that
 * haven't been wanted for a few seconds are frozen.
 */
final class LayerResidency
{
	/** Ticks between working out which layers players can see. */
	private static final int PASS_INTERVAL = 10;
	/** Ticks a layer stays live after it was last wanted. */
	private static final int FREEZE_DELAY = 100;
	/** Time per tick that making layers live (and generating them) may take. */
	private static final long WORK_BUDGET_NANOS = 20000000L;
	private static final int MAX_FREEZES_PER_TICK = 512;
	private static final String FLAGS_TAG = "OTGLayers";

	final LayeredWorld layered;
	final WorldServer world;
	private final int layerCount;
	/** Bits of the layers that have nothing to generate (Void, or failed to load): always generated. */
	private final int emptyLayers;
	/** Bit of each layer by chunk section, 0 for gaps. */
	private final int[] layerBitBySection = new int[LayerLayout.SECTIONS];

	/** Layers wanted live by chunk, from the last pass. */
	private Map<Long, Integer> wanted = new HashMap<Long, Integer>();
	/** Chunks waiting for layers to be made live, nearest first, from the last pass. */
	private final List<long[]> work = new ArrayList<long[]>();
	private int workIndex;
	private final List<long[]> toFreeze = new ArrayList<long[]>();

	/** Squares of four chunks (by their lowest chunk) to try to populate. */
	private final Set<Long> populateChecks = new LinkedHashSet<Long>();
	/** Above zero while a layer populates: generating and populating more waits. */
	int populating;

	/** Chunks whose frozen layers' block entities have to be taken off the ticking list. */
	private final Set<Chunk> untickQueue = Collections.newSetFromMap(new IdentityHashMap<Chunk, Boolean>());
	/** Scheduled block updates of frozen layers to take out of the world and keep, by chunk: layer bits. */
	private final Map<Long, Integer> ticksToTake = new HashMap<Long, Integer>();
	/** Scheduled block updates of layers frozen on load, already kept, to take out of the world: layer bits. */
	private final Map<Long, Integer> ticksToDrop = new HashMap<Long, Integer>();

	/** The layers each player is in or sees widely (the sky above them), worked out once per tick. */
	private final Map<EntityPlayer, Integer> broadLayers = new IdentityHashMap<EntityPlayer, Integer>();
	private long broadLayersTick = -1;

	private final Listener listener = new Listener();

	private static Field tickRefCount;
	private static Field pendingTicksTree;
	private static Field pendingTicksHash;
	private static boolean reflectionFailed;

	LayerResidency(LayeredWorld layered)
	{
		this.layered = layered;
		this.world = layered.real;
		this.layerCount = layered.getLayers().size();
		int empty = 0;
		for (StackedLayer layer : layered.getLayers())
		{
			if (!layer.isGenerated() && layer.solidState == null)
			{
				empty |= 1 << layer.entry.index;
			}
			for (int s = layer.config.minY >> 4; s <= layer.config.maxY >> 4 && s < LayerLayout.SECTIONS; s++)
			{
				this.layerBitBySection[s] = 1 << layer.entry.index;
			}
		}
		this.emptyLayers = empty;
		this.world.addEventListener(this.listener);
		findFields();
	}

	private static synchronized void findFields()
	{
		if (tickRefCount != null || reflectionFailed)
		{
			return;
		}
		try
		{
			tickRefCount = ObfuscationReflectionHelper.findField(ExtendedBlockStorage.class, "field_76683_c");
			pendingTicksTree = ObfuscationReflectionHelper.findField(WorldServer.class, "field_73065_O");
			pendingTicksHash = ObfuscationReflectionHelper.findField(WorldServer.class, "field_73064_N");
		}
		catch (RuntimeException e)
		{
			reflectionFailed = true;
			OTG.log(LogMarker.ERROR, "Dimension layers can't freeze random and scheduled block updates on this version of Minecraft: " + e);
		}
	}

	void close()
	{
		this.world.removeEventListener(this.listener);
	}

	/** Chunk x of a key made by ChunkPos.asLong. */
	static int keyX(long key)
	{
		return (int) key;
	}

	/** Chunk z of a key made by ChunkPos.asLong. */
	static int keyZ(long key)
	{
		return (int) (key >>> 32);
	}

	private int all()
	{
		return this.layerCount >= 32 ? -1 : (1 << this.layerCount) - 1;
	}

	private StackedLayer layer(int index)
	{
		return this.layered.getLayers().get(index);
	}

	/** Sections of the layers that are frozen or not generated: the ones that can't change. */
	int frozenSectionsOf(LayerColumn column)
	{
		int sections = 0;
		for (StackedLayer layer : this.layered.getLayers())
		{
			int index = layer.entry.index;
			if (!column.isGenerated(index) || column.isFrozen(index))
			{
				sections |= layer.sectionMask();
			}
		}
		return sections;
	}

	// Which layers players are in

	/** The layers an entity is in: the one at its feet and eyes, or the nearest ones in a gap. */
	int ownLayers(Entity entity)
	{
		int layers = layerBitsAt(entity.posY) | layerBitsAt(entity.posY + entity.getEyeHeight());
		return layers;
	}

	/**
	 * Blocks above a player's eyes or below their feet that they can reach:
	 * more than survival's 4.5 and creative's 5 blocks of reach, so mods that
	 * add a little more are covered too.
	 */
	private static final double REACH = 7.0;

	/**
	 * The layers a player is in, and those they can reach into from there: the
	 * top of the layer under their feet when they dig down to it, the bottom of
	 * the one above them. A frozen layer's blocks can't change, so breaking or
	 * placing a block in one would be undone.
	 */
	int reachLayers(Entity entity)
	{
		int layers = ownLayers(entity);
		double bottom = entity.posY - REACH;
		double top = entity.posY + entity.getEyeHeight() + REACH;
		for (StackedLayer layer : this.layered.getLayers())
		{
			if (layer.config.minY <= top && layer.config.maxY + 1 >= bottom)
			{
				layers |= 1 << layer.entry.index;
			}
		}
		return layers;
	}

	private int layerBitsAt(double y)
	{
		StackedLayer at = this.layered.getLayerAt(MathHelper.floor(y));
		if (at != null)
		{
			return 1 << at.entry.index;
		}
		// In a gap or outside the layers: the layers on either side.
		int bits = 0;
		StackedLayer nearest = this.layered.getNearestLayer(y);
		if (nearest != null)
		{
			bits |= 1 << nearest.entry.index;
			StackedLayer other = y > nearest.config.maxY ? this.layered.getLayerAbove(nearest) : this.layered.getLayerBelow(nearest);
			if (other != null)
			{
				bits |= 1 << other.entry.index;
			}
		}
		return bits;
	}

	/** The layers a player is in, plus the one above if the player is under its open sky. */
	private int broadLayers(EntityPlayer player)
	{
		long now = this.world.getTotalWorldTime();
		if (this.broadLayersTick != now)
		{
			this.broadLayers.clear();
			this.broadLayersTick = now;
		}
		Integer known = this.broadLayers.get(player);
		if (known != null)
		{
			return known;
		}
		int layers = ownLayers(player);
		StackedLayer own = this.layered.getNearestLayer(player.posY + player.getEyeHeight());
		if (own != null && LayerVisibility.isUnderOpenSky(this, player, own))
		{
			StackedLayer above = this.layered.getLayerAbove(own);
			if (above != null)
			{
				layers |= 1 << above.entry.index;
			}
		}
		this.broadLayers.put(player, layers);
		return layers;
	}

	int viewRadius()
	{
		return Math.max(2, Math.min(32, this.world.getMinecraftServer().getPlayerList().getViewDistance()));
	}

	/** Layers of a chunk that players near it are in or see widely. */
	private int nearbyLayers(int chunkX, int chunkZ)
	{
		int radius = viewRadius() + 1;
		int layers = 0;
		for (EntityPlayer player : this.world.playerEntities)
		{
			int playerX = MathHelper.floor(player.posX) >> 4;
			int playerZ = MathHelper.floor(player.posZ) >> 4;
			if (Math.abs(playerX - chunkX) <= radius && Math.abs(playerZ - chunkZ) <= radius)
			{
				layers |= broadLayers(player);
			}
		}
		return layers;
	}

	private int spawnLayerBit()
	{
		return 1 << this.layered.getSpawnLayer().entry.index;
	}

	/** Layers to generate in a new chunk. */
	int layersToGenerate(int chunkX, int chunkZ)
	{
		if (this.layered.container.getWorldSession() != null && this.layered.container.getWorldSession().getPreGeneratorIsRunning())
		{
			return all();
		}
		int layers = nearbyLayers(chunkX, chunkZ);
		if (layers == 0 || !this.world.provider.canDropChunk(chunkX, chunkZ))
		{
			layers |= spawnLayerBit();
		}
		return layers | this.emptyLayers;
	}

	/** Layers of a chunk being loaded that should be live. */
	private int layersWantedNow(int chunkX, int chunkZ)
	{
		Integer known = this.wanted.get(ChunkPos.asLong(chunkX, chunkZ));
		int layers = (known != null ? known : 0) | nearbyLayers(chunkX, chunkZ);
		if (!this.world.provider.canDropChunk(chunkX, chunkZ))
		{
			layers |= spawnLayerBit();
		}
		if (ForgeChunkManager.getPersistentChunksFor(this.world).containsKey(new ChunkPos(chunkX, chunkZ)))
		{
			layers = all();
		}
		return layers;
	}

	// Loading and saving chunks

	/**
	 * A chunk was read from disk; it has its entities but isn't in the world
	 * yet. Freezes the layers nobody is in or sees, so their entities never
	 * join the world.
	 */
	void onChunkDataLoad(Chunk chunk, NBTTagCompound level)
	{
		LayerColumn column = new LayerColumn(this.layerCount);
		byte[] saved = level.hasKey(FLAGS_TAG, 7) ? level.getByteArray(FLAGS_TAG) : null;
		for (int i = 0; i < this.layerCount; i++)
		{
			// Chunks without the tag were made before layers were generated on their own: they have them all.
			column.flags[i] = saved != null ? i < saved.length ? saved[i] : 0 : (byte) (LayerColumn.GENERATED | LayerColumn.POPULATED);
		}
		for (int i = 0; i < this.layerCount; i++)
		{
			if ((this.emptyLayers & 1 << i) != 0)
			{
				column.flags[i] |= LayerColumn.GENERATED;
			}
		}
		LayerColumn.set(chunk, column);

		int generated = this.layered.generatedLayers(column);
		int live = layersWantedNow(chunk.x, chunk.z) & generated;
		column.frozenLayers = generated & ~live;
		column.frozenSections = frozenSectionsOf(column);
		int closed = all() & ~live;
		if (closed == 0)
		{
			return;
		}
		long now = this.world.getTotalWorldTime();
		for (int i = 0; i < this.layerCount; i++)
		{
			column.lastWanted[i] = (live & 1 << i) != 0 ? now : 0;
		}
		for (int i = 0; i < this.layerCount; i++)
		{
			if ((column.frozenLayers & 1 << i) != 0)
			{
				setRandomTicks(chunk, layer(i), false);
			}
		}

		// Entities of closed layers are taken out before they join the world.
		for (Collection<Entity> list : chunk.getEntityLists())
		{
			for (Entity entity : new ArrayList<Entity>(list))
			{
				if (entity.isRiding() || entity instanceof EntityPlayer)
				{
					continue;
				}
				int bit = layerBitAt(entity.posY);
				if ((closed & bit) != 0)
				{
					NBTTagCompound tag = new NBTTagCompound();
					if (entity.writeToNBTOptional(tag))
					{
						keep(column.frozenEntities, Integer.numberOfTrailingZeros(bit), tag);
					}
					List<Entity> all = new ArrayList<Entity>();
					all.add(entity);
					all.addAll(entity.getRecursivePassengers());
					for (Entity part : all)
					{
						chunk.removeEntity(part);
						part.addedToChunk = false;
					}
				}
			}
		}

		// Their scheduled block updates are kept, and the copies vanilla just scheduled are taken out.
		if (column.frozenLayers != 0 && level.hasKey("TileTicks", 9))
		{
			NBTTagList ticks = level.getTagList("TileTicks", 10);
			int found = 0;
			for (int i = 0; i < ticks.tagCount(); i++)
			{
				NBTTagCompound tick = ticks.getCompoundTagAt(i);
				int bit = layerBitAt(tick.getInteger("y"));
				if ((column.frozenLayers & bit) != 0)
				{
					keep(column.frozenTicks, Integer.numberOfTrailingZeros(bit), tick.copy());
					found |= bit;
				}
			}
			if (found != 0)
			{
				this.ticksToDrop.merge(ChunkPos.asLong(chunk.x, chunk.z), found, (a, b) -> a | b);
			}
		}
		// Their block entities stop ticking once the chunk has put them in the world.
		if (column.frozenLayers != 0)
		{
			column.untickPending |= column.frozenLayers;
			this.untickQueue.add(chunk);
		}
	}

	/** Adds the state of the layers, and what frozen layers put away, to a chunk being saved. */
	void onChunkSave(Chunk chunk, NBTTagCompound level)
	{
		LayerColumn column = LayerColumn.get(chunk);
		if (column == null)
		{
			return;
		}
		level.setByteArray(FLAGS_TAG, column.flags.clone());
		boolean anyEntities = false;
		for (int i = 0; i < this.layerCount; i++)
		{
			NBTTagList kept = column.frozenEntities[i];
			if (kept != null && kept.tagCount() > 0)
			{
				NBTTagList entities = level.getTagList("Entities", 10);
				for (int j = 0; j < kept.tagCount(); j++)
				{
					entities.appendTag(kept.getCompoundTagAt(j).copy());
				}
				level.setTag("Entities", entities);
				anyEntities = true;
			}
			NBTTagList ticks = column.frozenTicks[i];
			if (ticks != null && ticks.tagCount() > 0)
			{
				NBTTagList saved = level.getTagList("TileTicks", 10);
				Set<String> present = new HashSet<String>();
				for (int j = 0; j < saved.tagCount(); j++)
				{
					present.add(tickKey(saved.getCompoundTagAt(j)));
				}
				for (int j = 0; j < ticks.tagCount(); j++)
				{
					NBTTagCompound tick = ticks.getCompoundTagAt(j);
					if (present.add(tickKey(tick)))
					{
						saved.appendTag(tick.copy());
					}
				}
				level.setTag("TileTicks", saved);
			}
		}
		if (anyEntities)
		{
			chunk.setHasEntities(true);
		}
	}

	private static String tickKey(NBTTagCompound tick)
	{
		return tick.getInteger("x") + "," + tick.getInteger("y") + "," + tick.getInteger("z") + "," + tick.getString("i");
	}

	/** A chunk joined the world: its layers may now be populated. */
	void onChunkLoaded(Chunk chunk)
	{
		for (int dx = -1; dx <= 0; dx++)
		{
			for (int dz = -1; dz <= 0; dz++)
			{
				this.populateChecks.add(ChunkPos.asLong(chunk.x + dx, chunk.z + dz));
			}
		}
	}

	void onChunkUnloaded(Chunk chunk)
	{
		this.untickQueue.remove(chunk);
		LayerColumn column = LayerColumn.get(chunk);
		if (column != null)
		{
			column.sentLayers.clear();
		}
	}

	/** A player was sent a chunk: they have its live layers. */
	void onWatch(EntityPlayerMP player, Chunk chunk)
	{
		LayerColumn column = LayerColumn.get(chunk);
		if (column != null)
		{
			column.sentLayers.put(player, column.liveLayers());
		}
	}

	void onUnwatch(EntityPlayerMP player, Chunk chunk)
	{
		LayerColumn column = chunk != null ? LayerColumn.get(chunk) : null;
		if (column != null)
		{
			column.sentLayers.remove(player);
		}
	}

	// Ticking

	void tickStart()
	{
		processUnticks();
		processTicks();
	}

	void tickEnd()
	{
		long now = this.world.getTotalWorldTime();

		// Players always have the layers they are in or can reach live under and around them.
		for (EntityPlayer player : new ArrayList<EntityPlayer>(this.world.playerEntities))
		{
			int own = reachLayers(player);
			int playerX = MathHelper.floor(player.posX) >> 4;
			int playerZ = MathHelper.floor(player.posZ) >> 4;
			for (int dx = -1; dx <= 1; dx++)
			{
				for (int dz = -1; dz <= 1; dz++)
				{
					Chunk chunk = this.world.getChunkProvider().getLoadedChunk(playerX + dx, playerZ + dz);
					LayerColumn column = LayerColumn.get(chunk);
					if (column != null && (own & ~column.liveLayers()) != 0)
					{
						for (int i = 0; i < this.layerCount; i++)
						{
							if ((own & 1 << i) != 0)
							{
								column.lastWanted[i] = now;
							}
						}
						makeLive(chunk, column, own, true);
					}
				}
			}
		}

		if (now % PASS_INTERVAL == 0)
		{
			pass(now);
		}
		doWork(now);
		processPopulateChecks();
		parkStrayEntities();
		this.layered.weather.tick();
		processUnticks();
		processTicks();
	}

	/** Works out which layers are wanted where, and what to make live and freeze. */
	private void pass(long now)
	{
		Map<Long, Integer> wantedNow = new HashMap<Long, Integer>();
		int radius = viewRadius();
		for (EntityPlayer player : new ArrayList<EntityPlayer>(this.world.playerEntities))
		{
			if (player instanceof EntityPlayerMP)
			{
				LayerVisibility.addWanted(this, player, radius, wantedNow);
			}
		}
		Set<ChunkPos> forced = ForgeChunkManager.getPersistentChunksFor(this.world).keySet();
		int spawnBit = spawnLayerBit();

		List<EntityPlayer> players = this.world.playerEntities;
		this.work.clear();
		this.workIndex = 0;
		this.toFreeze.clear();
		for (Chunk chunk : new ArrayList<Chunk>(this.world.getChunkProvider().getLoadedChunks()))
		{
			LayerColumn column = LayerColumn.get(chunk);
			if (column == null)
			{
				continue;
			}
			long key = ChunkPos.asLong(chunk.x, chunk.z);
			Integer seen = wantedNow.get(key);
			int layers = seen != null ? seen : 0;
			if (!this.world.provider.canDropChunk(chunk.x, chunk.z))
			{
				layers |= spawnBit;
			}
			if (!forced.isEmpty() && forced.contains(chunk.getPos()))
			{
				// Kept loaded by a mod: what it has keeps running, but nothing new is generated.
				layers |= this.layered.generatedLayers(column);
			}
			for (int i = 0; i < this.layerCount; i++)
			{
				if ((layers & 1 << i) != 0)
				{
					column.lastWanted[i] = now;
				}
			}
			int live = column.liveLayers();
			int needed = layers & ~live;
			if (needed != 0)
			{
				this.work.add(new long[] { key, needed, distanceToPlayers(players, chunk.x, chunk.z) });
			}
			int freeze = 0;
			for (int i = 0; i < this.layerCount; i++)
			{
				if ((live & 1 << i) != 0 && (layers & 1 << i) == 0 && now - column.lastWanted[i] > FREEZE_DELAY)
				{
					freeze |= 1 << i;
				}
			}
			if (freeze != 0)
			{
				this.toFreeze.add(new long[] { key, freeze });
			}
		}
		this.wanted = wantedNow;
		Collections.sort(this.work, new Comparator<long[]>()
		{
			@Override
			public int compare(long[] a, long[] b)
			{
				return Long.compare(a[2], b[2]);
			}
		});
	}

	private static long distanceToPlayers(List<EntityPlayer> players, int chunkX, int chunkZ)
	{
		long nearest = Long.MAX_VALUE;
		for (EntityPlayer player : players)
		{
			long dx = (MathHelper.floor(player.posX) >> 4) - chunkX;
			long dz = (MathHelper.floor(player.posZ) >> 4) - chunkZ;
			nearest = Math.min(nearest, dx * dx + dz * dz);
		}
		return nearest;
	}

	private void doWork(long now)
	{
		int frozen = 0;
		while (!this.toFreeze.isEmpty() && frozen < MAX_FREEZES_PER_TICK)
		{
			long[] item = this.toFreeze.remove(this.toFreeze.size() - 1);
			Chunk chunk = this.world.getChunkProvider().getLoadedChunk(LayerResidency.keyX(item[0]), LayerResidency.keyZ(item[0]));
			LayerColumn column = LayerColumn.get(chunk);
			if (column == null)
			{
				continue;
			}
			for (int i = 0; i < this.layerCount; i++)
			{
				// Still not wanted?
				if ((item[1] & 1L << i) != 0 && column.isLive(i) && now - column.lastWanted[i] > FREEZE_DELAY && !hasPlayerIn(chunk, layer(i)))
				{
					freezeLayer(chunk, column, layer(i));
					frozen++;
				}
			}
		}

		long start = System.nanoTime();
		while (this.workIndex < this.work.size() && System.nanoTime() - start < WORK_BUDGET_NANOS)
		{
			long[] item = this.work.get(this.workIndex++);
			Chunk chunk = this.world.getChunkProvider().getLoadedChunk(LayerResidency.keyX(item[0]), LayerResidency.keyZ(item[0]));
			LayerColumn column = LayerColumn.get(chunk);
			if (column != null)
			{
				makeLive(chunk, column, (int) item[1], true);
			}
		}
	}

	private boolean hasPlayerIn(Chunk chunk, StackedLayer layer)
	{
		for (EntityPlayer player : this.world.playerEntities)
		{
			if (MathHelper.floor(player.posX) >> 4 == chunk.x && MathHelper.floor(player.posZ) >> 4 == chunk.z
				&& (ownLayers(player) & 1 << layer.entry.index) != 0)
			{
				return true;
			}
		}
		return false;
	}

	// Making layers live

	/**
	 * Makes the given layers of a chunk live: generates those that aren't
	 * generated yet and unfreezes those that are frozen, then sends them to
	 * the players watching the chunk who don't have them.
	 * @param withMargin Also generates the layers in the chunks a square of
	 *                   four chunks needs to be populated.
	 */
	void makeLive(Chunk chunk, LayerColumn column, int layerMask, boolean withMargin)
	{
		int generatedBefore = this.layered.generatedLayers(column);
		int changed = 0;
		int toGenerate = layerMask & ~generatedBefore;
		if (toGenerate != 0)
		{
			changed = this.layered.generateLayersInLoadedChunk(chunk, column, toGenerate);
		}
		int newlyGenerated = this.layered.generatedLayers(column) & ~generatedBefore;
		int toUnfreeze = layerMask & column.frozenLayers;
		if (newlyGenerated == 0 && toUnfreeze == 0)
		{
			return;
		}

		// Frozen layers whose blocks were changed by the openings of a new layer must be sent again when they are unfrozen.
		int frozenChanged = layersOfSections(changed & column.frozenSections) & column.frozenLayers & ~toUnfreeze;
		if (frozenChanged != 0)
		{
			for (Map.Entry<EntityPlayerMP, Integer> sent : column.sentLayers.entrySet())
			{
				sent.setValue(sent.getValue() & ~frozenChanged);
			}
		}

		for (int i = 0; i < this.layerCount; i++)
		{
			if ((toUnfreeze & 1 << i) != 0)
			{
				unfreezeLayer(chunk, column, layer(i));
			}
		}
		column.frozenSections = frozenSectionsOf(column);
		for (int i = 0; i < this.layerCount; i++)
		{
			if ((newlyGenerated & 1 << i) != 0)
			{
				// Entities that wandered into the layer before it existed.
				restoreEntities(column, i);
			}
		}
		sendToWatchers(chunk, column, changed, newlyGenerated | toUnfreeze);

		if (newlyGenerated != 0)
		{
			column.invalidateCaches();
			onChunkLoaded(chunk);
			if (withMargin)
			{
				// Chunks needed to populate the squares this chunk starts.
				int[][] margin = { { 1, 0 }, { 0, 1 }, { 1, 1 } };
				for (int[] offset : margin)
				{
					Chunk other = this.world.getChunkProvider().getLoadedChunk(chunk.x + offset[0], chunk.z + offset[1]);
					LayerColumn otherColumn = LayerColumn.get(other);
					if (otherColumn != null && (newlyGenerated & ~this.layered.generatedLayers(otherColumn)) != 0)
					{
						makeLive(other, otherColumn, newlyGenerated & ~this.layered.generatedLayers(otherColumn), false);
					}
				}
			}
		}
	}

	private int layersOfSections(int sections)
	{
		int layers = 0;
		for (int s = 0; s < LayerLayout.SECTIONS; s++)
		{
			if ((sections & 1 << s) != 0)
			{
				layers |= this.layerBitBySection[s];
			}
		}
		return layers;
	}

	private int layerBitAt(double y)
	{
		int section = MathHelper.floor(y) >> 4;
		return section >= 0 && section < LayerLayout.SECTIONS ? this.layerBitBySection[section] : 0;
	}

	/**
	 * Sends the players watching a chunk what they are missing: the sections
	 * changed, and the sections of the given layers if they don't have them.
	 */
	private void sendToWatchers(Chunk chunk, LayerColumn column, int changedSections, int layers)
	{
		Map<Integer, SPacketChunkData[]> packets = new HashMap<Integer, SPacketChunkData[]>();
		for (EntityPlayer player : this.world.playerEntities)
		{
			if (!(player instanceof EntityPlayerMP) || !this.world.getPlayerChunkMap().isPlayerWatchingChunk((EntityPlayerMP) player, chunk.x, chunk.z))
			{
				continue;
			}
			EntityPlayerMP playerMP = (EntityPlayerMP) player;
			Integer had = column.sentLayers.get(playerMP);
			int has = had != null ? had : 0;
			int sections = changedSections;
			for (int i = 0; i < this.layerCount; i++)
			{
				if ((layers & 1 << i) != 0 && (has & 1 << i) == 0)
				{
					sections |= layer(i).sectionMask();
				}
			}
			sections &= ~column.frozenSections;
			column.sentLayers.put(playerMP, has | layers);
			if (sections == 0)
			{
				continue;
			}
			SPacketChunkData[] toSend = packets.get(sections);
			if (toSend == null)
			{
				// Partial chunk packets: a mask of exactly 65535 would be read as a whole new chunk.
				int low = sections & 0x7FFF;
				int high = sections & ~0x7FFF;
				toSend = new SPacketChunkData[] { low != 0 ? new SPacketChunkData(chunk, low) : null, high != 0 ? new SPacketChunkData(chunk, high) : null };
				packets.put(sections, toSend);
			}
			for (SPacketChunkData packet : toSend)
			{
				if (packet != null)
				{
					playerMP.connection.sendPacket(packet);
				}
			}
		}
	}

	private void unfreezeLayer(Chunk chunk, LayerColumn column, StackedLayer layer)
	{
		int index = layer.entry.index;
		column.frozenLayers &= ~(1 << index);
		column.frozenSections = frozenSectionsOf(column);
		column.untickPending &= ~(1 << index);
		setRandomTicks(chunk, layer, true);

		NBTTagList ticks = column.frozenTicks[index];
		column.frozenTicks[index] = null;
		if (ticks != null)
		{
			for (int i = 0; i < ticks.tagCount(); i++)
			{
				NBTTagCompound tick = ticks.getCompoundTagAt(i);
				Block block = tick.hasKey("i", 8) ? Block.getBlockFromName(tick.getString("i")) : Block.getBlockById(tick.getInteger("i"));
				if (block != null)
				{
					this.world.scheduleBlockUpdate(new BlockPos(tick.getInteger("x"), tick.getInteger("y"), tick.getInteger("z")), block,
						tick.getInteger("t"), tick.getInteger("p"));
				}
			}
		}

		List<TileEntity> ticking = this.world.tickableTileEntities;
		for (TileEntity tileEntity : chunk.getTileEntityMap().values())
		{
			if (tileEntity instanceof ITickable && !tileEntity.isInvalid() && layer.config.minY <= tileEntity.getPos().getY()
				&& tileEntity.getPos().getY() <= layer.config.maxY && !ticking.contains(tileEntity))
			{
				ticking.add(tileEntity);
			}
		}

		restoreEntities(column, index);
	}

	private void restoreEntities(LayerColumn column, int index)
	{
		NBTTagList entities = column.frozenEntities[index];
		column.frozenEntities[index] = null;
		if (entities == null)
		{
			return;
		}
		for (int i = 0; i < entities.tagCount(); i++)
		{
			try
			{
				AnvilChunkLoader.readWorldEntity(entities.getCompoundTagAt(i), this.world, true);
			}
			catch (RuntimeException e)
			{
				OTG.log(LogMarker.WARN, "An entity of a frozen dimension layer couldn't be put back: " + e);
			}
		}
	}

	// Freezing layers

	private void freezeLayer(Chunk chunk, LayerColumn column, StackedLayer layer)
	{
		int index = layer.entry.index;
		column.frozenLayers |= 1 << index;
		column.frozenSections = frozenSectionsOf(column);
		setRandomTicks(chunk, layer, false);

		Collection<Entity>[] lists = chunk.getEntityLists();
		for (int s = Math.max(0, layer.config.minY >> 4); s <= layer.config.maxY >> 4 && s < lists.length; s++)
		{
			for (Entity entity : new ArrayList<Entity>(lists[s]))
			{
				if (!entity.isRiding() && !(entity instanceof EntityPlayer) && !hasPlayerPassenger(entity) && !entity.isDead)
				{
					parkEntity(entity, column, index);
				}
			}
		}
		this.ticksToTake.merge(ChunkPos.asLong(chunk.x, chunk.z), 1 << index, (a, b) -> a | b);
		column.untickPending |= 1 << index;
		this.untickQueue.add(chunk);
		chunk.markDirty();
	}

	private static boolean hasPlayerPassenger(Entity entity)
	{
		for (Entity passenger : entity.getRecursivePassengers())
		{
			if (passenger instanceof EntityPlayer)
			{
				return true;
			}
		}
		return false;
	}

	/** Puts away an entity (with its passengers) of a frozen or not yet generated layer, as if its chunk had unloaded. */
	private void parkEntity(Entity entity, LayerColumn column, int index)
	{
		NBTTagCompound tag = new NBTTagCompound();
		if (entity.writeToNBTOptional(tag))
		{
			keep(column.frozenEntities, index, tag);
		}
		List<Entity> all = new ArrayList<Entity>();
		all.add(entity);
		all.addAll(entity.getRecursivePassengers());
		for (Entity part : all)
		{
			Chunk in = this.world.getChunkProvider().getLoadedChunk(part.chunkCoordX, part.chunkCoordZ);
			if (part.addedToChunk && in != null)
			{
				in.removeEntity(part);
				in.markDirty();
			}
			part.addedToChunk = false;
		}
		this.world.unloadEntities(all);
	}

	/** Puts away entities that moved into a part of a chunk whose layer is frozen or not generated. */
	private void parkStrayEntities()
	{
		for (Entity entity : new ArrayList<Entity>(this.world.loadedEntityList))
		{
			if (entity instanceof EntityPlayer || entity.isDead || entity.isRiding() || !entity.addedToChunk)
			{
				continue;
			}
			int bit = layerBitAt(entity.posY);
			if (bit == 0)
			{
				continue;
			}
			Chunk chunk = this.world.getChunkProvider().getLoadedChunk(entity.chunkCoordX, entity.chunkCoordZ);
			LayerColumn column = LayerColumn.get(chunk);
			int index = Integer.numberOfTrailingZeros(bit);
			if (column != null && !column.isLive(index) && !hasPlayerPassenger(entity))
			{
				parkEntity(entity, column, index);
			}
		}
	}

	private static void keep(NBTTagList[] lists, int index, NBTTagCompound tag)
	{
		if (lists[index] == null)
		{
			lists[index] = new NBTTagList();
		}
		lists[index].appendTag(tag);
	}

	/** Turns random block ticks of a layer's sections off (frozen) or back on. */
	private static void setRandomTicks(Chunk chunk, StackedLayer layer, boolean on)
	{
		ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
		for (int s = Math.max(0, layer.config.minY >> 4); s <= layer.config.maxY >> 4 && s < sections.length; s++)
		{
			ExtendedBlockStorage section = sections[s];
			if (section == Chunk.NULL_BLOCK_STORAGE)
			{
				continue;
			}
			if (on)
			{
				section.recalculateRefCounts();
			}
			else if (tickRefCount != null)
			{
				try
				{
					tickRefCount.setInt(section, 0);
				}
				catch (IllegalAccessException e)
				{
					// Then random ticks go on; the blocks still can't change.
				}
			}
		}
	}

	/** Takes the block entities of frozen layers off the world's ticking list. Not while block entities tick. */
	private void processUnticks()
	{
		if (this.untickQueue.isEmpty())
		{
			return;
		}
		Set<TileEntity> stop = Collections.newSetFromMap(new IdentityHashMap<TileEntity, Boolean>());
		for (Chunk chunk : this.untickQueue)
		{
			LayerColumn column = LayerColumn.get(chunk);
			if (column == null || !chunk.isLoaded())
			{
				continue;
			}
			int layers = column.untickPending & column.frozenLayers;
			column.untickPending = 0;
			if (layers == 0)
			{
				continue;
			}
			for (TileEntity tileEntity : chunk.getTileEntityMap().values())
			{
				if ((layers & layerBitAt(tileEntity.getPos().getY())) != 0)
				{
					stop.add(tileEntity);
				}
			}
		}
		this.untickQueue.clear();
		if (!stop.isEmpty())
		{
			this.world.tickableTileEntities.removeAll(stop);
		}
	}

	/** Takes the scheduled block updates of frozen layers out of the world, keeping those of layers frozen just now. */
	@SuppressWarnings("unchecked")
	private void processTicks()
	{
		if ((this.ticksToTake.isEmpty() && this.ticksToDrop.isEmpty()) || pendingTicksTree == null)
		{
			this.ticksToTake.clear();
			this.ticksToDrop.clear();
			return;
		}
		Collection<NextTickListEntry> tree;
		Set<NextTickListEntry> hash;
		try
		{
			tree = (Collection<NextTickListEntry>) pendingTicksTree.get(this.world);
			hash = (Set<NextTickListEntry>) pendingTicksHash.get(this.world);
		}
		catch (IllegalAccessException e)
		{
			this.ticksToTake.clear();
			this.ticksToDrop.clear();
			return;
		}
		long now = this.world.getTotalWorldTime();
		for (Iterator<NextTickListEntry> iterator = tree.iterator(); iterator.hasNext();)
		{
			NextTickListEntry entry = iterator.next();
			BlockPos pos = entry.position;
			long key = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
			Integer take = this.ticksToTake.get(key);
			Integer drop = this.ticksToDrop.get(key);
			if (take == null && drop == null)
			{
				continue;
			}
			int bit = layerBitAt(pos.getY());
			if (take != null && (take & bit) != 0)
			{
				Chunk chunk = this.world.getChunkProvider().getLoadedChunk(pos.getX() >> 4, pos.getZ() >> 4);
				LayerColumn column = LayerColumn.get(chunk);
				ResourceLocation name = Block.REGISTRY.getNameForObject(entry.getBlock());
				if (column != null && name != null)
				{
					NBTTagCompound tick = new NBTTagCompound();
					tick.setString("i", name.toString());
					tick.setInteger("x", pos.getX());
					tick.setInteger("y", pos.getY());
					tick.setInteger("z", pos.getZ());
					tick.setInteger("t", (int) (entry.scheduledTime - now));
					tick.setInteger("p", entry.priority);
					keep(column.frozenTicks, Integer.numberOfTrailingZeros(bit), tick);
				}
			}
			else if (drop == null || (drop & bit) == 0)
			{
				continue;
			}
			iterator.remove();
			hash.remove(entry);
		}
		this.ticksToTake.clear();
		this.ticksToDrop.clear();
	}

	// Population

	/** Vanilla populates a chunk: each layer that can be populated there is. */
	void populateFromVanilla(int chunkX, int chunkZ)
	{
		if (this.populating > 0)
		{
			this.populateChecks.add(ChunkPos.asLong(chunkX, chunkZ));
			return;
		}
		for (StackedLayer layer : this.layered.getLayers())
		{
			tryPopulate(layer, chunkX, chunkZ);
		}
	}

	private void processPopulateChecks()
	{
		int budget = 64;
		while (!this.populateChecks.isEmpty() && budget-- > 0 && this.populating == 0)
		{
			Iterator<Long> iterator = this.populateChecks.iterator();
			long key = iterator.next();
			iterator.remove();
			for (StackedLayer layer : this.layered.getLayers())
			{
				tryPopulate(layer, LayerResidency.keyX(key), LayerResidency.keyZ(key));
			}
		}
	}

	/**
	 * Populates a layer of the square of four chunks starting at the given
	 * chunk, if the four are loaded and have the layer generated and it wasn't
	 * populated there yet.
	 */
	private void tryPopulate(StackedLayer layer, int chunkX, int chunkZ)
	{
		if (!layer.isGenerated())
		{
			return;
		}
		int index = layer.entry.index;
		Chunk[] chunks = new Chunk[4];
		LayerColumn[] columns = new LayerColumn[4];
		for (int i = 0; i < 4; i++)
		{
			chunks[i] = this.world.getChunkProvider().getLoadedChunk(chunkX + (i & 1), chunkZ + (i >> 1));
			columns[i] = LayerColumn.get(chunks[i]);
			if (columns[i] == null || !columns[i].isGenerated(index))
			{
				return;
			}
		}
		if (columns[0].isPopulated(index))
		{
			return;
		}
		// Population writes to all four: they must be live.
		for (int i = 0; i < 4; i++)
		{
			if (columns[i].isFrozen(index))
			{
				makeLive(chunks[i], columns[i], 1 << index, false);
			}
		}
		columns[0].flags[index] |= LayerColumn.POPULATED;
		chunks[0].markDirty();
		this.populating++;
		try
		{
			this.layered.populateLayer(layer, chunkX, chunkZ);
		}
		finally
		{
			this.populating--;
		}
	}

	/**
	 * Called for each chunk a layer's world hands out. While the layer
	 * populates, a chunk it may write to gets the layer generated and live.
	 */
	void prepareForWrite(StackedLayer layer, Chunk chunk)
	{
		if (this.populating == 0)
		{
			return;
		}
		LayerColumn column = LayerColumn.get(chunk);
		int bit = 1 << layer.entry.index;
		if (column != null && !column.isLive(layer.entry.index))
		{
			makeLive(chunk, column, bit, false);
		}
	}

	/**
	 * Makes a layer live (and generated) in the chunks around a spot right
	 * away, loading them if needed: for players arriving there.
	 */
	void ensureLive(StackedLayer layer, int blockX, int blockZ, int radius)
	{
		long now = this.world.getTotalWorldTime();
		int chunkX = blockX >> 4;
		int chunkZ = blockZ >> 4;
		for (int dx = -radius; dx <= radius; dx++)
		{
			for (int dz = -radius; dz <= radius; dz++)
			{
				Chunk chunk = this.world.getChunkProvider().provideChunk(chunkX + dx, chunkZ + dz);
				LayerColumn column = LayerColumn.get(chunk);
				if (column != null)
				{
					column.lastWanted[layer.entry.index] = now;
					if (!column.isLive(layer.entry.index))
					{
						makeLive(chunk, column, 1 << layer.entry.index, true);
					}
				}
			}
		}
		processPopulateChecks();
	}

	/** Watches block changes in the floors and ceilings of layers, which decide what can be seen from where. */
	private final class Listener implements IWorldEventListener
	{
		@Override
		public void notifyBlockUpdate(World world, BlockPos pos, IBlockState oldState, IBlockState newState, int flags)
		{
			Chunk chunk = LayerResidency.this.world.getChunkProvider().getLoadedChunk(pos.getX() >> 4, pos.getZ() >> 4);
			LayerColumn column = LayerColumn.get(chunk);
			if (column == null)
			{
				return;
			}
			int y = pos.getY();
			for (StackedLayer layer : LayerResidency.this.layered.getLayers())
			{
				if (y == layer.config.minY || y == layer.config.maxY)
				{
					column.openingsDirty = true;
				}
			}
		}

		@Override
		public void notifyLightSet(BlockPos pos) { }

		@Override
		public void markBlockRangeForRenderUpdate(int x1, int y1, int z1, int x2, int y2, int z2) { }

		@Override
		public void playSoundToAllNearExcept(EntityPlayer player, SoundEvent sound, SoundCategory category, double x, double y, double z, float volume, float pitch) { }

		@Override
		public void playRecord(SoundEvent sound, BlockPos pos) { }

		@Override
		public void spawnParticle(int particleID, boolean ignoreRange, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, int... parameters) { }

		@Override
		public void spawnParticle(int id, boolean ignoreRange, boolean minimiseParticleLevel, double x, double y, double z, double xSpeed, double ySpeed,
			double zSpeed, int... parameters) { }

		@Override
		public void onEntityAdded(Entity entity) { }

		@Override
		public void onEntityRemoved(Entity entity) { }

		@Override
		public void broadcastSound(int soundID, BlockPos pos, int data) { }

		@Override
		public void playEvent(EntityPlayer player, int type, BlockPos pos, int data) { }

		@Override
		public void sendBlockBreakProgress(int breakerId, BlockPos pos, int progress) { }
	}
}
