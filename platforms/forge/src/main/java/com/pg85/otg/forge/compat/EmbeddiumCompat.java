package com.pg85.otg.forge.compat;

import org.taumc.celeritas.impl.render.terrain.fog.GLStateManagerFogService;

import com.michaelsebero.embeddiumlegacy.extra.client.CloudPassState;
import com.michaelsebero.embeddiumlegacy.extra.client.DimensionFog;
import com.michaelsebero.embeddiumlegacy.extra.client.ExtraClientMod;
import com.michaelsebero.embeddiumlegacy.extra.client.FogState;
import com.michaelsebero.embeddiumlegacy.extra.client.gui.ExtraGameOptions;
import com.michaelsebero.embeddiumlegacy.extra.compat.ShaderPassCompat;

import net.minecraft.util.math.MathHelper;

import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Settings and render state of Embeddium Legacy, the renderer OTG needs on the client. Only
 * this class refers to Embeddium's classes, and only once it is known to be
 * loaded, so OTG still runs (on a server, or in a dev workspace) without it.
 */
@SideOnly(Side.CLIENT)
public final class EmbeddiumCompat
{
	private static Boolean loaded;

	private EmbeddiumCompat() { }

	private static boolean isLoaded()
	{
		if (loaded == null)
		{
			loaded = Loader.isModLoaded("embeddiumlegacy");
		}
		return loaded;
	}

	/**
	 * The cloud height chosen in Embeddium's video settings, or -1 if it is
	 * left at "use the dimension's". Embeddium applies it by changing what
	 * WorldProvider.getCloudHeight returns, which OTG's world provider
	 * overrides, so OTG has to ask for it.
	 */
	public static int getConfiguredCloudHeight()
	{
		if (!isLoaded())
		{
			return -1;
		}
		try
		{
			return Holder.cloudHeight();
		}
		catch (LinkageError e)
		{
			// Another version of Embeddium without this setting.
			loaded = Boolean.FALSE;
			return -1;
		}
	}

	/**
	 * Whether the fog being set up is Embeddium's to decide, so OTG's biome fog
	 * must not change it: fog turned off in its settings for this dimension
	 * (working out the biome fog would be wasted), its cloud pass (which pushes
	 * fog back so far clouds show), a shader mod's shadow pass, and fog that
	 * tells the player something (underwater, in lava, blind).
	 */
	public static boolean leavesFogAlone()
	{
		if (!isLoaded())
		{
			return false;
		}
		try
		{
			return Holder.leavesFogAlone();
		}
		catch (LinkageError e)
		{
			loaded = Boolean.FALSE;
			return false;
		}
	}

	/** The fog end just set up, which Embeddium's fog distance setting may have changed, or the fallback. */
	public static float getFogEnd(float fallback)
	{
		if (!isLoaded())
		{
			return fallback;
		}
		try
		{
			float end = Holder.fogEnd();
			return end > 0 ? end : fallback;
		}
		catch (LinkageError e)
		{
			loaded = Boolean.FALSE;
			return fallback;
		}
	}

	/** Fog start as a share of fog end just set up (Embeddium's fog start setting changes it), or the fallback. */
	public static float getFogStartRatio(float fallback)
	{
		if (!isLoaded())
		{
			return fallback;
		}
		try
		{
			float end = Holder.fogEnd();
			return end > 0 ? MathHelper.clamp(Holder.fogStart() / end, 0.0f, 1.0f) : fallback;
		}
		catch (LinkageError e)
		{
			loaded = Boolean.FALSE;
			return fallback;
		}
	}

	/** Loaded only when Embeddium is. */
	private static final class Holder
	{
		static int cloudHeight()
		{
			int height = ExtraClientMod.options().renderSettings.cloudHeight;
			return height == ExtraGameOptions.RenderSettings.USE_WORLD_CLOUD_HEIGHT || height < 0 ? -1 : height;
		}

		static boolean leavesFogAlone()
		{
			return CloudPassState.inCloudPass || ShaderPassCompat.isShadowPass() || FogState.isGameplayFog() || !DimensionFog.current().enabled();
		}

		// What Embeddium's terrain shader reads: GlStateManager's fog state.
		static float fogEnd()
		{
			return GLStateManagerFogService.INSTANCE.getFogEnd();
		}

		static float fogStart()
		{
			return GLStateManagerFogService.INSTANCE.getFogStart();
		}
	}
}
