package com.pg85.otg.forge.layers;

import java.util.List;

import com.google.common.base.Predicate;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/**
 * A layer world's view of a real chunk. Reads and writes are moved by the
 * layer's offset; above and below the layer the chunk looks empty. The section
 * array returned by {@link #getBlockStorageArray()} holds the real chunk's own
 * sections (the offset is a multiple of 16), so code that works on sections
 * directly also ends up in the right place.
 */
public class LayerProxyChunk extends Chunk
{
	private static final IBlockState AIR = Blocks.AIR.getDefaultState();

	final Chunk real;
	private final LayerProxyWorld proxy;
	private final LayerBounds bounds;
	private final int sectionOffset;

	LayerProxyChunk(LayerProxyWorld proxy, Chunk real)
	{
		super(proxy, real.x, real.z);
		this.proxy = proxy;
		this.real = real;
		this.bounds = proxy.bounds;
		this.sectionOffset = proxy.bounds.offset >> 4;
	}

	public Chunk getRealChunk()
	{
		return this.real;
	}

	private boolean inLayer(int y)
	{
		return this.bounds.containsSource(y);
	}

	// Blocks

	@Override
	public IBlockState getBlockState(BlockPos pos)
	{
		return getBlockState(pos.getX(), pos.getY(), pos.getZ());
	}

	@Override
	public IBlockState getBlockState(int x, int y, int z)
	{
		return inLayer(y) ? this.real.getBlockState(x, y + this.bounds.offset, z) : AIR;
	}

	@Override
	public IBlockState setBlockState(BlockPos pos, IBlockState state)
	{
		if (!inLayer(pos.getY()))
		{
			return null;
		}
		// Generators turn off block physics through captureBlockSnapshots on the world they write to.
		World realWorld = this.real.getWorld();
		boolean oldCapture = realWorld.captureBlockSnapshots;
		realWorld.captureBlockSnapshots = this.proxy.captureBlockSnapshots;
		try
		{
			return this.real.setBlockState(this.bounds.toReal(pos), state);
		} finally {
			realWorld.captureBlockSnapshots = oldCapture;
		}
	}

	@Override
	public ExtendedBlockStorage[] getBlockStorageArray()
	{
		// Refreshed on every call: the real chunk makes new sections as blocks are placed in empty ones.
		ExtendedBlockStorage[] view = super.getBlockStorageArray();
		ExtendedBlockStorage[] realSections = this.real.getBlockStorageArray();
		int minSection = this.bounds.sourceMinY >> 4;
		int maxSection = this.bounds.sourceMaxY >> 4;
		for (int i = 0; i < view.length; i++)
		{
			int realIndex = i + this.sectionOffset;
			view[i] = i >= minSection && i <= maxSection && realIndex >= 0 && realIndex < realSections.length ? realSections[realIndex] : NULL_BLOCK_STORAGE;
		}
		return view;
	}

	@Override
	public int getTopFilledSegment()
	{
		ExtendedBlockStorage[] realSections = this.real.getBlockStorageArray();
		for (int section = this.bounds.sourceMaxY >> 4; section >= this.bounds.sourceMinY >> 4; section--)
		{
			int realIndex = section + this.sectionOffset;
			if (realIndex >= 0 && realIndex < realSections.length && realSections[realIndex] != NULL_BLOCK_STORAGE && !realSections[realIndex].isEmpty())
			{
				return section << 4;
			}
		}
		return 0;
	}

	@Override
	public boolean isEmptyBetween(int startY, int endY)
	{
		int start = Math.max(startY, this.bounds.sourceMinY);
		int end = Math.min(endY, this.bounds.sourceMaxY);
		return start > end || this.real.isEmptyBetween(start + this.bounds.offset, end + this.bounds.offset);
	}

	@Override
	public boolean isEmpty()
	{
		return isEmptyBetween(this.bounds.sourceMinY, this.bounds.sourceMaxY);
	}

	// Heights, all within the layer

	@Override
	public int getHeightValue(int x, int z)
	{
		x &= 15;
		z &= 15;
		int realTop = this.bounds.toReal(this.bounds.sourceMaxY);
		int realBottom = this.bounds.toReal(this.bounds.sourceMinY);
		// The real height map covers the whole column; it can only be used if nothing of a higher layer is above.
		int realHeight = this.real.getHeightValue(x, z);
		int start = Math.min(realHeight - 1, realTop);
		for (int y = start; y >= realBottom; y--)
		{
			if (this.real.getBlockState(x, y, z).getLightOpacity() > 0)
			{
				return y + 1 - this.bounds.offset;
			}
		}
		return this.bounds.sourceMinY;
	}

	@Override
	public int getHeight(BlockPos pos)
	{
		return getHeightValue(pos.getX(), pos.getZ());
	}

	@Override
	public int getLowestHeight()
	{
		return this.bounds.sourceMinY;
	}

	@Override
	public BlockPos getPrecipitationHeight(BlockPos pos)
	{
		int x = pos.getX() & 15;
		int z = pos.getZ() & 15;
		for (int y = this.bounds.sourceMaxY; y >= this.bounds.sourceMinY; y--)
		{
			IBlockState state = getBlockState(x, y, z);
			if (state.getMaterial().blocksMovement() || state.getMaterial().isLiquid())
			{
				return new BlockPos(pos.getX(), y + 1, pos.getZ());
			}
		}
		return new BlockPos(pos.getX(), this.bounds.sourceMinY, pos.getZ());
	}

	@Override
	public boolean canSeeSky(BlockPos pos)
	{
		return pos.getY() >= getHeightValue(pos.getX(), pos.getZ());
	}

	// Light

	@Override
	public int getLightFor(EnumSkyBlock type, BlockPos pos)
	{
		if (inLayer(pos.getY()))
		{
			return this.real.getLightFor(type, this.bounds.toReal(pos));
		}
		return type == EnumSkyBlock.SKY && this.proxy.provider.hasSkyLight() ? 15 : 0;
	}

	@Override
	public void setLightFor(EnumSkyBlock type, BlockPos pos, int value)
	{
		if (inLayer(pos.getY()))
		{
			this.real.setLightFor(type, this.bounds.toReal(pos), value);
		}
	}

	@Override
	public int getLightSubtracted(BlockPos pos, int amount)
	{
		if (inLayer(pos.getY()))
		{
			return this.real.getLightSubtracted(this.bounds.toReal(pos), amount);
		}
		return this.proxy.provider.hasSkyLight() ? Math.max(0, 15 - amount) : 0;
	}

	// Tile entities and entities

	@Override
	public TileEntity getTileEntity(BlockPos pos, Chunk.EnumCreateEntityType creationMode)
	{
		return inLayer(pos.getY()) ? this.real.getTileEntity(this.bounds.toReal(pos), creationMode) : null;
	}

	@Override
	public void addTileEntity(TileEntity tileEntityIn)
	{
		BlockPos pos = tileEntityIn.getPos();
		if (inLayer(pos.getY()))
		{
			tileEntityIn.setPos(this.bounds.toReal(pos));
			this.real.addTileEntity(tileEntityIn);
		}
	}

	@Override
	public void addTileEntity(BlockPos pos, TileEntity tileEntityIn)
	{
		if (inLayer(pos.getY()))
		{
			this.real.addTileEntity(this.bounds.toReal(pos), tileEntityIn);
		}
	}

	@Override
	public void removeTileEntity(BlockPos pos)
	{
		if (inLayer(pos.getY()))
		{
			this.real.removeTileEntity(this.bounds.toReal(pos));
		}
	}

	@Override
	public void addEntity(Entity entityIn)
	{
		this.proxy.spawnEntity(entityIn);
	}

	@Override
	public void getEntitiesWithinAABBForEntity(Entity entityIn, AxisAlignedBB aabb, List<Entity> listToFill, Predicate<? super Entity> filter)
	{
		this.real.getEntitiesWithinAABBForEntity(entityIn, aabb.offset(0, this.bounds.offset, 0), listToFill, filter);
	}

	@Override
	public <T extends Entity> void getEntitiesOfTypeWithinAABB(Class<? extends T> entityClass, AxisAlignedBB aabb, List<T> listToFill,
		Predicate<? super T> filter)
	{
		this.real.getEntitiesOfTypeWithinAABB(entityClass, aabb.offset(0, this.bounds.offset, 0), listToFill, filter);
	}

	// State of the real chunk

	@Override
	public boolean isPopulated()
	{
		return this.real.isPopulated();
	}

	@Override
	public boolean isTerrainPopulated()
	{
		return this.real.isTerrainPopulated();
	}

	@Override
	public boolean isLoaded()
	{
		return this.real.isLoaded();
	}

	@Override
	public void markDirty()
	{
		this.real.markDirty();
	}

	@Override
	public boolean needsSaving(boolean force)
	{
		return false;
	}

	// The real chunk does its own height maps, lighting and loading.

	@Override
	protected void generateHeightMap() { }

	@Override
	public void generateSkylightMap() { }

	@Override
	public void checkLight() { }

	@Override
	public void onLoad() { }

	@Override
	public void onUnload() { }
}
