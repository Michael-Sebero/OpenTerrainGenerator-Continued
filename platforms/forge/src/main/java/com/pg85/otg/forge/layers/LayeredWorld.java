package com.pg85.otg.forge.layers;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.pg85.otg.OTG;
import com.pg85.otg.configuration.world.DimensionLayer;
import com.pg85.otg.configuration.world.DimensionLayer.SourceType;
import com.pg85.otg.forge.asm.excluded.IOTGLayeredChunk;
import com.pg85.otg.forge.world.ForgeWorld;
import com.pg85.otg.logging.LogMarker;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.init.Biomes;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.Biome.SpawnListEntry;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraft.world.gen.IChunkGenerator;

/**
 * A world made of stacked dimension layers. Each chunk is put together from
 * the chunks the layers' generators make, moved to the layers' heights; each
 * layer populates its own part, spawns its own mobs and keeps its own
 * structures and biomes.
 */
public final class LayeredWorld
{
	private static final IBlockState AIR = Blocks.AIR.getDefaultState();
	private static final String BIOMES_TAG = "OTGLayerBiomes";

	public final WorldServer real;
	public final ForgeWorld container;
	public final LayerLayout layout;
	private final List<StackedLayer> layers;
	/** Layer at each chunk section, null for the gaps. */
	private final StackedLayer[] layerBySection = new StackedLayer[LayerLayout.SECTIONS];
	/** Layer whose biomes go into the chunk's own biome array. */
	private final StackedLayer mainLayer;
	private final long seed;
	/** Which layers of which chunks are live, generated or frozen. */
	final LayerResidency residency;
	/** Weather of the layers other than the main one. */
	final LayerWeather weather;

	LayeredWorld(WorldServer real, ForgeWorld container, List<DimensionLayer> configs)
	{
		this.real = real;
		this.container = container;
		this.seed = real.getSeed();

		List<LayerLayout.Entry> entries = new ArrayList<LayerLayout.Entry>();
		List<StackedLayer> layers = new ArrayList<StackedLayer>();
		for (DimensionLayer config : configs)
		{
			LayerLayout.Entry entry = new LayerLayout.Entry();
			entry.minY = config.minY;
			entry.maxY = config.maxY;
			entry.sourceY = config.sourceY;
			entry.sourceType = config.sourceType;
			entry.spawn = config.spawn;
			entries.add(entry);
			layers.add(new StackedLayer(config, entry));
		}
		this.layout = new LayerLayout(entries);
		this.layers = Collections.unmodifiableList(layers);

		File layersDirectory = new File(real.getChunkSaveLocation(), "otg_layers");
		for (StackedLayer layer : this.layers)
		{
			OTG.log(LogMarker.INFO, "Loading dimension layer " + layer.config + " of world " + container.getName());
			layer.load(real, container, layersDirectory);
			for (int section = layer.config.minY >> 4; section <= layer.config.maxY >> 4 && section < LayerLayout.SECTIONS; section++)
			{
				this.layerBySection[section] = layer;
			}
		}

		StackedLayer main = null;
		for (StackedLayer layer : this.layers)
		{
			if (layer.config.spawn)
			{
				main = layer;
			}
		}
		if (main == null)
		{
			for (StackedLayer layer : this.layers)
			{
				if (layer.isGenerated() && (main == null || layer.config.getHeight() > main.config.getHeight()))
				{
					main = layer;
				}
			}
		}
		this.mainLayer = main;
		this.layout.mainIndex = getSpawnLayer().entry.index;
		real.setSeaLevel(getSpawnLayer().getSeaLevel());
		this.residency = new LayerResidency(this);
		this.weather = new LayerWeather(this, new File(layersDirectory, "weather.dat"));
	}

	/** The layer that has the world's own weather: the spawn layer. */
	public StackedLayer getMainLayer()
	{
		return getSpawnLayer();
	}

	public List<StackedLayer> getLayers()
	{
		return this.layers;
	}

	/** The layer at the given real y, or null between layers. */
	public StackedLayer getLayerAt(int y)
	{
		int section = y >> 4;
		return section >= 0 && section < LayerLayout.SECTIONS ? this.layerBySection[section] : null;
	}

	/** The layer at the given real y, or the nearest one. */
	public StackedLayer getNearestLayer(double y)
	{
		LayerLayout.Entry entry = this.layout.getNearestLayer(y);
		return entry == null ? null : this.layers.get(entry.index);
	}

	public StackedLayer getSpawnLayer()
	{
		for (StackedLayer layer : this.layers)
		{
			if (layer.config.spawn)
			{
				return layer;
			}
		}
		return this.mainLayer != null ? this.mainLayer : this.layers.get(0);
	}

	/** The layer whose source matches the given dimension, for portals. */
	public StackedLayer getLayerForDimension(int dimension)
	{
		for (StackedLayer layer : this.layers)
		{
			if (layer.config.capturePortals && layer.config.sourceType == SourceType.Dimension && layer.proxy != null
				&& layer.proxy.provider.getDimension() == dimension)
			{
				return layer;
			}
		}
		return null;
	}

	// Generation

	/**
	 * Makes a chunk with the layers that players near it are in, and the layers
	 * that can be seen from those through their open floors or ceilings (the sky
	 * above a surface, say). The other layers stay empty and frozen until
	 * someone can see them; see {@link LayerResidency}.
	 */
	public Chunk generateChunk(int chunkX, int chunkZ)
	{
		Chunk chunk = new Chunk(this.real, chunkX, chunkZ);
		LayerColumn column = new LayerColumn(this.layers.size());
		LayerColumn.set(chunk, column);

		Chunk[] sources = new Chunk[this.layers.size()];
		generateLayers(chunk, column, this.residency.layersToGenerate(chunkX, chunkZ), sources);

		Biome[][] biomes = new Biome[LayerLayout.SECTIONS][];
		Biome[] mainBiomes = null;
		for (StackedLayer layer : this.layers)
		{
			Chunk source = sources[layer.entry.index];
			Biome[] perColumn = source != null ? toBiomes(source.getBiomeArray()) : getLayerBiomes(layer, chunkX, chunkZ);
			for (int s = layer.config.minY >> 4; s <= layer.config.maxY >> 4 && s < LayerLayout.SECTIONS; s++)
			{
				biomes[s] = perColumn;
			}
			if (layer == this.mainLayer)
			{
				mainBiomes = perColumn;
			}
		}
		// Gaps take the biomes of the nearest layer.
		for (int s = 0; s < LayerLayout.SECTIONS; s++)
		{
			if (biomes[s] == null)
			{
				StackedLayer nearest = getNearestLayer((s << 4) + 8);
				biomes[s] = nearest != null ? biomes[nearest.config.minY >> 4] : null;
			}
		}
		if (mainBiomes != null)
		{
			byte[] ids = chunk.getBiomeArray();
			for (int i = 0; i < 256; i++)
			{
				ids[i] = (byte) Biome.getIdForBiome(mainBiomes[i]);
			}
		}
		((IOTGLayeredChunk) chunk).otgSetLayerBiomes(biomes);
		column.frozenSections = this.residency.frozenSectionsOf(column);
		chunk.generateSkylightMap();
		return chunk;
	}

	/**
	 * Generates layers in a chunk that is loaded and may have been sent to
	 * players, along with the layers that can then be seen from them.
	 * @return The chunk sections whose blocks were changed.
	 */
	int generateLayersInLoadedChunk(Chunk chunk, LayerColumn column, int layerMask)
	{
		int changed = generateLayers(chunk, column, layerMask, new Chunk[this.layers.size()]);
		if (changed != 0)
		{
			chunk.generateSkylightMap();
			lightSources(chunk, changed);
			chunk.markDirty();
			column.invalidateCaches();
		}
		return changed;
	}

	/**
	 * Lights the light sources in the given sections of a loaded chunk. Their
	 * blocks were written straight into new sections with no block light, and
	 * a chunk's light is only worked out once, when it loads, so without this
	 * lava, glowstone and torches in them stay dark until something next to
	 * them changes.
	 */
	private void lightSources(Chunk chunk, int sectionMask)
	{
		ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int s = 0; s < sections.length; s++)
		{
			ExtendedBlockStorage storage = sections[s];
			if ((sectionMask & 1 << s) == 0 || storage == Chunk.NULL_BLOCK_STORAGE || storage.isEmpty())
			{
				continue;
			}
			for (int y = 0; y < 16; y++)
			{
				for (int z = 0; z < 16; z++)
				{
					for (int x = 0; x < 16; x++)
					{
						IBlockState state = storage.get(x, y, z);
						if (state.getBlock() == Blocks.AIR)
						{
							continue;
						}
						pos.setPos((chunk.x << 4) + x, (s << 4) + y, (chunk.z << 4) + z);
						if (state.getLightValue(this.real, pos) > 0)
						{
							this.real.checkLightFor(EnumSkyBlock.BLOCK, pos);
						}
					}
				}
			}
		}
	}

	/**
	 * Generates the given layers, those that can be seen from them, and the
	 * openings between them, into the chunk's sections.
	 * @param sources Receives the chunks made by the layers' generators.
	 * @return The chunk sections whose blocks were changed.
	 */
	private int generateLayers(Chunk chunk, LayerColumn column, int layerMask, Chunk[] sources)
	{
		int changed = 0;
		int pending = layerMask & ~generatedLayers(column);
		while (pending != 0)
		{
			int generatedNow = 0;
			for (StackedLayer layer : this.layers)
			{
				int bit = 1 << layer.entry.index;
				if ((pending & bit) != 0)
				{
					changed |= generateLayer(chunk, layer, sources);
					column.flags[layer.entry.index] |= LayerColumn.GENERATED;
					generatedNow |= bit;
				}
			}

			for (StackedLayer upper : this.layers)
			{
				if (upper.config.openingSpacing <= 0 || !column.isGenerated(upper.entry.index))
				{
					continue;
				}
				boolean upperNow = (generatedNow & 1 << upper.entry.index) != 0;
				if (upperNow)
				{
					changed |= carveOpenings(chunk, upper, true);
				}
				StackedLayer lower = getLayerAt(upper.config.minY - 1);
				if (lower != null && column.isGenerated(lower.entry.index) && (upperNow || (generatedNow & 1 << lower.entry.index) != 0))
				{
					changed |= carveOpenings(chunk, upper, false);
				}
			}

			// Layers that can be seen through the open ceilings and floors of those just made.
			pending = 0;
			for (StackedLayer layer : this.layers)
			{
				if ((generatedNow & 1 << layer.entry.index) == 0)
				{
					continue;
				}
				StackedLayer above = getLayerAbove(layer);
				if (above != null && !column.isGenerated(above.entry.index) && isOpen(chunk, layer.config.maxY))
				{
					pending |= 1 << above.entry.index;
				}
				StackedLayer below = getLayerBelow(layer);
				if (below != null && !column.isGenerated(below.entry.index) && isOpen(chunk, layer.config.minY))
				{
					pending |= 1 << below.entry.index;
				}
			}
		}
		return changed;
	}

	/** Fills one layer of a chunk: from its generator, with its block, or not at all. */
	private int generateLayer(Chunk chunk, StackedLayer layer, Chunk[] sources)
	{
		ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
		boolean hasSky = this.real.provider.hasSkyLight();
		int minSection = layer.config.minY >> 4;
		int maxSection = Math.min(layer.config.maxY >> 4, sections.length - 1);
		if (layer.isGenerated())
		{
			Chunk source;
			try
			{
				source = layer.getProxy().getGenerator().generateChunk(chunk.x, chunk.z);
			}
			catch (RuntimeException e)
			{
				OTG.log(LogMarker.ERROR, "Dimension layer " + layer.config + " failed to generate chunk " + chunk.x + "," + chunk.z + ": " + e);
				OTG.printStackTrace(LogMarker.ERROR, e);
				source = null;
			}
			if (source != null)
			{
				copySections(source, sections, layer, minSection, maxSection, layer.bounds.offset >> 4, hasSky);
				copyTileEntities(source, chunk, layer);
				sources[layer.entry.index] = source;
			}
		}
		else if (layer.solidState != null)
		{
			for (int s = minSection; s <= maxSection; s++)
			{
				ExtendedBlockStorage storage = new ExtendedBlockStorage(s << 4, hasSky);
				for (int y = 0; y < 16; y++)
				{
					for (int z = 0; z < 16; z++)
					{
						for (int x = 0; x < 16; x++)
						{
							storage.set(x, y, z, layer.solidState);
						}
					}
				}
				sections[s] = storage;
			}
		}
		return layer.sectionMask();
	}

	/** True if something in the given block row of the chunk can be seen through. */
	private static boolean isOpen(Chunk chunk, int y)
	{
		for (int z = 0; z < 16; z++)
		{
			for (int x = 0; x < 16; x++)
			{
				if (!chunk.getBlockState(x, y, z).isOpaqueCube())
				{
					return true;
				}
			}
		}
		return false;
	}

	int generatedLayers(LayerColumn column)
	{
		int generated = 0;
		for (int i = 0; i < this.layers.size(); i++)
		{
			if (column.isGenerated(i))
			{
				generated |= 1 << i;
			}
		}
		return generated;
	}

	/** Biomes of a layer for a chunk it hasn't generated, from its own biome source. */
	private Biome[] getLayerBiomes(StackedLayer layer, int chunkX, int chunkZ)
	{
		Biome[] column = new Biome[256];
		Biome[] fromSource = null;
		if (layer.isGenerated())
		{
			try
			{
				fromSource = layer.getProxy().getBiomeProvider().getBiomes(null, chunkX << 4, chunkZ << 4, 16, 16);
			}
			catch (RuntimeException e)
			{
				OTG.log(LogMarker.WARN, "Dimension layer " + layer.config + " couldn't give the biomes of chunk " + chunkX + "," + chunkZ + ": " + e);
			}
		}
		for (int i = 0; i < 256; i++)
		{
			column[i] = fromSource != null && i < fromSource.length && fromSource[i] != null ? fromSource[i] : layer.isGenerated() ? Biomes.PLAINS : Biomes.VOID;
		}
		return column;
	}

	private void copySections(Chunk source, ExtendedBlockStorage[] sections, StackedLayer layer, int minSection, int maxSection, int sectionOffset,
		boolean hasSky)
	{
		ExtendedBlockStorage[] sourceSections = source.getBlockStorageArray();
		IBlockState bedrockReplacement = layer.bedrockReplacement;
		for (int s = minSection; s <= maxSection; s++)
		{
			int sourceIndex = s - sectionOffset;
			ExtendedBlockStorage from = sourceIndex >= 0 && sourceIndex < sourceSections.length ? sourceSections[sourceIndex] : Chunk.NULL_BLOCK_STORAGE;
			if (from == Chunk.NULL_BLOCK_STORAGE || from.isEmpty())
			{
				sections[s] = Chunk.NULL_BLOCK_STORAGE;
				continue;
			}
			ExtendedBlockStorage to = new ExtendedBlockStorage(s << 4, hasSky);
			for (int y = 0; y < 16; y++)
			{
				for (int z = 0; z < 16; z++)
				{
					for (int x = 0; x < 16; x++)
					{
						IBlockState state = from.get(x, y, z);
						if (state.getBlock() == Blocks.AIR)
						{
							continue;
						}
						// The bottom of the world keeps its bedrock floor, so nothing falls out of it.
						if (bedrockReplacement != null && state.getBlock() == Blocks.BEDROCK && (s << 4) + y >= 5)
						{
							state = bedrockReplacement;
						}
						to.set(x, y, z, state);
					}
				}
			}
			sections[s] = to;
		}
	}

	private void copyTileEntities(Chunk source, Chunk chunk, StackedLayer layer)
	{
		if (source.getTileEntityMap().isEmpty())
		{
			return;
		}
		for (Map.Entry<BlockPos, TileEntity> entry : new ArrayList<Map.Entry<BlockPos, TileEntity>>(source.getTileEntityMap().entrySet()))
		{
			BlockPos pos = entry.getKey();
			if (!layer.bounds.containsSource(pos.getY()))
			{
				continue;
			}
			NBTTagCompound tag = entry.getValue().writeToNBT(new NBTTagCompound());
			BlockPos realPos = layer.bounds.toReal(pos);
			tag.setInteger("y", realPos.getY());
			TileEntity copy = TileEntity.create(this.real, tag);
			if (copy != null)
			{
				// Adds it to the world too if the chunk is loaded.
				chunk.addTileEntity(copy);
			}
		}
	}

	/**
	 * Cuts round holes from the top of a layer through its floor into the
	 * layer below, about openingSpacing chunks apart. Each hole is placed
	 * from the seed, so every chunk it crosses cuts its own part of it, and
	 * each layer cuts its own part when it is generated.
	 * @param upperPart True to cut the layer's own part, false to cut the
	 *                  ceiling of the layer below where the layer's floor is open.
	 * @return The chunk sections that were changed.
	 */
	private int carveOpenings(Chunk chunk, StackedLayer layer, boolean upperPart)
	{
		DimensionLayer config = layer.config;
		int spacing = config.openingSpacing;
		int reach = (config.openingMaxRadius + 4 >> 4) + 1;
		int minCellX = Math.floorDiv(chunk.x - reach, spacing);
		int maxCellX = Math.floorDiv(chunk.x + reach, spacing);
		int minCellZ = Math.floorDiv(chunk.z - reach, spacing);
		int maxCellZ = Math.floorDiv(chunk.z + reach, spacing);
		int chunkMinX = chunk.x << 4;
		int chunkMinZ = chunk.z << 4;
		int changed = 0;
		for (int cellX = minCellX; cellX <= maxCellX; cellX++)
		{
			for (int cellZ = minCellZ; cellZ <= maxCellZ; cellZ++)
			{
				Random random = new Random(this.seed ^ cellX * 341873128712L ^ cellZ * 132897987541L ^ config.minY * 49979687L);
				int size = spacing * 16;
				// Keep holes away from the cell edges so neighbouring holes don't merge.
				int margin = Math.min(config.openingMaxRadius + 4, size / 4);
				int centerX = cellX * size + margin + random.nextInt(Math.max(1, size - 2 * margin));
				int centerZ = cellZ * size + margin + random.nextInt(Math.max(1, size - 2 * margin));
				int radius = config.openingMinRadius + random.nextInt(config.openingMaxRadius - config.openingMinRadius + 1);
				double phase1 = random.nextDouble() * Math.PI * 2;
				double phase2 = random.nextDouble() * Math.PI * 2;
				int maxRadius = radius + 3;
				if (centerX + maxRadius < chunkMinX || centerX - maxRadius > chunkMinX + 15
					|| centerZ + maxRadius < chunkMinZ || centerZ - maxRadius > chunkMinZ + 15)
				{
					continue;
				}
				for (int x = 0; x < 16; x++)
				{
					for (int z = 0; z < 16; z++)
					{
						double dx = chunkMinX + x - centerX;
						double dz = chunkMinZ + z - centerZ;
						double angle = Math.atan2(dz, dx);
						// A slightly uneven edge.
						double edge = radius * (1 + 0.12 * Math.sin(angle * 3 + phase1) + 0.08 * Math.sin(angle * 5 + phase2));
						if (dx * dx + dz * dz <= edge * edge)
						{
							changed |= upperPart ? carveColumn(chunk, layer, x, z) : carveCeilingBelow(chunk, layer, x, z);
						}
					}
				}
			}
		}
		return changed;
	}

	private static int carveColumn(Chunk chunk, StackedLayer layer, int x, int z)
	{
		int top = layer.config.maxY;
		while (top >= layer.config.minY && chunk.getBlockState(x, top, z).getMaterial() == Material.AIR)
		{
			top--;
		}
		if (top < layer.config.minY || chunk.getBlockState(x, top, z).getMaterial().isLiquid())
		{
			// Nothing to cut, or the surface is water or lava, which would pour into the hole.
			return 0;
		}
		int changed = 0;
		for (int y = top; y >= layer.config.minY; y--)
		{
			IBlockState state = chunk.getBlockState(x, y, z);
			if (state.getMaterial() != Material.AIR && !state.getMaterial().isLiquid())
			{
				changed |= setRaw(chunk, x, y, z, AIR);
			}
		}
		return changed;
	}

	/** Through the ceiling of the layer below, where the floor of the layer above was cut, until there is open space. */
	private static int carveCeilingBelow(Chunk chunk, StackedLayer layer, int x, int z)
	{
		if (chunk.getBlockState(x, layer.config.minY, z).getMaterial() != Material.AIR)
		{
			return 0;
		}
		int changed = 0;
		for (int y = layer.config.minY - 1, cut = 0; y >= 0 && cut < 48; y--, cut++)
		{
			IBlockState state = chunk.getBlockState(x, y, z);
			if (state.getMaterial() == Material.AIR || state.getMaterial().isLiquid())
			{
				break;
			}
			changed |= setRaw(chunk, x, y, z, AIR);
		}
		return changed;
	}

	/**
	 * Sets a block without the world updates of Chunk.setBlockState, in a chunk
	 * being made or in a layer being generated.
	 * @return The bit of the section that was changed.
	 */
	private static int setRaw(Chunk chunk, int x, int y, int z, IBlockState state)
	{
		ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
		int section = y >> 4;
		if (section >= 0 && section < sections.length && sections[section] != Chunk.NULL_BLOCK_STORAGE)
		{
			sections[section].set(x, y & 15, z, state);
			return 1 << section;
		}
		return 0;
	}

	/** The next layer up, or null. */
	StackedLayer getLayerAbove(StackedLayer layer)
	{
		StackedLayer above = null;
		for (StackedLayer other : this.layers)
		{
			if (other.config.minY > layer.config.maxY && (above == null || other.config.minY < above.config.minY))
			{
				above = other;
			}
		}
		return above;
	}

	/** The next layer down, or null. */
	StackedLayer getLayerBelow(StackedLayer layer)
	{
		StackedLayer below = null;
		for (StackedLayer other : this.layers)
		{
			if (other.config.maxY < layer.config.minY && (below == null || other.config.maxY > below.config.maxY))
			{
				below = other;
			}
		}
		return below;
	}

	// Population and the rest of IChunkGenerator, per layer

	/** Called when vanilla populates a chunk: populates each layer that can be populated there. */
	public void populate(int chunkX, int chunkZ)
	{
		this.residency.populateFromVanilla(chunkX, chunkZ);
	}

	/**
	 * Populates one layer of the square of four chunks starting at the given
	 * chunk, and runs the mods' world generators in it as in its own dimension.
	 * The chunks have the layer generated and live.
	 */
	void populateLayer(StackedLayer layer, int chunkX, int chunkZ)
	{
		IChunkGenerator generator = layer.isGenerated() ? layer.getProxy().getGenerator() : null;
		if (generator == null)
		{
			return;
		}
		try
		{
			generator.populate(chunkX, chunkZ);
		}
		catch (RuntimeException e)
		{
			OTG.log(LogMarker.ERROR, "Dimension layer " + layer.config + " failed to populate chunk " + chunkX + "," + chunkZ + ": " + e);
			OTG.printStackTrace(LogMarker.ERROR, e);
		}
		LayerProxyWorld proxy = layer.getProxy();
		try
		{
			net.minecraftforge.fml.common.registry.GameRegistry.generateWorld(chunkX, chunkZ, proxy, layer.getGenerator(), proxy.getChunkProvider());
		}
		catch (RuntimeException e)
		{
			OTG.log(LogMarker.ERROR, "A mod's world generator failed in dimension layer " + layer.config + " at chunk " + chunkX + "," + chunkZ + ": " + e);
			OTG.printStackTrace(LogMarker.ERROR, e);
		}
	}

	public void recreateStructures(Chunk chunk, int chunkX, int chunkZ)
	{
		for (StackedLayer layer : this.layers)
		{
			if (layer.isGenerated())
			{
				try
				{
					layer.getProxy().getGenerator().recreateStructures(layer.getProxy().getProxyChunk(chunk), chunkX, chunkZ);
				}
				catch (RuntimeException e)
				{
					OTG.log(LogMarker.ERROR, "Dimension layer " + layer.config + " failed to recreate structures: " + e);
				}
			}
		}
	}

	public boolean generateStructures(Chunk chunk, int chunkX, int chunkZ)
	{
		boolean generated = false;
		for (StackedLayer layer : this.layers)
		{
			if (layer.isGenerated())
			{
				generated |= layer.getProxy().getGenerator().generateStructures(layer.getProxy().getProxyChunk(chunk), chunkX, chunkZ);
			}
		}
		return generated;
	}

	public List<SpawnListEntry> getPossibleCreatures(EnumCreatureType creatureType, BlockPos pos)
	{
		StackedLayer layer = getLayerAt(pos.getY());
		if (layer == null || !layer.isGenerated())
		{
			return Collections.emptyList();
		}
		List<SpawnListEntry> list = layer.getProxy().getGenerator().getPossibleCreatures(creatureType, layer.bounds.toSource(pos));
		return list != null ? list : Collections.<SpawnListEntry>emptyList();
	}

	public BlockPos getNearestStructurePos(World world, String structureName, BlockPos pos, boolean findUnexplored)
	{
		// The layer the position is in first, then the others.
		StackedLayer here = getNearestLayer(pos.getY());
		List<StackedLayer> order = new ArrayList<StackedLayer>(this.layers);
		if (here != null)
		{
			order.remove(here);
			order.add(0, here);
		}
		for (StackedLayer layer : order)
		{
			if (!layer.isGenerated())
			{
				continue;
			}
			LayerProxyWorld proxy = layer.getProxy();
			BlockPos sourcePos = new BlockPos(pos.getX(), Math.max(layer.bounds.sourceMinY, Math.min(layer.bounds.sourceMaxY, pos.getY() - layer.bounds.offset)), pos.getZ());
			try
			{
				BlockPos found = proxy.getGenerator().getNearestStructurePos(proxy, structureName, sourcePos, findUnexplored);
				if (found != null)
				{
					return layer.bounds.toReal(found);
				}
			}
			catch (RuntimeException e)
			{
				// Some generators don't expect a structure name of another dimension.
			}
		}
		return null;
	}

	public boolean isInsideStructure(World world, String structureName, BlockPos pos)
	{
		StackedLayer layer = getLayerAt(pos.getY());
		if (layer == null || !layer.isGenerated())
		{
			return false;
		}
		LayerProxyWorld proxy = layer.getProxy();
		return proxy.getGenerator().isInsideStructure(proxy, structureName, layer.bounds.toSource(pos));
	}

	/** Biome at a position of a chunk that isn't loaded, from the layer's own biome source. */
	public Biome getBiomeForUnloaded(BlockPos pos)
	{
		StackedLayer layer = getNearestLayer(pos.getY());
		if (layer == null || !layer.isGenerated())
		{
			return Biomes.VOID;
		}
		return layer.getProxy().getBiomeProvider().getBiome(layer.bounds.toSource(pos), Biomes.PLAINS);
	}

	/** Saves the data (structure positions, OTG's custom structures...) of the layers' hidden worlds. */
	public void saveLayerData()
	{
		this.weather.save();
		for (StackedLayer layer : this.layers)
		{
			if (layer.isGenerated())
			{
				layer.getProxy().saveLayerData();
			}
			if (layer.forgeWorld != null && layer.forgeWorld.getObjectSpawner().saveRequired
				&& !this.container.getWorldSession().getPreGeneratorIsRunning())
			{
				layer.forgeWorld.getStructureCache().saveToDisk();
			}
		}
	}

	/** Saves the layers' data and lets go of the chunks they hold. */
	void unload()
	{
		saveLayerData();
		this.residency.close();
		for (StackedLayer layer : this.layers)
		{
			if (layer.isGenerated())
			{
				layer.getProxy().getLayerChunkProvider().forget();
			}
		}
	}

	/**
	 * Unregisters the biomes of preset layers. As for OTG's own worlds, this
	 * is done when the next world is loaded rather than on unload.
	 */
	void unregisterBiomes()
	{
		for (StackedLayer layer : this.layers)
		{
			if (layer.forgeWorld != null && layer.ownsBiomes)
			{
				layer.forgeWorld.unRegisterBiomes();
			}
		}
	}

	// Per-layer biomes of chunks

	/** Biome ids of each layer of a chunk, layer by layer, 256 per layer, for saving and sending. */
	public byte[][] getLayerBiomeIds(Chunk chunk)
	{
		Object stored = ((IOTGLayeredChunk) chunk).otgGetLayerBiomes();
		if (!(stored instanceof Biome[][]))
		{
			return null;
		}
		Biome[][] biomes = (Biome[][]) stored;
		byte[][] ids = new byte[this.layers.size()][];
		for (StackedLayer layer : this.layers)
		{
			int section = layer.config.minY >> 4;
			Biome[] column = section < biomes.length ? biomes[section] : null;
			if (column == null)
			{
				continue;
			}
			byte[] layerIds = new byte[256];
			for (int i = 0; i < 256; i++)
			{
				layerIds[i] = (byte) Biome.getIdForBiome(column[i] != null ? column[i] : Biomes.PLAINS);
			}
			ids[layer.entry.index] = layerIds;
		}
		return ids;
	}

	/**
	 * Saves the per-layer biomes of a chunk. Runs of sections that share their
	 * biomes are saved once. Needs no layout, so it works before the layers
	 * are loaded.
	 */
	public static void writeBiomes(Chunk chunk, NBTTagCompound levelTag)
	{
		Object stored = ((IOTGLayeredChunk) chunk).otgGetLayerBiomes();
		if (!(stored instanceof Biome[][]))
		{
			return;
		}
		Biome[][] biomes = (Biome[][]) stored;
		NBTTagList list = new NBTTagList();
		int start = 0;
		for (int s = 1; s <= biomes.length; s++)
		{
			if (s == biomes.length || biomes[s] != biomes[start])
			{
				Biome[] column = biomes[start];
				if (column != null)
				{
					byte[] ids = new byte[256];
					for (int i = 0; i < 256; i++)
					{
						ids[i] = (byte) Biome.getIdForBiome(column[i] != null ? column[i] : Biomes.PLAINS);
					}
					NBTTagCompound tag = new NBTTagCompound();
					tag.setInteger("MinY", start << 4);
					tag.setInteger("MaxY", (s << 4) - 1);
					tag.setByteArray("Biomes", ids);
					list.appendTag(tag);
				}
				start = s;
			}
		}
		levelTag.setTag(BIOMES_TAG, list);
	}

	/** Loads the per-layer biomes saved by {@link #writeBiomes(Chunk, NBTTagCompound)}. */
	public static void readBiomes(Chunk chunk, NBTTagCompound levelTag)
	{
		if (!levelTag.hasKey(BIOMES_TAG, 9))
		{
			return;
		}
		NBTTagList list = levelTag.getTagList(BIOMES_TAG, 10);
		Biome[][] biomes = new Biome[LayerLayout.SECTIONS][];
		for (int i = 0; i < list.tagCount(); i++)
		{
			NBTTagCompound tag = list.getCompoundTagAt(i);
			byte[] ids = tag.getByteArray("Biomes");
			if (ids.length != 256)
			{
				continue;
			}
			Biome[] column = toBiomes(ids);
			for (int s = Math.max(0, tag.getInteger("MinY") >> 4); s <= tag.getInteger("MaxY") >> 4 && s < LayerLayout.SECTIONS; s++)
			{
				biomes[s] = column;
			}
		}
		// Sections without biomes take those of the nearest section that has them.
		for (int s = 0; s < biomes.length; s++)
		{
			if (biomes[s] == null)
			{
				for (int d = 1; d < biomes.length; d++)
				{
					if (s - d >= 0 && biomes[s - d] != null)
					{
						biomes[s] = biomes[s - d];
						break;
					}
					if (s + d < biomes.length && biomes[s + d] != null)
					{
						biomes[s] = biomes[s + d];
						break;
					}
				}
			}
		}
		if (list.tagCount() > 0)
		{
			((IOTGLayeredChunk) chunk).otgSetLayerBiomes(biomes);
		}
	}

	static Biome[] toBiomes(byte[] ids)
	{
		Biome[] column = new Biome[256];
		for (int i = 0; i < 256; i++)
		{
			column[i] = Biome.getBiome(ids[i] & 255, Biomes.PLAINS);
		}
		return column;
	}

}
