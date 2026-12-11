package com.pg85.otg.forge.layers;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.pg85.otg.OTG;
import com.pg85.otg.forge.network.PacketDispatcher;
import com.pg85.otg.logging.LogMarker;
import com.pg85.otg.network.ConfigToNetworkSender;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerWakeUpEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.event.world.ChunkWatchEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;

/** Server-side events of stacked worlds. */
public class LayerEvents
{
	// Per-layer biomes, saved with the chunk and sent with it.

	@SubscribeEvent
	public void onChunkSave(ChunkDataEvent.Save event)
	{
		if (event.getWorld() != null && !event.getWorld().isRemote)
		{
			LayeredWorld.writeBiomes(event.getChunk(), event.getData().getCompoundTag("Level"));
			LayeredWorld layered = LayerManager.get(event.getWorld());
			if (layered != null)
			{
				layered.residency.onChunkSave(event.getChunk(), event.getData().getCompoundTag("Level"));
			}
		}
	}

	@SubscribeEvent
	public void onChunkLoad(ChunkDataEvent.Load event)
	{
		// Runs on the server thread, once the chunk has its entities but before it is in the world.
		if (event.getWorld() != null && !event.getWorld().isRemote)
		{
			LayeredWorld.readBiomes(event.getChunk(), event.getData().getCompoundTag("Level"));
			LayeredWorld layered = LayerManager.getOrCreate(event.getWorld());
			if (layered != null)
			{
				layered.residency.onChunkDataLoad(event.getChunk(), event.getData().getCompoundTag("Level"));
			}
		}
	}

	@SubscribeEvent
	public void onChunkLoaded(ChunkEvent.Load event)
	{
		if (!event.getWorld().isRemote)
		{
			LayeredWorld layered = LayerManager.get(event.getWorld());
			if (layered != null)
			{
				layered.residency.onChunkLoaded(event.getChunk());
			}
		}
	}

	@SubscribeEvent
	public void onChunkUnloaded(ChunkEvent.Unload event)
	{
		if (!event.getWorld().isRemote)
		{
			LayeredWorld layered = LayerManager.get(event.getWorld());
			if (layered != null)
			{
				layered.residency.onChunkUnloaded(event.getChunk());
			}
		}
	}

	@SubscribeEvent
	public void onChunkUnwatch(ChunkWatchEvent.UnWatch event)
	{
		EntityPlayerMP player = event.getPlayer();
		LayeredWorld layered = LayerManager.get(player.world);
		if (layered != null)
		{
			layered.residency.onUnwatch(player, player.world.getChunkProvider().getLoadedChunk(event.getChunk().x, event.getChunk().z));
		}
	}

	// Which layers are live, per-layer weather.

	@SubscribeEvent
	public void onWorldTick(TickEvent.WorldTickEvent event)
	{
		if (event.side != Side.SERVER)
		{
			return;
		}
		LayeredWorld layered = LayerManager.get(event.world);
		if (layered == null)
		{
			return;
		}
		if (event.phase == TickEvent.Phase.START)
		{
			layered.residency.tickStart();
		}
		else
		{
			layered.residency.tickEnd();
		}
	}

	/** /weather in a layer with its own weather sets that layer's. */
	@SubscribeEvent
	public void onCommand(CommandEvent event)
	{
		if (!"weather".equals(event.getCommand().getName()) || event.getParameters().length < 1)
		{
			return;
		}
		World world = event.getSender().getEntityWorld();
		LayeredWorld layered = world != null && !world.isRemote ? LayerManager.get(world) : null;
		if (layered == null)
		{
			return;
		}
		StackedLayer layer = layered.getNearestLayer(event.getSender().getPositionVector().y);
		if (layer == null || layered.weather.isMain(layer) || !layered.weather.hasOwnWeather(layer))
		{
			return;
		}
		String kind = event.getParameters()[0];
		if (!"clear".equalsIgnoreCase(kind) && !"rain".equalsIgnoreCase(kind) && !"thunder".equalsIgnoreCase(kind))
		{
			return;
		}
		int ticks = (300 + world.rand.nextInt(600)) * 20;
		if (event.getParameters().length > 1)
		{
			try
			{
				ticks = Math.max(1, Math.min(1000000, Integer.parseInt(event.getParameters()[1]))) * 20;
			}
			catch (NumberFormatException e)
			{
				return;
			}
		}
		if (!event.getCommand().checkPermission(world.getMinecraftServer(), event.getSender()))
		{
			return;
		}
		boolean rain = !"clear".equalsIgnoreCase(kind);
		boolean thunder = "thunder".equalsIgnoreCase(kind);
		layered.weather.setWeather(layer, rain, thunder, ticks);
		event.getSender().sendMessage(new TextComponentString("Set the weather of this dimension layer to " + kind.toLowerCase()));
		event.setCanceled(true);
	}

	/** Sleeping through the night clears the weather of the layer slept in. */
	@SubscribeEvent
	public void onWakeUp(PlayerWakeUpEvent event)
	{
		EntityPlayer player = event.getEntityPlayer();
		if (player.world.isRemote || event.wakeImmediately() || event.updateWorld())
		{
			return;
		}
		LayeredWorld layered = LayerManager.get(player.world);
		StackedLayer layer = layered != null ? layered.getNearestLayer(player.posY) : null;
		if (layer != null && !layered.weather.isMain(layer))
		{
			layered.weather.clearWeather(layer);
		}
	}

	@SubscribeEvent
	public void onChunkWatch(ChunkWatchEvent.Watch event)
	{
		EntityPlayerMP player = event.getPlayer();
		LayeredWorld layered = LayerManager.getOrCreate(player.world);
		if (layered == null)
		{
			return;
		}
		Chunk chunk = event.getChunkInstance();
		if (chunk == null)
		{
			chunk = player.world.getChunkProvider().getLoadedChunk(event.getChunk().x, event.getChunk().z);
		}
		if (chunk != null)
		{
			layered.residency.onWatch(player, chunk);
		}
		byte[][] biomes = chunk != null ? layered.getLayerBiomeIds(chunk) : null;
		if (biomes != null)
		{
			PacketDispatcher.sendTo(new LayerBiomesMessage(player.dimension, chunk.x, chunk.z, biomes), player);
		}
	}

	// The layout, sent whenever a player enters a world.

	@SubscribeEvent
	public void onLogin(PlayerEvent.PlayerLoggedInEvent event)
	{
		sendLayout(event.player);
	}

	@SubscribeEvent
	public void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event)
	{
		sendLayout(event.player);
	}

	@SubscribeEvent
	public void onRespawn(PlayerEvent.PlayerRespawnEvent event)
	{
		sendLayout(event.player);
	}

	static void sendLayout(EntityPlayer player)
	{
		if (!(player instanceof EntityPlayerMP) || player.world.isRemote)
		{
			return;
		}
		LayeredWorld layered = LayerManager.getOrCreate(player.world);
		List<byte[]> presetConfigs = new ArrayList<byte[]>();
		if (layered != null)
		{
			for (StackedLayer layer : layered.getLayers())
			{
				if (layer.forgeWorld != null && layer.ownsBiomes)
				{
					try
					{
						ByteArrayOutputStream bytes = new ByteArrayOutputStream();
						ConfigToNetworkSender.writeConfigsToStream(layer.forgeWorld.getConfigs(), new DataOutputStream(bytes), false);
						presetConfigs.add(bytes.toByteArray());
					}
					catch (IOException e)
					{
						OTG.log(LogMarker.ERROR, "Could not send the biomes of dimension layer " + layer.config + ": " + e);
					}
				}
			}
		}
		PacketDispatcher.sendTo(new LayerLayoutMessage(player.dimension, layered != null ? layered.layout : null, presetConfigs), (EntityPlayerMP) player);
		if (layered != null)
		{
			layered.weather.sendTo((EntityPlayerMP) player);
			// Where the player arrives is made live (and generated) right away.
			StackedLayer layer = layered.getNearestLayer(player.posY);
			if (layer != null)
			{
				layered.residency.ensureLive(layer, (int) Math.floor(player.posX), (int) Math.floor(player.posZ), 1);
			}
		}
	}

	// Saving and unloading

	@SubscribeEvent
	public void onWorldSave(WorldEvent.Save event)
	{
		LayeredWorld layered = LayerManager.get(event.getWorld());
		if (layered != null)
		{
			layered.saveLayerData();
		}
	}

	@SubscribeEvent
	public void onWorldUnload(WorldEvent.Unload event)
	{
		if (!event.getWorld().isRemote)
		{
			LayerManager.unload(event.getWorld());
		}
	}

	// Portals: after OTG's own portals had their turn.

	@SubscribeEvent(priority = EventPriority.LOW)
	public void onTravelToDimension(EntityTravelToDimensionEvent event)
	{
		if (!event.isCanceled() && LayerPortals.travel(event.getEntity(), event.getDimension()))
		{
			event.setCanceled(true);
		}
	}

	// Water turns to steam in layers where it would in their own dimension. Runs on both sides.

	@SubscribeEvent
	public void onBucket(FillBucketEvent event)
	{
		World world = event.getWorld();
		RayTraceResult target = event.getTarget();
		if (world == null || target == null || target.typeOfHit != RayTraceResult.Type.BLOCK || event.getEmptyBucket().getItem() != Items.WATER_BUCKET)
		{
			return;
		}
		LayerLayout layout = LayerManager.getLayout(world);
		if (layout == null)
		{
			return;
		}
		BlockPos hit = target.getBlockPos();
		BlockPos pos = world.getBlockState(hit).getBlock().isReplaceable(world, hit) ? hit : hit.offset(target.sideHit);
		LayerLayout.Entry entry = layout.getLayerAt(pos.getY());
		if (entry == null || !entry.doesWaterVaporize || !world.isBlockModifiable(event.getEntityPlayer(), pos))
		{
			return;
		}
		world.playSound(event.getEntityPlayer(), pos, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.5F,
			2.6F + (world.rand.nextFloat() - world.rand.nextFloat()) * 0.8F);
		for (int i = 0; i < 8; i++)
		{
			world.spawnParticle(EnumParticleTypes.SMOKE_LARGE, pos.getX() + Math.random(), pos.getY() + Math.random(), pos.getZ() + Math.random(), 0, 0, 0);
		}
		event.setFilledBucket(new ItemStack(Items.BUCKET));
		event.setResult(Event.Result.ALLOW);
	}
}
