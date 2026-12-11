package com.pg85.otg.forge.layers;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import com.google.common.base.Predicate;
import com.pg85.otg.OTG;
import com.pg85.otg.configuration.world.DimensionLayer.SourceType;
import com.pg85.otg.forge.dimensions.OTGWorldProvider;
import com.pg85.otg.forge.network.PacketDispatcher;
import com.pg85.otg.logging.LogMarker;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.effect.EntityLightningBolt;
import net.minecraft.entity.passive.EntitySkeletonHorse;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

/**
 * The weather of each layer of a stacked world. The main (spawn) layer has the
 * world's own weather; every other layer whose dimension has a sky has its own
 * cycle of rain and thunder, as vanilla's, saved with the world. Rain, snow,
 * ice and lightning fall in each layer from its own weather, onto its own
 * ground: a floating island in the layer above doesn't keep the rain off.
 */
public final class LayerWeather
{
	private static final class State
	{
		int rainTime;
		int thunderTime;
		boolean raining;
		boolean thundering;
		float rain;
		float thunder;
	}

	private final LayeredWorld layered;
	private final WorldServer world;
	private final File file;
	/** Weather of each layer that has its own, by layer index; null for the main layer and layers without weather. */
	private final State[] states;
	private final float[] sentRain;
	private final float[] sentThunder;
	private final Random random = new Random();
	private int updateLCG = new Random().nextInt();

	LayerWeather(LayeredWorld layered, File file)
	{
		this.layered = layered;
		this.world = layered.real;
		this.file = file;
		int count = layered.getLayers().size();
		this.states = new State[count];
		this.sentRain = new float[count];
		this.sentThunder = new float[count];
		int main = layered.getMainLayer().entry.index;
		for (StackedLayer layer : layered.getLayers())
		{
			if (layer.entry.index != main && hasWeather(layer))
			{
				this.states[layer.entry.index] = new State();
			}
		}
		load();
	}

	/** True if a layer's dimension has a sky, and so weather. */
	private static boolean hasWeather(StackedLayer layer)
	{
		switch (layer.config.sourceType)
		{
			case Self:
			case Preset:
				return layer.entry.hasSkyLight;
			case Dimension:
			case WorldType:
				return layer.getProxy() != null && layer.getProxy().provider.hasSkyLight();
			default:
				return false;
		}
	}

	public boolean isMain(StackedLayer layer)
	{
		return layer == this.layered.getMainLayer();
	}

	public boolean hasOwnWeather(StackedLayer layer)
	{
		return this.states[layer.entry.index] != null;
	}

	public float getRainStrength(StackedLayer layer)
	{
		if (isMain(layer))
		{
			return this.world.getRainStrength(1.0F);
		}
		State state = this.states[layer.entry.index];
		return state != null ? state.rain : 0;
	}

	/** Thunder strength as vanilla's World.getThunderStrength: thunder times rain. */
	public float getThunderStrength(StackedLayer layer)
	{
		if (isMain(layer))
		{
			return this.world.getThunderStrength(1.0F);
		}
		State state = this.states[layer.entry.index];
		return state != null ? state.thunder * state.rain : 0;
	}

	public boolean isRaining(StackedLayer layer)
	{
		return getRainStrength(layer) > 0.2F;
	}

	public boolean isThundering(StackedLayer layer)
	{
		return getThunderStrength(layer) > 0.9F;
	}

	/** Sets the weather of a layer that has its own, as /weather does: clear, rain or thunder for the given ticks. */
	public void setWeather(StackedLayer layer, boolean raining, boolean thundering, int ticks)
	{
		State state = this.states[layer.entry.index];
		if (state == null)
		{
			return;
		}
		state.raining = raining;
		state.thundering = thundering;
		state.rainTime = ticks;
		state.thunderTime = ticks;
	}

	/** Clears the rain and thunder of a layer, as sleeping through the night does. */
	public void clearWeather(StackedLayer layer)
	{
		State state = this.states[layer.entry.index];
		if (state != null)
		{
			state.raining = false;
			state.thundering = false;
			state.rainTime = 0;
			state.thunderTime = 0;
		}
	}

	// Ticking

	void tick()
	{
		boolean cycle = this.world.getGameRules().getBoolean("doWeatherCycle");
		for (State state : this.states)
		{
			if (state == null)
			{
				continue;
			}
			if (cycle)
			{
				// As vanilla's World.updateWeatherBody.
				if (state.thunderTime <= 0)
				{
					state.thunderTime = state.thundering ? this.random.nextInt(12000) + 3600 : this.random.nextInt(168000) + 12000;
				}
				else if (--state.thunderTime <= 0)
				{
					state.thundering = !state.thundering;
				}
				if (state.rainTime <= 0)
				{
					state.rainTime = state.raining ? this.random.nextInt(12000) + 12000 : this.random.nextInt(168000) + 12000;
				}
				else if (--state.rainTime <= 0)
				{
					state.raining = !state.raining;
				}
			}
			state.thunder = clamp(state.thunder + (state.thundering ? 0.01F : -0.01F));
			state.rain = clamp(state.rain + (state.raining ? 0.01F : -0.01F));
		}
		sendChanges();
		tickBlocks();
	}

	private static float clamp(float value)
	{
		return value < 0 ? 0 : value > 1 ? 1 : value;
	}

	// Rain, snow, ice and lightning, as vanilla's WorldServer.updateBlocks does for the world (turned off by OTGWorldProvider).

	private void tickBlocks()
	{
		List<StackedLayer> layers = this.layered.getLayers();
		for (Iterator<Chunk> iterator = this.world.getPlayerChunkMap().getChunkIterator(); iterator.hasNext();)
		{
			Chunk chunk = iterator.next();
			LayerColumn column = LayerColumn.get(chunk);
			if (column == null)
			{
				continue;
			}
			for (StackedLayer layer : layers)
			{
				if (!column.isLive(layer.entry.index) || (!isMain(layer) && !hasOwnWeather(layer)))
				{
					continue;
				}
				tickLightning(chunk, column, layer);
				tickSnowAndIce(chunk, column, layer);
			}
		}
	}

	private BlockPos randomColumn(Chunk chunk)
	{
		this.updateLCG = this.updateLCG * 3 + 1013904223;
		int bits = this.updateLCG >> 2;
		return new BlockPos((chunk.x << 4) + (bits & 15), 0, (chunk.z << 4) + (bits >> 8 & 15));
	}

	private void tickLightning(Chunk chunk, LayerColumn column, final StackedLayer layer)
	{
		if (!canDoLightning(layer, chunk) || !isRaining(layer) || !isThundering(layer) || this.world.rand.nextInt(100000) != 0)
		{
			return;
		}
		BlockPos column2D = randomColumn(chunk);
		BlockPos pos = new BlockPos(column2D.getX(), LayerHooks.getPrecipitationY(chunk, column, layer, column2D.getX(), column2D.getZ()), column2D.getZ());
		// Strike a living thing under the open sky of the layer nearby, if there is one.
		AxisAlignedBB area = new AxisAlignedBB(pos, new BlockPos(pos.getX(), layer.config.maxY + 1, pos.getZ())).grow(3.0D);
		List<EntityLivingBase> targets = this.world.getEntitiesWithinAABB(EntityLivingBase.class, area, new Predicate<EntityLivingBase>()
		{
			@Override
			public boolean apply(EntityLivingBase entity)
			{
				return entity != null && entity.isEntityAlive() && isUnderOpenSky(entity.getPosition(), layer);
			}
		});
		if (!targets.isEmpty())
		{
			pos = targets.get(this.world.rand.nextInt(targets.size())).getPosition();
		}
		if (!this.world.isRainingAt(pos))
		{
			return;
		}
		DifficultyInstance difficulty = this.world.getDifficultyForLocation(pos);
		if (this.world.getGameRules().getBoolean("doMobSpawning") && this.world.rand.nextDouble() < difficulty.getAdditionalDifficulty() * 0.01D)
		{
			EntitySkeletonHorse horse = new EntitySkeletonHorse(this.world);
			horse.setTrap(true);
			horse.setGrowingAge(0);
			horse.setPosition(pos.getX(), pos.getY(), pos.getZ());
			this.world.spawnEntity(horse);
			this.world.addWeatherEffect(new EntityLightningBolt(this.world, pos.getX(), pos.getY(), pos.getZ(), true));
		}
		else
		{
			this.world.addWeatherEffect(new EntityLightningBolt(this.world, pos.getX(), pos.getY(), pos.getZ(), false));
		}
	}

	private boolean isUnderOpenSky(BlockPos pos, StackedLayer layer)
	{
		Chunk chunk = this.world.getChunkProvider().getLoadedChunk(pos.getX() >> 4, pos.getZ() >> 4);
		LayerColumn column = LayerColumn.get(chunk);
		return column != null && LayerHooks.getPrecipitationY(chunk, column, layer, pos.getX(), pos.getZ()) <= pos.getY();
	}

	private void tickSnowAndIce(Chunk chunk, LayerColumn column, StackedLayer layer)
	{
		if (this.world.rand.nextInt(16) != 0 || !canDoRainSnowIce(layer, chunk))
		{
			return;
		}
		BlockPos column2D = randomColumn(chunk);
		int y = LayerHooks.getPrecipitationY(chunk, column, layer, column2D.getX(), column2D.getZ());
		if (y <= layer.config.minY)
		{
			// Nothing to fall on in this column of the layer.
			return;
		}
		BlockPos top = new BlockPos(column2D.getX(), y, column2D.getZ());
		BlockPos ground = top.down();
		if (this.world.isAreaLoaded(ground, 1) && this.world.canBlockFreezeNoWater(ground))
		{
			this.world.setBlockState(ground, Blocks.ICE.getDefaultState());
		}
		if (isRaining(layer))
		{
			if (y <= layer.config.maxY && this.world.canSnowAt(top, true))
			{
				this.world.setBlockState(top, Blocks.SNOW_LAYER.getDefaultState());
			}
			if (this.world.getBiome(ground).canRain())
			{
				IBlockState state = this.world.getBlockState(ground);
				state.getBlock().fillWithRain(this.world, ground);
			}
		}
	}

	private boolean canDoLightning(StackedLayer layer, Chunk chunk)
	{
		if (layer.config.sourceType == SourceType.Self && this.world.provider instanceof OTGWorldProvider)
		{
			return ((OTGWorldProvider) this.world.provider).getCanDoLightningSetting();
		}
		if ((layer.config.sourceType == SourceType.Dimension || layer.config.sourceType == SourceType.WorldType) && layer.getProxy() != null)
		{
			return layer.getProxy().provider.canDoLightning(chunk);
		}
		return true;
	}

	private boolean canDoRainSnowIce(StackedLayer layer, Chunk chunk)
	{
		if (layer.config.sourceType == SourceType.Self && this.world.provider instanceof OTGWorldProvider)
		{
			return ((OTGWorldProvider) this.world.provider).getCanDoRainSnowIceSetting();
		}
		if ((layer.config.sourceType == SourceType.Dimension || layer.config.sourceType == SourceType.WorldType) && layer.getProxy() != null)
		{
			return layer.getProxy().provider.canDoRainSnowIce(chunk);
		}
		return true;
	}

	// Sending to clients

	private void sendChanges()
	{
		boolean changed = false;
		for (StackedLayer layer : this.layered.getLayers())
		{
			int index = layer.entry.index;
			if (this.states[index] == null && !isMain(layer))
			{
				continue;
			}
			if (Math.abs(getRainStrength(layer) - this.sentRain[index]) > 0.001F || Math.abs(getThunderStrength(layer) - this.sentThunder[index]) > 0.001F)
			{
				changed = true;
			}
		}
		if (!changed)
		{
			return;
		}
		LayerWeatherMessage message = makeMessage();
		for (EntityPlayer player : this.world.playerEntities)
		{
			if (player instanceof EntityPlayerMP)
			{
				PacketDispatcher.sendTo(message, (EntityPlayerMP) player);
			}
		}
	}

	private LayerWeatherMessage makeMessage()
	{
		int count = this.states.length;
		float[] rain = new float[count];
		float[] thunder = new float[count];
		for (StackedLayer layer : this.layered.getLayers())
		{
			int index = layer.entry.index;
			State state = this.states[index];
			if (state != null)
			{
				rain[index] = state.rain;
				thunder[index] = state.thunder;
			}
			else if (isMain(layer))
			{
				// The world's own weather, which clients also get from vanilla; sent so they have it while they show another layer's.
				rain[index] = this.world.getRainStrength(1.0F);
				thunder[index] = rain[index] > 0 ? Math.min(1.0F, this.world.getThunderStrength(1.0F) / rain[index]) : 0;
			}
			this.sentRain[index] = getRainStrength(layer);
			this.sentThunder[index] = getThunderStrength(layer);
		}
		return new LayerWeatherMessage(this.world.provider.getDimension(), rain, thunder);
	}

	/** Sends a player the weather of all layers, when they arrive in the world. */
	void sendTo(EntityPlayerMP player)
	{
		PacketDispatcher.sendTo(makeMessage(), player);
	}

	// Saving

	private void load()
	{
		if (!this.file.isFile())
		{
			return;
		}
		try (FileInputStream in = new FileInputStream(this.file))
		{
			NBTTagCompound tag = CompressedStreamTools.readCompressed(in);
			for (StackedLayer layer : this.layered.getLayers())
			{
				State state = this.states[layer.entry.index];
				String key = "Layer" + layer.config.minY;
				if (state == null || !tag.hasKey(key, 10))
				{
					continue;
				}
				NBTTagCompound saved = tag.getCompoundTag(key);
				state.rainTime = saved.getInteger("RainTime");
				state.thunderTime = saved.getInteger("ThunderTime");
				state.raining = saved.getBoolean("Raining");
				state.thundering = saved.getBoolean("Thundering");
				state.rain = saved.getFloat("Rain");
				state.thunder = saved.getFloat("Thunder");
			}
		}
		catch (IOException | RuntimeException e)
		{
			OTG.log(LogMarker.WARN, "Could not read the weather of the dimension layers from " + this.file + ": " + e);
		}
	}

	void save()
	{
		NBTTagCompound tag = new NBTTagCompound();
		boolean any = false;
		for (StackedLayer layer : this.layered.getLayers())
		{
			State state = this.states[layer.entry.index];
			if (state == null)
			{
				continue;
			}
			NBTTagCompound saved = new NBTTagCompound();
			saved.setInteger("RainTime", state.rainTime);
			saved.setInteger("ThunderTime", state.thunderTime);
			saved.setBoolean("Raining", state.raining);
			saved.setBoolean("Thundering", state.thundering);
			saved.setFloat("Rain", state.rain);
			saved.setFloat("Thunder", state.thunder);
			tag.setTag("Layer" + layer.config.minY, saved);
			any = true;
		}
		if (!any)
		{
			return;
		}
		this.file.getParentFile().mkdirs();
		try (FileOutputStream out = new FileOutputStream(this.file))
		{
			CompressedStreamTools.writeCompressed(tag, out);
		}
		catch (IOException e)
		{
			OTG.log(LogMarker.WARN, "Could not save the weather of the dimension layers to " + this.file + ": " + e);
		}
	}
}
