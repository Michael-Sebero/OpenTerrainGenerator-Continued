package com.pg85.otg.forge.asm;

import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Called from code that OTG-Core patches into client classes. */
@SideOnly(Side.CLIENT)
public final class OTGClientHooks
{
	private static final int FALLBACK_REFRESH_RATE = 60;
	private static final long REFRESH_RATE_CHECK_INTERVAL = 2000;

	private static int refreshRate = FALLBACK_REFRESH_RATE;
	private static long refreshRateCheckedAt = -REFRESH_RATE_CHECK_INTERVAL;

	private OTGClientHooks() { }

	/**
	 * The frame rate limit, from Minecraft.getLimitFramerate. Outside a world
	 * vanilla draws menus at 30 frames a second, which looks choppy on a fast
	 * monitor; OTG's menus are drawn at the monitor's refresh rate instead, or
	 * at the player's own Max Framerate if that is lower.
	 */
	public static int getLimitFramerate(int vanillaLimit)
	{
		Minecraft mc = Minecraft.getMinecraft();
		if (mc == null || mc.world != null || mc.currentScreen == null || !mc.currentScreen.getClass().getName().startsWith("com.pg85.otg."))
		{
			return vanillaLimit;
		}
		int limit = refreshRate();
		int playerLimit = mc.gameSettings.limitFramerate;
		if (playerLimit < GameSettings.Options.FRAMERATE_LIMIT.getValueMax())
		{
			limit = Math.min(limit, playerLimit);
		}
		return Math.max(vanillaLimit, limit);
	}

	/** The monitor's refresh rate, checked every few seconds in case the display changes. */
	private static int refreshRate()
	{
		long now = System.currentTimeMillis();
		if (now - refreshRateCheckedAt >= REFRESH_RATE_CHECK_INTERVAL)
		{
			refreshRateCheckedAt = now;
			try
			{
				DisplayMode mode = Display.getDesktopDisplayMode();
				int frequency = mode != null ? mode.getFrequency() : 0;
				refreshRate = frequency > 0 ? frequency : FALLBACK_REFRESH_RATE;
			}
			catch (Throwable e)
			{
				refreshRate = FALLBACK_REFRESH_RATE;
			}
		}
		return refreshRate;
	}
}
