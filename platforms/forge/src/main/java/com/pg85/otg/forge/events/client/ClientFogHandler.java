package com.pg85.otg.forge.events.client;

import com.pg85.otg.OTG;
import com.pg85.otg.common.LocalBiome;
import com.pg85.otg.configuration.biome.BiomeConfig;
import com.pg85.otg.forge.ForgeEngine;
import com.pg85.otg.forge.compat.EmbeddiumCompat;
import com.pg85.otg.forge.dimensions.OTGWorldProvider;
import com.pg85.otg.forge.world.ForgeWorld;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.common.ForgeModContainer;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * The fog color and distance of the biomes around the camera, blended.
 * Adapted from Minecraft and Biomes O' Plenty.
 * <p>
 * Minecraft sets up fog several times a frame (sky, terrain, clouds...), and
 * each time this handler is asked for it. The blend only depends on where the
 * camera is, so it is worked out once for a camera position (which changes
 * at most once a tick), and the biomes around the camera are only looked up
 * again when it enters another block.
 * <p>
 * Fog distances are written through GlStateManager: Embeddium Legacy's
 * terrain shader reads them from there, so writing them straight to OpenGL
 * would fog entities and the sky but not the terrain. They are based on the
 * fog distance Embeddium's settings chose, and left alone where Embeddium
 * wants its own (fog turned off, its cloud and shadow passes, underwater).
 *
 * @see net.minecraft.client.renderer.RenderGlobal
 * @see <a href=
 *      "https://github.com/Glitchfiend/BiomesOPlenty/blob/BOP-1.12.x-7.0.x/src/main/java/biomesoplenty/common/handler/FogEventHandler.java">https://github.com/Glitchfiend/BiomesOPlenty/blob/BOP-1.12.x-7.0.x/src/main/java/biomesoplenty/common/handler/FogEventHandler.java</a>
 */
@SideOnly(Side.CLIENT)
public class ClientFogHandler
{
	/** Largest blend distance in ForgeModContainer.blendRanges. */
	private static final int MAX_BLEND_DISTANCE = 34;
	private static final int MAX_GRID_WIDTH = MAX_BLEND_DISTANCE * 2 + 1;
	/** Fog start as a share of the fog end that vanilla uses, and that OTG's biome fog scales from. */
	private static final float VANILLA_START_RATIO = 0.75f;

	// The biomes around the camera: a square of (2 * blend distance + 1) columns centered on the camera's block,
	// sampled in the chunk section the camera is in (each layer of a stacked world has its own biomes).
	private final BiomeConfig[] grid = new BiomeConfig[MAX_GRID_WIDTH * MAX_GRID_WIDTH];
	private boolean gridComplete;
	private String gridWorld;
	private int gridX, gridZ, gridSection, gridBlend = -1;

	// The blend of that square for the exact camera position. The columns at the edges count for the part
	// of them the camera's square covers, so the fog changes smoothly while walking.
	private final Blend blend = new Blend();
	private boolean blendValid;
	private double blendPosX = Double.NaN, blendPosZ = Double.NaN;

	private static final class Blend
	{
		BiomeConfig center;
		int distance;
		/** Whether any biome around the camera has fog settings of its own. */
		boolean anyBiomeFog;
		float fogDistanceSum, fogDistanceWeight;
		double red, green, blue, colorWeight;
	}

	@SubscribeEvent
	public void onGetFogColor(EntityViewRenderEvent.FogColors event)
	{
		Entity entity = event.getEntity();
		if (!(entity instanceof EntityPlayer) || !isOtgFog(entity))
		{
			return;
		}
		ForgeWorld forgeWorld = ((ForgeEngine) OTG.getEngine()).getWorld(entity.world);
		Blend blend = forgeWorld != null ? getBlend(forgeWorld, entity) : null;
		if (blend == null || blend.center == null || blend.colorWeight <= 0 || blend.distance <= 0)
		{
			return;
		}

		float partialTicks = (float) event.getRenderPartialTicks();
		BiomeConfig center = blend.center;
		// Darker at night, in the rain and in storms, as much as the camera's biome says.
		float time = MathHelper.clamp(MathHelper.cos(entity.world.getCelestialAngle(partialTicks) * (float) Math.PI * 2.0F) * 2.0F + 0.5F, 0.0f, 1.0f);
		float baseScale = 1.0f - (1.0f - time) * center.fogTimeWeight;
		float rainStrength = entity.world.getRainStrength(partialTicks);
		float thunderStrength = entity.world.getThunderStrength(partialTicks);
		if (thunderStrength >= 0.0f)
		{
			baseScale *= Math.min(1.0f - thunderStrength * center.fogThunderWeight, 1.0f - rainStrength * center.fogRainWeight);
		}
		else if (rainStrength >= 0.0f)
		{
			baseScale *= 1.0f - rainStrength * center.fogRainWeight;
		}

		double scale = baseScale / 255.0 / blend.colorWeight;
		double weightMixed = (blend.distance * 2) * (blend.distance * 2);
		double weightDefault = weightMixed - blend.colorWeight;
		event.setRed((float) ((blend.red * scale * blend.colorWeight + event.getRed() * weightDefault) / weightMixed));
		event.setGreen((float) ((blend.green * scale * blend.colorWeight + event.getGreen() * weightDefault) / weightMixed));
		event.setBlue((float) ((blend.blue * scale * blend.colorWeight + event.getBlue() * weightDefault) / weightMixed));
	}

	@SubscribeEvent
	public void onRenderFog(EntityViewRenderEvent.RenderFogEvent event)
	{
		Entity entity = event.getEntity();
		if (!isOtgFog(entity) || EmbeddiumCompat.leavesFogAlone())
		{
			// Minecraft's (or Embeddium's) fog distances, as they were just set up.
			return;
		}
		ForgeWorld forgeWorld = ((ForgeEngine) OTG.getEngine()).getWorld(entity.world);
		Blend blend = forgeWorld != null ? getBlend(forgeWorld, entity) : null;
		if (blend == null || !blend.anyBiomeFog)
		{
			return;
		}

		// The fog end just set up: the render distance, or the distance chosen in Embeddium's settings.
		float far = EmbeddiumCompat.getFogEnd(event.getFarPlaneDistance());
		float weightMixed = (blend.distance * 2) * (blend.distance * 2);
		float weightDefault = Math.max(0.0f, weightMixed - blend.fogDistanceWeight);
		float fogDistanceAvg = blend.fogDistanceWeight == 0.0f ? 0.0f : blend.fogDistanceSum / blend.fogDistanceWeight;
		float fogDistance = Math.min((blend.fogDistanceSum * 240.0f + far * weightDefault) / weightMixed, far);
		float scaleBiome = 0.1f * (1.0f - fogDistanceAvg) + VANILLA_START_RATIO * fogDistanceAvg;
		float startScale = (scaleBiome * blend.fogDistanceWeight + VANILLA_START_RATIO * weightDefault) / weightMixed;

		if (event.getFogMode() < 0)
		{
			GlStateManager.setFogStart(0.0F);
		} else {
			// Fog that starts nearer or further than vanilla's in Embeddium's settings does so here too.
			float startFactor = EmbeddiumCompat.getFogStartRatio(VANILLA_START_RATIO) / VANILLA_START_RATIO;
			GlStateManager.setFogStart(Math.min(fogDistance * startScale * startFactor, fogDistance - 0.5f));
		}
		GlStateManager.setFogEnd(fogDistance);
	}

	/** Whether the fog around the entity is that of OTG's biomes. */
	private static boolean isOtgFog(Entity entity)
	{
		return entity.world.provider instanceof OTGWorldProvider
			// A dimension layer of another dimension or preset has the fog of its own provider.
			&& !com.pg85.otg.forge.layers.client.ClientLayers.isCameraInForeignLayer(entity.world);
	}

	private static int blendDistance()
	{
		GameSettings settings = Minecraft.getMinecraft().gameSettings;
		int[] ranges = ForgeModContainer.blendRanges;
		if (settings.fancyGraphics && settings.renderDistanceChunks >= 0 && settings.renderDistanceChunks < ranges.length)
		{
			return Math.min(ranges[settings.renderDistanceChunks], MAX_BLEND_DISTANCE);
		}
		return 6;
	}

	/** The blend around the camera, or null if some of the biomes around it aren't loaded yet. */
	private Blend getBlend(ForgeWorld world, Entity entity)
	{
		int distance = blendDistance();
		int blockX = MathHelper.floor(entity.posX);
		int blockZ = MathHelper.floor(entity.posZ);
		int section = MathHelper.clamp(MathHelper.floor(entity.posY + entity.getEyeHeight()), 0, entity.world.getHeight() - 1) >> 4;

		boolean gridChanged = false;
		if (!world.getName().equals(this.gridWorld) || blockX != this.gridX || blockZ != this.gridZ || section != this.gridSection
			|| distance != this.gridBlend || !this.gridComplete)
		{
			fillGrid(world, blockX, blockZ, section, distance);
			gridChanged = true;
		}
		if (!this.gridComplete)
		{
			return null;
		}
		if (gridChanged || !this.blendValid || entity.posX != this.blendPosX || entity.posZ != this.blendPosZ)
		{
			computeBlend(entity.posX, entity.posZ, blockX, blockZ, distance);
			this.blendPosX = entity.posX;
			this.blendPosZ = entity.posZ;
			this.blendValid = true;
		}
		return this.blend;
	}

	private void fillGrid(ForgeWorld world, int blockX, int blockZ, int section, int distance)
	{
		this.gridWorld = world.getName();
		this.gridX = blockX;
		this.gridZ = blockZ;
		this.gridSection = section;
		this.gridBlend = distance;
		this.blendValid = false;
		int width = distance * 2 + 1;
		int y = (section << 4) + 8;
		for (int x = -distance; x <= distance; x++)
		{
			for (int z = -distance; z <= distance; z++)
			{
				Biome biome = world.getBiomeFromChunk(blockX + x, y, blockZ + z);
				LocalBiome localBiome = biome != null ? world.getBiomeByNameOrNull(biome.getBiomeName()) : null;
				BiomeConfig config = localBiome != null ? localBiome.getBiomeConfig() : null;
				if (config == null)
				{
					// Not loaded yet, or not an OTG biome: no OTG fog until it is.
					this.gridComplete = false;
					return;
				}
				this.grid[(x + distance) * width + z + distance] = config;
			}
		}
		this.gridComplete = true;
	}

	private void computeBlend(double posX, double posZ, int blockX, int blockZ, int distance)
	{
		Blend blend = this.blend;
		int width = distance * 2 + 1;
		blend.distance = distance;
		blend.center = this.grid[distance * width + distance];
		blend.anyBiomeFog = false;
		blend.fogDistanceSum = 0;
		blend.fogDistanceWeight = 0;
		blend.red = blend.green = blend.blue = blend.colorWeight = 0;
		for (int x = -distance; x <= distance; x++)
		{
			for (int z = -distance; z <= distance; z++)
			{
				BiomeConfig config = this.grid[(x + distance) * width + z + distance];
				if (config.fogColor == 0x000000)
				{
					continue;
				}
				blend.anyBiomeFog = true;
				double weight = 1.0;
				double differenceX = edgeWeight(posX, blockX, x, distance);
				double differenceZ = edgeWeight(posZ, blockZ, z, distance);
				if (differenceX >= 0.0)
				{
					weight *= differenceX;
				}
				if (differenceZ >= 0.0)
				{
					weight *= differenceZ;
				}
				blend.fogDistanceSum += (1.0f - config.fogDensity) * weight;
				blend.fogDistanceWeight += weight;
				blend.red += ((config.fogColor & 0xFF0000) >> 16) * weight;
				blend.green += ((config.fogColor & 0x00FF00) >> 8) * weight;
				blend.blue += (config.fogColor & 0x0000FF) * weight;
				blend.colorWeight += weight;
			}
		}
	}

	/** How much of an edge column the camera's square covers, or -1 for columns inside it. */
	private static double edgeWeight(double rawCoord, int blockCoord, int pos, int distance)
	{
		if (pos == -distance)
		{
			return 1.0 - (rawCoord - blockCoord);
		}
		else if (pos == distance)
		{
			return rawCoord - blockCoord;
		}
		return -1.0;
	}
}
