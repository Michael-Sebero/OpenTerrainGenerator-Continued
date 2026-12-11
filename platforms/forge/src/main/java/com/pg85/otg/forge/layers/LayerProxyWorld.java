package com.pg85.otg.forge.layers;

import java.io.File;

import com.pg85.otg.OTG;
import com.pg85.otg.logging.LogMarker;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Biomes;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.village.VillageCollection;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.chunk.storage.AnvilChunkLoader;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldInfo;

/**
 * The hidden world of one dimension layer. The layer's generator (of the
 * Nether, a modded dimension, a world type or an OTG preset) generates and
 * populates in this world as if it were its own dimension, at its own heights.
 * Every block it reads or writes is moved by the layer's offset into the real
 * world, so the result ends up in the layer's place there.
 * <p>
 * This world is never registered as a dimension (see
 * OTGHooks.setWorldFromConstructor), ticked or saved; its chunks are views of
 * the real world's chunks.
 */
public class LayerProxyWorld extends WorldServer
{
	private static final IBlockState AIR = Blocks.AIR.getDefaultState();

	/** Passes data into methods the WorldServer constructor calls before this class's fields are set. */
	private static final ThreadLocal<Construction> CONSTRUCTING = new ThreadLocal<Construction>();

	private static final class Construction
	{
		WorldServer real;
		LayerBounds bounds;
		File directory;
		boolean delegatingGenerator;
		LayerChunkProvider chunkProvider;
	}

	public final WorldServer real;
	public final LayerBounds bounds;
	/** The OTG world generating in this world, for Self and Preset layers. */
	public com.pg85.otg.forge.world.ForgeWorld otgWorld;
	/** The layer this world generates. */
	StackedLayer owner;
	private final File directory;
	private final LayerChunkProvider layerChunkProvider;

	/**
	 * Makes a layer world.
	 * @param providerDimension The dimension whose WorldProvider (and so generator) is used.
	 * @param delegatingGenerator True to leave the generator empty, to be set with
	 *                            {@link #setGenerator(IChunkGenerator)}; false to use the provider's.
	 */
	public static LayerProxyWorld create(WorldServer real, LayerBounds bounds, int providerDimension, WorldInfo info, File directory,
		boolean delegatingGenerator)
	{
		Construction construction = new Construction();
		construction.real = real;
		construction.bounds = bounds;
		construction.directory = directory;
		construction.delegatingGenerator = delegatingGenerator;
		CONSTRUCTING.set(construction);
		try
		{
			return new LayerProxyWorld(construction, providerDimension, info);
		} finally {
			CONSTRUCTING.remove();
		}
	}

	private LayerProxyWorld(Construction construction, int providerDimension, WorldInfo info)
	{
		super(construction.real.getMinecraftServer(), new LayerSaveHandler(construction.real.getSaveHandler(), construction.directory, info),
			info, providerDimension, construction.real.profiler);
		this.real = construction.real;
		this.bounds = construction.bounds;
		this.directory = construction.directory;
		this.layerChunkProvider = construction.chunkProvider;

		// What WorldServer.init() would set up, without the parts only a real dimension needs.
		this.mapStorage = new MapStorage(this.saveHandler);
		this.lootTable = this.real.getLootTableManager();
		this.worldScoreboard = this.real.getScoreboard();
		this.villageCollection = new VillageCollection(this);
		try
		{
			this.initCapabilities();
		}
		catch (RuntimeException e)
		{
			OTG.log(LogMarker.WARN, "A mod failed to attach capabilities to a dimension layer's world: " + e);
		}
	}

	@Override
	protected IChunkProvider createChunkProvider()
	{
		// Called by the WorldServer constructor, before this class's fields are set.
		Construction construction = CONSTRUCTING.get();
		IChunkGenerator generator;
		if (construction.delegatingGenerator)
		{
			generator = new DelegatingChunkGenerator(this);
		} else {
			try
			{
				generator = this.provider.createChunkGenerator();
			}
			catch (RuntimeException e)
			{
				OTG.log(LogMarker.ERROR, "The generator of dimension " + this.provider.getDimension() + " could not be made for a dimension layer,"
					+ " the layer will be empty: " + e);
				OTG.printStackTrace(LogMarker.ERROR, e);
				generator = new DelegatingChunkGenerator(this);
			}
		}
		construction.chunkProvider = new LayerChunkProvider(this, construction.real, construction.bounds, generator);
		return construction.chunkProvider;
	}

	@Override
	public File getChunkSaveLocation()
	{
		// Called by the WorldServer constructor, before this class's fields are set.
		Construction construction = CONSTRUCTING.get();
		return construction != null ? construction.directory : this.directory;
	}

	public IChunkGenerator getGenerator()
	{
		return this.layerChunkProvider.chunkGenerator;
	}

	/** Sets the generator of a world made with a delegating generator. */
	public void setGenerator(IChunkGenerator generator)
	{
		((DelegatingChunkGenerator) this.layerChunkProvider.chunkGenerator).setTarget(generator);
	}

	public LayerChunkProvider getLayerChunkProvider()
	{
		return this.layerChunkProvider;
	}

	/** The layer view of a real chunk. */
	public Chunk getProxyChunk(Chunk realChunk)
	{
		return this.layerChunkProvider.wrap(realChunk);
	}

	// Height

	@Override
	public int getHeight()
	{
		// Fields aren't set while the WorldServer constructor runs, which can call some of these methods.
		if (this.bounds == null)
		{
			return super.getHeight();
		}
		return this.bounds.getSourceWorldHeight();
	}

	@Override
	public int getActualHeight()
	{
		return Math.min(this.provider.getActualHeight(), getHeight());
	}

	@Override
	public boolean isOutsideBuildHeight(BlockPos pos)
	{
		if (this.bounds == null)
		{
			return super.isOutsideBuildHeight(pos);
		}
		return pos.getY() < 0 || pos.getY() >= getHeight();
	}

	@Override
	protected boolean isChunkLoaded(int x, int z, boolean allowEmpty)
	{
		if (this.real == null)
		{
			return false;
		}
		return this.real.getChunkProvider().chunkExists(x, z);
	}

	// Blocks

	@Override
	public IBlockState getBlockState(BlockPos pos)
	{
		if (this.bounds == null)
		{
			return AIR;
		}
		return this.bounds.containsSource(pos.getY()) ? this.real.getBlockState(this.bounds.toReal(pos)) : AIR;
	}

	@Override
	public boolean setBlockState(BlockPos pos, IBlockState newState, int flags)
	{
		if (!this.bounds.containsSource(pos.getY()))
		{
			return false;
		}
		return this.real.setBlockState(this.bounds.toReal(pos), newState, flags);
	}

	@Override
	public boolean destroyBlock(BlockPos pos, boolean dropBlock)
	{
		return this.bounds.containsSource(pos.getY()) && this.real.destroyBlock(this.bounds.toReal(pos), dropBlock);
	}

	@Override
	public TileEntity getTileEntity(BlockPos pos)
	{
		return this.bounds.containsSource(pos.getY()) ? this.real.getTileEntity(this.bounds.toReal(pos)) : null;
	}

	@Override
	public void setTileEntity(BlockPos pos, TileEntity tileEntityIn)
	{
		if (this.bounds.containsSource(pos.getY()))
		{
			this.real.setTileEntity(this.bounds.toReal(pos), tileEntityIn);
		}
	}

	@Override
	public void removeTileEntity(BlockPos pos)
	{
		if (this.bounds.containsSource(pos.getY()))
		{
			this.real.removeTileEntity(this.bounds.toReal(pos));
		}
	}

	@Override
	public void markAndNotifyBlock(BlockPos pos, Chunk chunk, IBlockState oldState, IBlockState newState, int flags)
	{
		if (!this.bounds.containsSource(pos.getY()))
		{
			return;
		}
		Chunk realChunk = chunk instanceof LayerProxyChunk ? ((LayerProxyChunk) chunk).real : null;
		BlockPos realPos = this.bounds.toReal(pos);
		if (realChunk == null)
		{
			realChunk = this.real.getChunk(realPos);
		}
		this.real.markAndNotifyBlock(realPos, realChunk, oldState, newState, flags);
	}

	@Override
	public void notifyBlockUpdate(BlockPos pos, IBlockState oldState, IBlockState newState, int flags)
	{
		if (this.bounds.containsSource(pos.getY()))
		{
			this.real.notifyBlockUpdate(this.bounds.toReal(pos), oldState, newState, flags);
		}
	}

	@Override
	public void notifyNeighborsOfStateChange(BlockPos pos, Block blockType, boolean updateObservers)
	{
		this.real.notifyNeighborsOfStateChange(this.bounds.toReal(pos), blockType, updateObservers);
	}

	@Override
	public void notifyNeighborsRespectDebug(BlockPos pos, Block blockType, boolean updateObservers)
	{
		this.real.notifyNeighborsRespectDebug(this.bounds.toReal(pos), blockType, updateObservers);
	}

	@Override
	public void neighborChanged(BlockPos pos, Block blockIn, BlockPos fromPos)
	{
		if (this.bounds.containsSource(pos.getY()))
		{
			this.real.neighborChanged(this.bounds.toReal(pos), blockIn, this.bounds.toReal(fromPos));
		}
	}

	@Override
	public void observedNeighborChanged(BlockPos pos, Block changedBlock, BlockPos changedBlockPos)
	{
		if (this.bounds.containsSource(pos.getY()))
		{
			this.real.observedNeighborChanged(this.bounds.toReal(pos), changedBlock, this.bounds.toReal(changedBlockPos));
		}
	}

	@Override
	public void updateComparatorOutputLevel(BlockPos pos, Block blockIn)
	{
		if (this.bounds.containsSource(pos.getY()))
		{
			this.real.updateComparatorOutputLevel(this.bounds.toReal(pos), blockIn);
		}
	}

	@Override
	public void markBlockRangeForRenderUpdate(BlockPos rangeMin, BlockPos rangeMax) { }

	@Override
	public void markBlockRangeForRenderUpdate(int x1, int y1, int z1, int x2, int y2, int z2) { }

	@Override
	public void addBlockEvent(BlockPos pos, Block blockIn, int eventID, int eventParam)
	{
		if (this.bounds.containsSource(pos.getY()))
		{
			this.real.addBlockEvent(this.bounds.toReal(pos), blockIn, eventID, eventParam);
		}
	}

	// Block ticks

	@Override
	public void scheduleUpdate(BlockPos pos, Block blockIn, int delay)
	{
		if (this.bounds.containsSource(pos.getY()))
		{
			this.real.scheduleUpdate(this.bounds.toReal(pos), blockIn, delay);
		}
	}

	@Override
	public void scheduleBlockUpdate(BlockPos pos, Block blockIn, int delay, int priority)
	{
		if (this.bounds.containsSource(pos.getY()))
		{
			this.real.scheduleBlockUpdate(this.bounds.toReal(pos), blockIn, delay, priority);
		}
	}

	@Override
	public void updateBlockTick(BlockPos pos, Block blockIn, int delay, int priority)
	{
		if (this.bounds.containsSource(pos.getY()))
		{
			this.real.updateBlockTick(this.bounds.toReal(pos), blockIn, delay, priority);
		}
	}

	@Override
	public boolean isBlockTickPending(BlockPos pos, Block blockType)
	{
		return this.bounds.containsSource(pos.getY()) && this.real.isBlockTickPending(this.bounds.toReal(pos), blockType);
	}

	@Override
	public boolean isUpdateScheduled(BlockPos pos, Block blk)
	{
		return this.bounds.containsSource(pos.getY()) && this.real.isUpdateScheduled(this.bounds.toReal(pos), blk);
	}

	// Light

	private int lightOutsideLayer(EnumSkyBlock type)
	{
		if (this.provider == null)
		{
			return 0;
		}
		return type == EnumSkyBlock.SKY && this.provider.hasSkyLight() ? 15 : 0;
	}

	@Override
	public int getLightFor(EnumSkyBlock type, BlockPos pos)
	{
		return this.bounds != null && this.bounds.containsSource(pos.getY()) ? this.real.getLightFor(type, this.bounds.toReal(pos)) : lightOutsideLayer(type);
	}

	@Override
	public void setLightFor(EnumSkyBlock type, BlockPos pos, int lightValue)
	{
		if (this.bounds.containsSource(pos.getY()))
		{
			this.real.setLightFor(type, this.bounds.toReal(pos), lightValue);
		}
	}

	@Override
	public int getLightFromNeighborsFor(EnumSkyBlock type, BlockPos pos)
	{
		return this.bounds != null && this.bounds.containsSource(pos.getY()) ? this.real.getLightFromNeighborsFor(type, this.bounds.toReal(pos)) : lightOutsideLayer(type);
	}

	@Override
	public int getLight(BlockPos pos)
	{
		return this.bounds != null && this.bounds.containsSource(pos.getY()) ? this.real.getLight(this.bounds.toReal(pos)) : lightOutsideLayer(EnumSkyBlock.SKY);
	}

	@Override
	public int getLight(BlockPos pos, boolean checkNeighbors)
	{
		return this.bounds != null && this.bounds.containsSource(pos.getY()) ? this.real.getLight(this.bounds.toReal(pos), checkNeighbors) : lightOutsideLayer(EnumSkyBlock.SKY);
	}

	@Override
	public int getLightFromNeighbors(BlockPos pos)
	{
		return this.bounds.containsSource(pos.getY()) ? this.real.getLightFromNeighbors(this.bounds.toReal(pos)) : lightOutsideLayer(EnumSkyBlock.SKY);
	}

	@Override
	public int getCombinedLight(BlockPos pos, int lightValue)
	{
		return this.bounds.containsSource(pos.getY()) ? this.real.getCombinedLight(this.bounds.toReal(pos), lightValue) : lightOutsideLayer(EnumSkyBlock.SKY) << 20;
	}

	@Override
	public boolean checkLight(BlockPos pos)
	{
		return this.bounds.containsSource(pos.getY()) && this.real.checkLight(this.bounds.toReal(pos));
	}

	@Override
	public boolean checkLightFor(EnumSkyBlock lightType, BlockPos pos)
	{
		return this.bounds.containsSource(pos.getY()) && this.real.checkLightFor(lightType, this.bounds.toReal(pos));
	}

	// Biomes

	@Override
	public Biome getBiomeForCoordsBody(BlockPos pos)
	{
		return this.getBiomeProvider().getBiome(pos, Biomes.PLAINS);
	}

	// Entities

	@Override
	public boolean spawnEntity(Entity entity)
	{
		if (entity instanceof EntityPlayer)
		{
			return false;
		}
		// The entity was made for this world; make it again, from its saved data, in the real world.
		NBTTagCompound tag = new NBTTagCompound();
		if (!entity.writeToNBTOptional(tag))
		{
			return false;
		}
		Entity realEntity = AnvilChunkLoader.readWorldEntityPos(tag, this.real, entity.posX, entity.posY + this.bounds.offset, entity.posZ, true);
		return realEntity != null;
	}

	// Time, difficulty

	@Override
	public long getTotalWorldTime()
	{
		return this.real != null ? this.real.getTotalWorldTime() : super.getTotalWorldTime();
	}

	@Override
	public long getWorldTime()
	{
		return this.real != null ? this.real.getWorldTime() : super.getWorldTime();
	}

	@Override
	public EnumDifficulty getDifficulty()
	{
		return this.real != null ? this.real.getDifficulty() : super.getDifficulty();
	}

	@Override
	public DifficultyInstance getDifficultyForLocation(BlockPos pos)
	{
		if (this.real == null)
		{
			return super.getDifficultyForLocation(pos);
		}
		return this.real.getDifficultyForLocation(this.bounds.toReal(pos));
	}

	// Layer worlds don't tick or save.

	@Override
	public void tick() { }

	@Override
	public void updateEntities() { }

	@Override
	public boolean tickUpdates(boolean runAllPending)
	{
		return false;
	}

	/** Saves the data of this layer's generator, such as where its structures are. */
	public void saveLayerData()
	{
		try
		{
			this.perWorldStorage.saveAllData();
			this.mapStorage.saveAllData();
		}
		catch (RuntimeException e)
		{
			OTG.log(LogMarker.WARN, "Could not save the data of a dimension layer: " + e);
		}
	}
}
