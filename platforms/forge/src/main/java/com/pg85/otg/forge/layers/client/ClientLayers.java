package com.pg85.otg.forge.layers.client;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.pg85.otg.OTG;
import com.pg85.otg.configuration.world.DimensionLayer.SourceType;
import com.pg85.otg.forge.asm.excluded.IOTGLayeredChunk;
import com.pg85.otg.forge.layers.LayerHooks;
import com.pg85.otg.forge.layers.LayerLayout;
import com.pg85.otg.forge.layers.LayerManager;
import com.pg85.otg.forge.world.ForgeWorld;
import com.pg85.otg.logging.LogMarker;
import com.pg85.otg.network.ClientConfigProvider;
import com.pg85.otg.util.helpers.StreamHelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.Entity;
import net.minecraft.init.Biomes;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.client.IRenderHandler;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * The client side of stacked worlds: the layout of the world the player is in,
 * the biomes of each layer, and the sky, fog and lighting of the layer the
 * camera is in.
 */
@SideOnly(Side.CLIENT)
public final class ClientLayers
{
	/** Registered on the event bus for its chunk and disconnect events. */
	public ClientLayers() { }

	/** Biomes that arrived before their chunk, by chunk. */
	private static final Map<Long, byte[][]> PENDING = new HashMap<Long, byte[][]>();
	private static int pendingDimension = Integer.MIN_VALUE;
	/** Providers of the dimensions of the layers, made for the current client world. */
	private static final Map<Integer, WorldProvider> PROVIDERS = new HashMap<Integer, WorldProvider>();
	private static World providersWorld;
	/** OTG worlds made on a multiplayer client to register the biomes of preset layers. */
	private static final List<ForgeWorld> PRESET_WORLDS = new ArrayList<ForgeWorld>();

	// Receiving

	public static void receiveLayout(final int dimension, final LayerLayout layout, final List<byte[]> presetConfigs)
	{
		Minecraft.getMinecraft().addScheduledTask(new Runnable()
		{
			@Override
			public void run()
			{
				LayerManager.setClientLayout(dimension, layout);
				PENDING.clear();
				pendingDimension = dimension;
				// In single player the client shares the server's biomes.
				if (!Minecraft.getMinecraft().isIntegratedServerRunning())
				{
					registerPresetBiomes(presetConfigs);
				}
			}
		});
	}

	private static void registerPresetBiomes(List<byte[]> presetConfigs)
	{
		for (byte[] data : presetConfigs)
		{
			try
			{
				DataInputStream stream = new DataInputStream(new ByteArrayInputStream(data));
				String worldName = StreamHelper.readStringFromStream(stream);
				for (ForgeWorld known : PRESET_WORLDS)
				{
					if (known.getName().equals(worldName))
					{
						worldName = null;
						break;
					}
				}
				if (worldName == null)
				{
					continue;
				}
				ForgeWorld world = new ForgeWorld(worldName);
				world.provideClientConfigs(new ClientConfigProvider(stream, world));
				PRESET_WORLDS.add(world);
			}
			catch (Exception e)
			{
				OTG.log(LogMarker.ERROR, "Could not read the biomes of a dimension layer: " + e);
			}
		}
	}

	public static void receiveBiomes(final int dimension, final int chunkX, final int chunkZ, final byte[][] biomes)
	{
		Minecraft.getMinecraft().addScheduledTask(new Runnable()
		{
			@Override
			public void run()
			{
				WorldClient world = Minecraft.getMinecraft().world;
				if (world == null || world.provider.getDimension() != dimension)
				{
					return;
				}
				Chunk chunk = world.getChunkProvider().getLoadedChunk(chunkX, chunkZ);
				if (chunk == null || chunk.isEmpty() && !chunk.isLoaded())
				{
					if (pendingDimension != dimension)
					{
						PENDING.clear();
						pendingDimension = dimension;
					}
					PENDING.put(ChunkPos.asLong(chunkX, chunkZ), biomes);
					return;
				}
				apply(world, chunk, biomes);
			}
		});
	}

	private static void apply(World world, Chunk chunk, byte[][] ids)
	{
		LayerLayout layout = LayerManager.getClientLayout(world.provider.getDimension());
		if (layout == null)
		{
			return;
		}
		Biome[][] biomes = new Biome[LayerLayout.SECTIONS][];
		for (LayerLayout.Entry entry : layout.getEntries())
		{
			byte[] layerIds = entry.index < ids.length ? ids[entry.index] : null;
			if (layerIds == null)
			{
				continue;
			}
			Biome[] column = new Biome[256];
			for (int i = 0; i < 256; i++)
			{
				column[i] = Biome.getBiome(layerIds[i] & 255, Biomes.PLAINS);
			}
			for (int s = entry.minY >> 4; s <= entry.maxY >> 4 && s < LayerLayout.SECTIONS; s++)
			{
				biomes[s] = column;
			}
		}
		for (int s = 0; s < biomes.length; s++)
		{
			if (biomes[s] == null)
			{
				LayerLayout.Entry nearest = layout.getNearestLayer((s << 4) + 8);
				if (nearest != null)
				{
					biomes[s] = biomes[nearest.minY >> 4];
				}
			}
		}
		((IOTGLayeredChunk) chunk).otgSetLayerBiomes(biomes);
		int x = chunk.x << 4;
		int z = chunk.z << 4;
		world.markBlockRangeForRenderUpdate(x, 0, z, x + 15, world.getHeight() - 1, z + 15);
	}

	@SubscribeEvent
	public void onChunkLoad(ChunkEvent.Load event)
	{
		if (!event.getWorld().isRemote || PENDING.isEmpty() || event.getWorld().provider.getDimension() != pendingDimension)
		{
			return;
		}
		Chunk chunk = event.getChunk();
		byte[][] biomes = PENDING.remove(ChunkPos.asLong(chunk.x, chunk.z));
		if (biomes != null)
		{
			apply(event.getWorld(), chunk, biomes);
		}
	}

	@SubscribeEvent
	public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event)
	{
		Minecraft.getMinecraft().addScheduledTask(new Runnable()
		{
			@Override
			public void run()
			{
				LayerManager.clearClientLayouts();
				LayerHooks.clientRain = new float[0];
				LayerHooks.clientThunder = new float[0];
				LayerHooks.clientCameraY = Double.NaN;
				weatherDimension = Integer.MIN_VALUE;
				PENDING.clear();
				PROVIDERS.clear();
				providersWorld = null;
				for (ForgeWorld world : PRESET_WORLDS)
				{
					world.unRegisterBiomes();
				}
				PRESET_WORLDS.clear();
			}
		});
	}

	// Weather of each layer: the camera's layer decides the rain, snow, thunder and sky drawn.

	private static int weatherDimension = Integer.MIN_VALUE;
	private static float[] prevRain = new float[0];
	private static float[] prevThunder = new float[0];

	public static void receiveWeather(final int dimension, final float[] rain, final float[] thunder)
	{
		Minecraft.getMinecraft().addScheduledTask(new Runnable()
		{
			@Override
			public void run()
			{
				if (dimension != weatherDimension || LayerHooks.clientRain.length != rain.length)
				{
					prevRain = rain.clone();
					prevThunder = thunder.clone();
				}
				else
				{
					prevRain = LayerHooks.clientRain;
					prevThunder = LayerHooks.clientThunder;
				}
				weatherDimension = dimension;
				LayerHooks.clientRain = rain;
				LayerHooks.clientThunder = thunder;
			}
		});
	}

	@SubscribeEvent
	public void onClientTick(TickEvent.ClientTickEvent event)
	{
		if (event.phase != TickEvent.Phase.END)
		{
			return;
		}
		applyCameraWeather(1.0F);
		// Strengths only change when the server says so.
		prevRain = LayerHooks.clientRain;
		prevThunder = LayerHooks.clientThunder;
	}

	@SubscribeEvent
	public void onRenderTick(TickEvent.RenderTickEvent event)
	{
		if (event.phase == TickEvent.Phase.START)
		{
			applyCameraWeather(event.renderTickTime);
		}
	}

	/**
	 * Gives the client world the rain and thunder of the layer the camera is
	 * in, if that's not the main layer (whose weather is the world's own).
	 */
	private static void applyCameraWeather(float partialTicks)
	{
		Minecraft mc = Minecraft.getMinecraft();
		World world = mc.world;
		Entity camera = mc.getRenderViewEntity();
		if (world == null || camera == null || camera.world != world)
		{
			LayerHooks.clientCameraY = Double.NaN;
			return;
		}
		LayerLayout layout = LayerManager.getClientLayout(world.provider.getDimension());
		if (layout == null)
		{
			LayerHooks.clientCameraY = Double.NaN;
			return;
		}
		double cameraY = camera.lastTickPosY + (camera.posY - camera.lastTickPosY) * partialTicks + camera.getEyeHeight();
		LayerHooks.clientCameraY = cameraY;
		LayerLayout.Entry entry = layout.getNearestLayer(cameraY);
		if (entry == null || entry.index == layout.mainIndex || weatherDimension != world.provider.getDimension())
		{
			return;
		}
		float[] rain = LayerHooks.clientRain;
		float[] thunder = LayerHooks.clientThunder;
		int i = entry.index;
		float rainNow = i < rain.length ? rain[i] : 0;
		float thunderNow = i < thunder.length ? thunder[i] : 0;
		float rainBefore = i < prevRain.length ? prevRain[i] : rainNow;
		float thunderBefore = i < prevThunder.length ? prevThunder[i] : thunderNow;
		world.setRainStrength(rainBefore + (rainNow - rainBefore) * partialTicks);
		world.setThunderStrength(thunderBefore + (thunderNow - thunderBefore) * partialTicks);
	}

	// The layer the camera is in

	/** The layer the camera is in, if the world is stacked; null otherwise. */
	public static LayerLayout.Entry getCameraLayer(World world)
	{
		if (world == null || !world.isRemote)
		{
			return null;
		}
		LayerLayout layout = LayerManager.getClientLayout(world.provider.getDimension());
		if (layout == null)
		{
			return null;
		}
		Entity camera = Minecraft.getMinecraft().getRenderViewEntity();
		if (camera == null || camera.world != world)
		{
			return null;
		}
		return layout.getNearestLayer(camera.posY + camera.getEyeHeight());
	}

	/**
	 * The layer the camera is in if its sky and fog differ from the world's
	 * own: any layer but Self.
	 */
	public static LayerLayout.Entry getForeignCameraLayer(World world)
	{
		LayerLayout.Entry entry = getCameraLayer(world);
		return entry == null || entry.sourceType == SourceType.Self ? null : entry;
	}

	/** True if OTG's biome fog shouldn't be used, because the camera is in a layer of another dimension or preset. */
	public static boolean isCameraInForeignLayer(World world)
	{
		return getForeignCameraLayer(world) != null;
	}

	/**
	 * The provider of the dimension a layer comes from, made for the client
	 * world, which decides that layer's sky, fog and light. Null for layers
	 * that use OTG settings or for which it couldn't be made.
	 */
	public static WorldProvider getProvider(World world, LayerLayout.Entry entry)
	{
		if (entry == null || entry.hasPresetSettings || entry.providerDimension == LayerLayout.NO_DIMENSION)
		{
			return null;
		}
		if (providersWorld != world)
		{
			PROVIDERS.clear();
			providersWorld = world;
		}
		if (PROVIDERS.containsKey(entry.providerDimension))
		{
			return PROVIDERS.get(entry.providerDimension);
		}
		WorldProvider provider = null;
		try
		{
			provider = DimensionManager.createProviderFor(entry.providerDimension);
			provider.setWorld(world);
			provider.setDimension(entry.providerDimension);
		}
		catch (RuntimeException e)
		{
			OTG.log(LogMarker.WARN, "Could not make the sky of dimension " + entry.providerDimension + " for a dimension layer: " + e);
			provider = null;
		}
		PROVIDERS.put(entry.providerDimension, provider);
		return provider;
	}

	// The End's sky, which vanilla only draws for dimension 1.

	private static Method renderSkyEnd;
	private static boolean renderSkyEndLooked;

	private static final IRenderHandler END_SKY = new IRenderHandler()
	{
		@Override
		public void render(float partialTicks, WorldClient world, Minecraft mc)
		{
			if (!renderSkyEndLooked)
			{
				renderSkyEndLooked = true;
				for (String name : new String[] { "renderSkyEnd", "func_180448_r" })
				{
					try
					{
						renderSkyEnd = RenderGlobal.class.getDeclaredMethod(name);
						renderSkyEnd.setAccessible(true);
						break;
					}
					catch (NoSuchMethodException e)
					{
						// Try the other name.
					}
				}
			}
			if (renderSkyEnd != null)
			{
				try
				{
					renderSkyEnd.invoke(mc.renderGlobal);
				}
				catch (Exception e)
				{
					renderSkyEnd = null;
				}
			}
		}
	};

	/** Sky renderer of a layer: its provider's, or the End sky for the End. */
	public static IRenderHandler getSkyRenderer(WorldProvider provider)
	{
		IRenderHandler renderer = provider.getSkyRenderer();
		if (renderer == null && provider.getDimensionType().getId() == 1)
		{
			return END_SKY;
		}
		return renderer;
	}
}
