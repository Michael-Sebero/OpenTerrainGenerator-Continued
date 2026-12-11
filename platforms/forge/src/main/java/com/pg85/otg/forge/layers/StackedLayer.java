package com.pg85.otg.forge.layers;

import java.io.File;

import com.pg85.otg.OTG;
import com.pg85.otg.configuration.dimensions.DimensionConfig;
import com.pg85.otg.configuration.standard.PluginStandardValues;
import com.pg85.otg.configuration.world.DimensionLayer;
import com.pg85.otg.configuration.world.DimensionLayer.SourceType;
import com.pg85.otg.configuration.world.WorldConfig;
import com.pg85.otg.forge.OTGPlugin;
import com.pg85.otg.forge.biomes.OTGBiomeProvider;
import com.pg85.otg.forge.dimensions.OTGWorldProvider;
import com.pg85.otg.forge.generator.ForgeVanillaBiomeGenerator;
import com.pg85.otg.forge.world.ForgeWorld;
import com.pg85.otg.generator.biome.BiomeGenerator;
import com.pg85.otg.logging.LogMarker;
import com.pg85.otg.network.ServerConfigProvider;
import com.pg85.otg.util.helpers.ReflectionHelper;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.DimensionType;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeProvider;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.common.DimensionManager;

/**
 * One layer of a stacked world at run time: its config, its place in the
 * layout and, for generated layers, the hidden world it generates in.
 */
public final class StackedLayer
{
	public final DimensionLayer config;
	public final LayerLayout.Entry entry;
	public final LayerBounds bounds;

	/** The hidden world of a generated layer, or null for Solid and Void layers and layers that failed to load. */
	LayerProxyWorld proxy;
	/** The OTG world of a Self or Preset layer, else null. */
	ForgeWorld forgeWorld;
	/** True when the OTG world was made for this layer and owns its biomes (Preset layers). */
	boolean ownsBiomes;
	/** Block of a Solid layer. */
	IBlockState solidState;
	/** What the source's bedrock is replaced with, or null to keep it. */
	IBlockState bedrockReplacement;

	StackedLayer(DimensionLayer config, LayerLayout.Entry entry)
	{
		this.config = config;
		this.entry = entry;
		this.bounds = new LayerBounds(config.minY, config.maxY, config.sourceY);
	}

	public boolean isGenerated()
	{
		return this.proxy != null;
	}

	/** The chunk sections of this layer, a bit per section. */
	public int sectionMask()
	{
		int mask = 0;
		for (int section = this.config.minY >> 4; section <= this.config.maxY >> 4 && section < LayerLayout.SECTIONS; section++)
		{
			mask |= 1 << section;
		}
		return mask;
	}

	public LayerProxyWorld getProxy()
	{
		return this.proxy;
	}

	/** The generator that makes this layer's chunks, the OTG generator for OTG layers. */
	IChunkGenerator getGenerator()
	{
		if (this.proxy == null)
		{
			return null;
		}
		IChunkGenerator generator = this.proxy.getGenerator();
		if (generator instanceof DelegatingChunkGenerator)
		{
			IChunkGenerator target = ((DelegatingChunkGenerator) generator).getTarget();
			return target != null ? target : generator;
		}
		return generator;
	}

	/**
	 * Makes what this layer needs to generate: its hidden world and generator.
	 * Logs and leaves the layer empty if that fails.
	 */
	void load(WorldServer real, ForgeWorld container, File layersDirectory)
	{
		this.solidState = this.config.sourceType == SourceType.Solid ? parseBlock(this.config.sourceName) : null;
		this.bedrockReplacement = this.config.replaceBedrock != null ? parseBlock(this.config.replaceBedrock) : null;
		if (!this.config.isGenerated())
		{
			return;
		}

		long seed = this.config.seed != null ? this.config.seed.longValue() : real.getSeed();
		File directory = new File(layersDirectory, getDirectoryName());
		try
		{
			switch (this.config.sourceType)
			{
				case Self:
				case Preset:
					loadPreset(real, container, seed, directory);
					break;
				case Dimension:
					loadDimension(real, seed, directory);
					break;
				case WorldType:
					loadWorldType(real, seed, directory);
					break;
				default:
					break;
			}
		}
		catch (RuntimeException e)
		{
			OTG.log(LogMarker.ERROR, "Dimension layer " + this.config + " could not be loaded and will be empty: " + e);
			OTG.printStackTrace(LogMarker.ERROR, e);
			this.proxy = null;
			this.forgeWorld = null;
		}
		if (this.proxy != null)
		{
			this.proxy.owner = this;
		}
		fillLayoutSettings(container);
	}

	private String getDirectoryName()
	{
		String name = this.config.sourceName.isEmpty() ? "" : "_" + this.config.sourceName.replaceAll("[^A-Za-z0-9_-]", "_");
		return "layer_" + this.config.minY + "_" + this.config.sourceType.name().toLowerCase() + name;
	}

	private static WorldInfo makeWorldInfo(WorldServer real, long seed, WorldType type, String options)
	{
		NBTTagCompound tag = real.getWorldInfo().cloneNBTCompound(null);
		tag.setLong("RandomSeed", seed);
		tag.setString("generatorName", type.getName());
		tag.setInteger("generatorVersion", type.getVersion());
		tag.setString("generatorOptions", options);
		return new WorldInfo(tag);
	}

	private void loadPreset(WorldServer real, ForgeWorld container, long seed, File directory)
	{
		String layerWorldName = container.getName() + "_layer" + this.config.minY;
		ForgeWorld layerWorld = new ForgeWorld(layerWorldName);
		if (this.config.sourceType == SourceType.Self)
		{
			layerWorld.provideLayerConfigs(container);
		} else {
			File presetDirectory = new File(OTG.getEngine().getOTGRootFolder(), PluginStandardValues.PresetsDirectoryName + File.separator + this.config.sourceName);
			if (!new File(presetDirectory, "WorldConfig.ini").exists())
			{
				throw new IllegalStateException("there is no OTG preset named \"" + this.config.sourceName + "\" in " + presetDirectory.getParent());
			}
			ServerConfigProvider configs = new ServerConfigProvider(presetDirectory, layerWorld, real.getSaveHandler().getWorldDirectory());
			layerWorld.provideConfigs(configs);
			this.ownsBiomes = true;
			if (!configs.getWorldConfig().dimensionLayers.isEmpty())
			{
				OTG.log(LogMarker.WARN, "Preset " + this.config.sourceName + " has dimension layers of its own; they are ignored when it is used as a layer.");
			}
		}
		this.forgeWorld = layerWorld;

		// Made with the overworld's (surface) provider and the default world type, whose biome provider is replaced below.
		WorldInfo info = makeWorldInfo(real, seed, WorldType.DEFAULT, "");
		this.proxy = LayerProxyWorld.create(real, this.bounds, 0, info, directory, true);
		this.proxy.otgWorld = layerWorld;
		layerWorld.provideLayerWorldInstance(this.proxy, this.bounds.getSourceWorldHeight());

		WorldConfig worldConfig = layerWorld.getConfigs().getWorldConfig();
		BiomeGenerator biomeGenerator = OTG.getBiomeModeManager().createCached(worldConfig.biomeMode, layerWorld);
		layerWorld.setBiomeGenerator(biomeGenerator);
		if (biomeGenerator instanceof ForgeVanillaBiomeGenerator)
		{
			((ForgeVanillaBiomeGenerator) biomeGenerator).setBiomeProvider(this.proxy.provider.getBiomeProvider());
		} else {
			ReflectionHelper.setValueInFieldOfType(this.proxy.provider, BiomeProvider.class, new OTGBiomeProvider(layerWorld, biomeGenerator));
		}
		this.proxy.setGenerator(layerWorld.getChunkGenerator());
	}

	private void loadDimension(WorldServer real, long seed, File directory)
	{
		int dimension = resolveDimension(this.config.sourceName);
		if (DimensionManager.getProviderType(dimension).createDimension() instanceof OTGWorldProvider)
		{
			throw new IllegalStateException("dimension " + dimension + " is an OTG dimension; use Preset:<name> for OTG presets");
		}
		WorldInfo info = makeWorldInfo(real, seed, WorldType.DEFAULT, "");
		this.proxy = LayerProxyWorld.create(real, this.bounds, dimension, info, directory, false);
	}

	private void loadWorldType(WorldServer real, long seed, File directory)
	{
		String name = this.config.sourceName;
		String options = "";
		int colon = name.indexOf(':');
		if (colon >= 0)
		{
			options = name.substring(colon + 1);
			name = name.substring(0, colon);
		}
		WorldType type = WorldType.byName(name);
		if (type == null)
		{
			throw new IllegalStateException("there is no world type named \"" + name + "\"");
		}
		if (type == OTGPlugin.OtgWorldType)
		{
			throw new IllegalStateException("use Preset:<name> or Self for OTG terrain, not WorldType:" + name);
		}
		WorldInfo info = makeWorldInfo(real, seed, type, options);
		this.proxy = LayerProxyWorld.create(real, this.bounds, 0, info, directory, false);
	}

	/** A dimension by id (-1) or by the name of its type (the_nether). */
	static int resolveDimension(String name)
	{
		try
		{
			int id = Integer.parseInt(name.trim());
			if (!DimensionManager.isDimensionRegistered(id))
			{
				throw new IllegalStateException("dimension " + id + " is not registered");
			}
			return id;
		}
		catch (NumberFormatException e)
		{
			for (DimensionType type : DimensionType.values())
			{
				if (type.getName().equalsIgnoreCase(name.trim()))
				{
					int[] ids = DimensionManager.getDimensions(type);
					if (ids.length > 0)
					{
						return type.getId() != 0 && DimensionManager.isDimensionRegistered(type.getId()) ? type.getId() : ids[0];
					}
				}
			}
			throw new IllegalStateException("there is no dimension named \"" + name + "\"");
		}
	}

	static IBlockState parseBlock(String name)
	{
		String blockName = name.trim();
		int meta = -1;
		int colon = blockName.lastIndexOf(':');
		if (colon > 0)
		{
			try
			{
				meta = Integer.parseInt(blockName.substring(colon + 1));
				blockName = blockName.substring(0, colon);
			}
			catch (NumberFormatException e)
			{
				// No metadata, the colon is part of the name.
			}
		}
		Block block = Block.getBlockFromName(blockName.contains(":") ? blockName : "minecraft:" + blockName.toLowerCase());
		if (block == null)
		{
			block = Block.REGISTRY.getObject(new ResourceLocation(blockName.toLowerCase()));
		}
		if (block == null || (block == Blocks.AIR && !blockName.toLowerCase().endsWith("air")))
		{
			OTG.log(LogMarker.ERROR, "Unknown block \"" + name + "\" in a dimension layer, using stone.");
			return Blocks.STONE.getDefaultState();
		}
		@SuppressWarnings("deprecation")
		IBlockState state = meta >= 0 ? block.getStateFromMeta(meta) : block.getDefaultState();
		return state;
	}

	/** Fills the parts of the layout entry that depend on the loaded source. */
	private void fillLayoutSettings(ForgeWorld container)
	{
		LayerLayout.Entry e = this.entry;
		if (this.proxy != null)
		{
			e.providerDimension = this.proxy.provider.getDimension();
			e.doesWaterVaporize = this.proxy.provider.doesWaterVaporize();
		}
		if (this.forgeWorld != null)
		{
			e.hasPresetSettings = true;
			e.presetWorldName = this.config.sourceType == SourceType.Self ? container.getName() : this.forgeWorld.getName();
			WorldConfig wc = this.forgeWorld.getConfigs().getWorldConfig();
			DimensionConfig dimConfig = this.config.sourceType == SourceType.Self ? OTG.getDimensionsConfig().getDimensionConfig(container.getName()) : null;
			if (dimConfig != null)
			{
				// The container's own settings, which can be changed in game.
				e.gravityFactor = dimConfig.Settings.GravityFactor;
				e.useCustomFogColor = dimConfig.Settings.UseCustomFogColor;
				e.fogRed = dimConfig.Settings.FogColorRed;
				e.fogGreen = dimConfig.Settings.FogColorGreen;
				e.fogBlue = dimConfig.Settings.FogColorBlue;
				e.doesXZShowFog = dimConfig.Settings.DoesXZShowFog;
				e.voidFogYFactor = dimConfig.Settings.VoidFogYFactor;
				e.isSkyColored = dimConfig.Settings.IsSkyColored;
				e.cloudHeight = dimConfig.Settings.CloudHeight;
				e.isSurfaceWorld = dimConfig.Settings.IsSurfaceWorld;
				e.isNightWorld = dimConfig.Settings.IsNightWorld;
				e.hasSkyLight = dimConfig.Settings.HasSkyLight;
				e.doesWaterVaporize = dimConfig.Settings.DoesWaterVaporize;
			} else {
				e.gravityFactor = wc.gravityFactor;
				e.useCustomFogColor = wc.useCustomFogColor;
				e.fogRed = wc.fogColorRed;
				e.fogGreen = wc.fogColorGreen;
				e.fogBlue = wc.fogColorBlue;
				e.doesXZShowFog = wc.doesXZShowFog;
				e.voidFogYFactor = wc.voidFogYFactor;
				e.isSkyColored = wc.isSkyColored;
				e.cloudHeight = wc.cloudHeight;
				e.isSurfaceWorld = wc.isSurfaceWorld;
				e.isNightWorld = wc.isNightWorld;
				e.hasSkyLight = wc.hasSkyLight;
				e.doesWaterVaporize = wc.doesWaterVaporize;
			}
			e.horizon = wc.waterLevelMax;
		}
	}

	/**
	 * This layer's sea level in real coordinates. It is the world's, for the
	 * spawn layer: vanilla code reads it, such as the light that's worked out
	 * for each new chunk, from its top down to sea level. At the source's own
	 * sea level that pass would light every cave under a layer shifted up,
	 * and the layers under it.
	 */
	int getSeaLevel()
	{
		int sourceSeaLevel;
		if (this.forgeWorld != null)
		{
			sourceSeaLevel = this.forgeWorld.getConfigs().getWorldConfig().waterLevelMax;
		}
		else if (this.proxy != null)
		{
			sourceSeaLevel = this.proxy.getSeaLevel();
		} else {
			sourceSeaLevel = this.config.sourceY + (this.config.getHeight() >> 1);
		}
		return Math.max(this.config.minY, Math.min(this.config.maxY, sourceSeaLevel + this.entry.getOffset()));
	}

	/** Gravity of this layer, or -1 for the world's own. */
	double getGravityFactor()
	{
		return this.entry.hasPresetSettings ? this.entry.gravityFactor : -1;
	}
}
