package com.pg85.otg.forge.layers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.pg85.otg.OTG;
import com.pg85.otg.configuration.dimensions.DimensionConfig;
import com.pg85.otg.configuration.dimensions.DimensionsConfig;
import com.pg85.otg.configuration.dimensions.SettingsEntry;
import com.pg85.otg.configuration.standard.PluginStandardValues;
import com.pg85.otg.configuration.world.DimensionLayer;
import com.pg85.otg.configuration.world.WorldConfig;
import com.pg85.otg.exception.InvalidConfigException;
import com.pg85.otg.forge.world.ForgeWorld;
import com.pg85.otg.logging.LogMarker;

import net.minecraftforge.common.DimensionManager;

/**
 * The layers chosen in the world creation menu: an optional top and bottom
 * layer, each a set number of blocks high, and a middle layer with the rest
 * (this world's own terrain unless another dimension was picked for it).
 * Turned into the same DimensionLayer settings that WorldConfig.ini can hold.
 */
public final class MenuLayers
{
	private MenuLayers() { }

	/** Shortest the middle layer may be. */
	public static final int MIN_SELF_HEIGHT = 128;
	private static final String OPENINGS = "Openings:32:6:12";

	/** The layers chosen in the menu for a world, or null if none were chosen there. */
	static List<DimensionLayer> forWorld(ForgeWorld forgeWorld)
	{
		DimensionsConfig dimensions = OTG.getDimensionsConfig();
		DimensionConfig config = dimensions != null ? dimensions.getDimensionConfig(forgeWorld.getName()) : null;
		if (config == null || config.Settings == null || !config.Settings.hasLayers())
		{
			return null;
		}
		WorldConfig worldConfig = forgeWorld.getConfigs().getWorldConfig();
		List<DimensionLayer> layers = new ArrayList<DimensionLayer>();
		for (List<String> args : build(config.Settings))
		{
			try
			{
				layers.add(new DimensionLayer(worldConfig, args));
			}
			catch (InvalidConfigException e)
			{
				OTG.log(LogMarker.ERROR, "The dimension layer " + args + " chosen for world " + forgeWorld.getName() + " is not valid: " + e.getMessage());
			}
		}
		if (!worldConfig.dimensionLayers.isEmpty())
		{
			OTG.log(LogMarker.INFO, "World " + forgeWorld.getName() + " uses the dimension layers chosen in the menu instead of those of its WorldConfig.ini.");
		}
		return WorldConfig.validateDimensionLayers(layers, forgeWorld.getName());
	}

	/** The arguments of each DimensionLayer, bottom to top. */
	public static List<List<String>> build(SettingsEntry settings)
	{
		int worldHeight = PluginStandardValues.WORLD_HEIGHT;
		String belowSource = settings.LayerBelow == null ? "" : settings.LayerBelow.trim();
		String aboveSource = settings.LayerAbove == null ? "" : settings.LayerAbove.trim();
		String middleSource = settings.LayerMiddle == null || settings.LayerMiddle.trim().isEmpty() ? "Self" : settings.LayerMiddle.trim();
		int below = belowSource.isEmpty() ? 0 : sectionHeight(settings.LayerBelowHeight);
		int above = aboveSource.isEmpty() ? 0 : sectionHeight(settings.LayerAboveHeight);
		// The middle layer keeps at least MIN_SELF_HEIGHT blocks.
		int room = worldHeight - MIN_SELF_HEIGHT;
		if (below + above > room)
		{
			above = Math.max(0, room - below);
			if (above == 0)
			{
				aboveSource = "";
				below = Math.min(below, room);
			}
		}

		List<List<String>> layers = new ArrayList<List<String>>();
		if (below > 0)
		{
			List<String> layer = layer(belowSource, 0, below - 1, sourceY(belowSource, below));
			if (settings.LayerDigThrough)
			{
				layer.add("ReplaceBedrock:" + bedrockReplacement(belowSource));
			}
			layers.add(layer);
		}
		// The middle layer starts at the bottom of its source; players spawn in it.
		List<String> middle = layer(middleSource, below, worldHeight - above - 1, 0);
		middle.add("Spawn");
		if (below > 0 && settings.LayerDigThrough)
		{
			middle.add("ReplaceBedrock:" + bedrockReplacement(middleSource));
		}
		if (below > 0 && settings.LayerHoles)
		{
			middle.add(OPENINGS);
		}
		layers.add(middle);
		if (above > 0)
		{
			List<String> layer = layer(aboveSource, worldHeight - above, worldHeight - 1, sourceY(aboveSource, above));
			if (settings.LayerDigThrough)
			{
				layer.add("ReplaceBedrock:" + bedrockReplacement(aboveSource));
			}
			if (settings.LayerHoles)
			{
				layer.add(OPENINGS);
			}
			layers.add(layer);
		}
		return layers;
	}

	private static List<String> layer(String source, int minY, int maxY, int sourceY)
	{
		return new ArrayList<String>(Arrays.asList(source, String.valueOf(minY), String.valueOf(maxY), String.valueOf(sourceY)));
	}

	/** A height rounded to whole chunk sections, at least one. */
	public static int sectionHeight(int height)
	{
		int sections = Math.max(1, (height + 8) / 16);
		return Math.min(sections * 16, PluginStandardValues.WORLD_HEIGHT - MIN_SELF_HEIGHT);
	}

	/**
	 * Where in its own dimension a layer starts. Overworld-like dimensions are
	 * cut around their surface (a 128 block layer gets y 32 to 159), others,
	 * such as the Nether and the End, from their bottom.
	 */
	private static int sourceY(String source, int height)
	{
		if (!isOverworldLike(source))
		{
			return 0;
		}
		return Math.max(0, ((160 - height) / 16) * 16);
	}

	private static boolean isOverworldLike(String source)
	{
		String type = source.contains(":") ? source.substring(0, source.indexOf(':')) : source;
		if (type.equalsIgnoreCase("Preset") || type.equalsIgnoreCase("WorldType"))
		{
			return true;
		}
		if (type.equalsIgnoreCase("Dimension"))
		{
			try
			{
				int id = StackedLayer.resolveDimension(source.substring(source.indexOf(':') + 1));
				return DimensionManager.getProviderType(id).createDimension().isSurfaceWorld();
			}
			catch (RuntimeException e)
			{
				return false;
			}
		}
		return false;
	}

	/** What a layer's bedrock becomes so it can be dug through: the dimension's own stone. */
	private static String bedrockReplacement(String source)
	{
		String type = source.contains(":") ? source.substring(0, source.indexOf(':')) : source;
		if (type.equalsIgnoreCase("Dimension"))
		{
			try
			{
				int id = StackedLayer.resolveDimension(source.substring(source.indexOf(':') + 1));
				if (id == -1)
				{
					return "minecraft:netherrack";
				}
				if (id == 1)
				{
					return "minecraft:end_stone";
				}
			}
			catch (RuntimeException e)
			{
				// Not registered: the layer will be empty anyway.
			}
		}
		return "minecraft:stone";
	}
}
