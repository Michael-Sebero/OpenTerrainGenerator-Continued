package com.pg85.otg.forge.layers;

import net.minecraft.world.World;

/**
 * Gravity of the dimension layer an entity is in. OTG preset layers have the
 * gravity of their preset; other layers use the world's.
 */
public final class LayerGravity
{
	private LayerGravity() { }

	/** The gravity factor at the given height, or -1 for the world's own. */
	public static double getGravityFactor(World world, double y)
	{
		LayerLayout layout = LayerManager.getLayout(world);
		if (layout == null)
		{
			return -1;
		}
		LayerLayout.Entry entry = layout.getNearestLayer(y);
		return entry != null && entry.hasPresetSettings ? entry.gravityFactor : -1;
	}
}
