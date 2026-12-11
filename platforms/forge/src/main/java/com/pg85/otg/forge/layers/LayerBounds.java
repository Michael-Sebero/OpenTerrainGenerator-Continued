package com.pg85.otg.forge.layers;

import net.minecraft.util.math.BlockPos;

/**
 * Where a layer's source blocks are, and where they end up in the real world.
 * Source y {@code sourceMinY..sourceMaxY} maps to real y
 * {@code sourceMinY + offset..sourceMaxY + offset}. The offset is a multiple
 * of 16, so whole chunk sections line up.
 */
public final class LayerBounds
{
	public final int sourceMinY;
	public final int sourceMaxY;
	public final int offset;

	public LayerBounds(int realMinY, int realMaxY, int sourceMinY)
	{
		this.sourceMinY = sourceMinY;
		this.offset = realMinY - sourceMinY;
		this.sourceMaxY = realMaxY - this.offset;
	}

	public boolean containsSource(int sourceY)
	{
		return sourceY >= this.sourceMinY && sourceY <= this.sourceMaxY;
	}

	public boolean containsReal(int realY)
	{
		return containsSource(realY - this.offset);
	}

	public int toReal(int sourceY)
	{
		return sourceY + this.offset;
	}

	public BlockPos toReal(BlockPos sourcePos)
	{
		return this.offset == 0 ? sourcePos : new BlockPos(sourcePos.getX(), sourcePos.getY() + this.offset, sourcePos.getZ());
	}

	public BlockPos toSource(BlockPos realPos)
	{
		return this.offset == 0 ? realPos : new BlockPos(realPos.getX(), realPos.getY() - this.offset, realPos.getZ());
	}

	/** Height the source world thinks it has: at least the vanilla 256, more if the source range goes above that. */
	public int getSourceWorldHeight()
	{
		return Math.max(256, this.sourceMaxY + 1);
	}
}
