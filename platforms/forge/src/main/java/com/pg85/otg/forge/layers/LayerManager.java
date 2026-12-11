package com.pg85.otg.forge.layers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.pg85.otg.OTG;
import com.pg85.otg.configuration.dimensions.DimensionConfig;
import com.pg85.otg.configuration.dimensions.DimensionsConfig;
import com.pg85.otg.configuration.world.DimensionLayer;
import com.pg85.otg.forge.ForgeEngine;
import com.pg85.otg.forge.world.ForgeWorld;
import com.pg85.otg.logging.LogMarker;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

/**
 * Keeps the stacked worlds of the server, made the first time they are needed,
 * and the layouts the client was sent.
 */
public final class LayerManager
{
	private LayerManager() { }

	private static final Map<WorldServer, LayeredWorld> WORLDS = Collections.synchronizedMap(new IdentityHashMap<WorldServer, LayeredWorld>());
	/** Worlds known to have no layers, so the check is quick. */
	private static final Map<WorldServer, Boolean> NOT_LAYERED = Collections.synchronizedMap(new IdentityHashMap<WorldServer, Boolean>());
	/** Worlds whose layers are being made, so a chunk asked for while making them doesn't start again. */
	private static final Map<WorldServer, Boolean> LOADING = Collections.synchronizedMap(new IdentityHashMap<WorldServer, Boolean>());
	/** Layouts of the client's worlds by dimension, sent by the server. */
	private static final Map<Integer, LayerLayout> CLIENT_LAYOUTS = new ConcurrentHashMap<Integer, LayerLayout>();
	private static volatile boolean anyLayers = false;
	/** Unloaded stacked worlds whose preset biomes are still registered. */
	private static final List<LayeredWorld> UNLOADED = new ArrayList<LayeredWorld>();

	/**
	 * The stacked world of an OTG world, made on first use, or null if the
	 * world has no dimension layers.
	 */
	public static LayeredWorld get(ForgeWorld forgeWorld)
	{
		if (forgeWorld == null || forgeWorld.isLayerWorld() || !(forgeWorld.getWorld() instanceof WorldServer)
			|| forgeWorld.getWorld() instanceof LayerProxyWorld)
		{
			return null;
		}
		WorldServer world = (WorldServer) forgeWorld.getWorld();
		LayeredWorld layered = WORLDS.get(world);
		if (layered != null || NOT_LAYERED.containsKey(world))
		{
			return layered;
		}
		// Layers chosen in the world creation menu win over those of the preset's WorldConfig.ini.
		List<DimensionLayer> configs = MenuLayers.forWorld(forgeWorld);
		if (configs == null)
		{
			configs = forgeWorld.getConfigs().getWorldConfig().dimensionLayers;
		}
		if (configs == null || configs.isEmpty())
		{
			NOT_LAYERED.put(world, Boolean.TRUE);
			return null;
		}
		synchronized (LayerManager.class)
		{
			layered = WORLDS.get(world);
			if (layered != null || LOADING.containsKey(world))
			{
				return layered;
			}
			LOADING.put(world, Boolean.TRUE);
			try
			{
				layered = new LayeredWorld(world, forgeWorld, configs);
				WORLDS.put(world, layered);
				anyLayers = true;
				OTG.log(LogMarker.INFO, "World " + forgeWorld.getName() + " is made of " + configs.size() + " dimension layers.");
			} finally {
				LOADING.remove(world);
			}
		}
		return layered;
	}

	/**
	 * Whether an OTG world is made of dimension layers, chosen in the world
	 * creation menu or in its preset's WorldConfig.ini. Cheaper than get: the
	 * layers aren't loaded.
	 */
	public static boolean hasLayers(ForgeWorld forgeWorld)
	{
		if (forgeWorld == null || forgeWorld.isLayerWorld() || forgeWorld.getWorld() instanceof LayerProxyWorld)
		{
			return false;
		}
		DimensionsConfig dimensions = OTG.getDimensionsConfig();
		DimensionConfig config = dimensions != null ? dimensions.getDimensionConfig(forgeWorld.getName()) : null;
		if (config != null && config.Settings != null && config.Settings.hasLayers())
		{
			return true;
		}
		return !forgeWorld.getConfigs().getWorldConfig().dimensionLayers.isEmpty();
	}

	/** The stacked world of a server world, if it is one and its layers were made. */
	public static LayeredWorld get(World world)
	{
		if (!anyLayers || !(world instanceof WorldServer))
		{
			return null;
		}
		return WORLDS.get(world);
	}

	/** The stacked world of a server world, making it if needed. */
	public static LayeredWorld getOrCreate(World world)
	{
		if (!(world instanceof WorldServer) || world instanceof LayerProxyWorld || NOT_LAYERED.containsKey(world))
		{
			return null;
		}
		LayeredWorld layered = WORLDS.get(world);
		if (layered != null)
		{
			return layered;
		}
		ForgeWorld forgeWorld = ((ForgeEngine) OTG.getEngine()).getWorldLoader().getWorld(world);
		return forgeWorld != null && forgeWorld.getWorld() == world ? get(forgeWorld) : null;
	}

	/** Layout of a world on either side, or null. */
	public static LayerLayout getLayout(World world)
	{
		if (world == null)
		{
			return null;
		}
		if (world.isRemote)
		{
			return CLIENT_LAYOUTS.isEmpty() ? null : CLIENT_LAYOUTS.get(world.provider.getDimension());
		}
		LayeredWorld layered = get(world);
		return layered != null ? layered.layout : null;
	}

	public static void setClientLayout(int dimension, LayerLayout layout)
	{
		if (layout == null)
		{
			CLIENT_LAYOUTS.remove(dimension);
		} else {
			CLIENT_LAYOUTS.put(dimension, layout);
		}
	}

	public static LayerLayout getClientLayout(int dimension)
	{
		return CLIENT_LAYOUTS.get(dimension);
	}

	public static void clearClientLayouts()
	{
		CLIENT_LAYOUTS.clear();
	}

	public static List<LayeredWorld> getAll()
	{
		synchronized (WORLDS)
		{
			return new ArrayList<LayeredWorld>(WORLDS.values());
		}
	}

	/** The OTG world of a layer's hidden world, or null for layers not made by OTG. */
	public static ForgeWorld getLayerForgeWorld(World world)
	{
		return world instanceof LayerProxyWorld ? ((LayerProxyWorld) world).otgWorld : null;
	}

	/**
	 * Called by GameRegistry.generateWorld (see OTGHooks). Returns true for a
	 * stacked world, whose layers run the mods' world generators themselves.
	 */
	public static boolean generateModFeatures(int chunkX, int chunkZ, World world)
	{
		// Each layer runs them when it is populated, see LayeredWorld.populateLayer.
		return get(world) != null;
	}

	/**
	 * Moves a spawn point found for the whole column (on top of the highest
	 * layer) into the spawn layer.
	 */
	public static net.minecraft.util.math.BlockPos adjustSpawn(World world, net.minecraft.util.math.BlockPos pos)
	{
		LayeredWorld layered = getOrCreate(world);
		if (layered == null)
		{
			return pos;
		}
		StackedLayer layer = layered.getSpawnLayer();
		if (layer != null)
		{
			// The search for a safe spot looks around the spawn point, so the layer must be live (its blocks there) in all chunks it covers.
			layered.residency.ensureLive(layer, pos.getX(), pos.getZ(), LayerPortals.SAFE_SPOT_CHUNKS);
		}
		if (layer == null || (pos.getY() > layer.config.minY && pos.getY() < layer.config.maxY - 1
			&& LayerPortals.findStandingY(layered.real, layer, pos.getX(), pos.getZ()) == pos.getY()))
		{
			return pos;
		}
		BlockPos spot = LayerPortals.findSafeSpot(layered.real, layer, pos.getX(), pos.getZ(), true);
		OTG.log(LogMarker.INFO, "Spawn point " + pos + " moved to " + spot + " in dimension layer " + layer.config);
		return spot;
	}

	static void unload(World world)
	{
		LayeredWorld layered = WORLDS.remove(world);
		NOT_LAYERED.remove(world);
		if (layered != null)
		{
			layered.unload();
			synchronized (UNLOADED)
			{
				UNLOADED.add(layered);
			}
		}
		anyLayers = !WORLDS.isEmpty();
	}

	/**
	 * Forgets all stacked worlds and unregisters the biomes of their preset
	 * layers. Called with OTG's own cleanup when a server starts or stops.
	 */
	public static void removeAll()
	{
		List<LayeredWorld> all = getAll();
		synchronized (UNLOADED)
		{
			all.addAll(UNLOADED);
			UNLOADED.clear();
		}
		for (LayeredWorld layered : all)
		{
			try
			{
				layered.unregisterBiomes();
			}
			catch (RuntimeException e)
			{
				OTG.log(LogMarker.WARN, "Could not unregister the biomes of a world's dimension layers: " + e);
			}
		}
		WORLDS.clear();
		NOT_LAYERED.clear();
		anyLayers = false;
	}
}
