package com.pg85.otg.forge.generator;

import com.pg85.otg.common.LocalMaterialData;
import com.pg85.otg.configuration.standard.PluginStandardValues;
import com.pg85.otg.forge.materials.ForgeMaterialData;
import com.pg85.otg.generator.ChunkBuffer;
import com.pg85.otg.util.ChunkCoordinate;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkPrimer;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/**
 * Implementation of {@link ChunkBuffer}. This implementation supports block
 * data, as well as extended ids. It uses a {@code Block[]} array to store
 * blocks internally, just like Minecraft does for chunk generation.
 *
 * Blocks below y=256 go into a vanilla {@link ChunkPrimer}. With Extended Build
 * Height the world can be taller than that; blocks from y=256 up to the world's
 * build height are kept in a separate array, only allocated once a non-air block
 * is placed there, and are copied into the chunk's extra sections by
 * {@link #toChunk(World)}.
 */
public class ForgeChunkBuffer extends ChunkBuffer
{
	private static final int VANILLA_HEIGHT = PluginStandardValues.VANILLA_WORLD_HEIGHT;
	private static final IBlockState AIR = Blocks.AIR.getDefaultState();

    private final ChunkCoordinate chunkCoord;
    private final ChunkPrimer chunkPrimer;
    private final int worldHeight;
    // Blocks at VANILLA_HEIGHT <= y < worldHeight, indexed by (y - VANILLA_HEIGHT) << 8 | x << 4 | z.
    private IBlockState[] upperBlocks;

    ForgeChunkBuffer(ChunkCoordinate chunkCoord, int worldHeight)
    {
        this.chunkCoord = chunkCoord;
        this.chunkPrimer = new ChunkPrimer();
        this.worldHeight = worldHeight;
    }

    public ChunkPrimer getChunkPrimer()
    {
    	return chunkPrimer;
    }

    public ChunkCoordinate getChunkCoordinate()
    {
        return this.chunkCoord;
    }

    public void setBlock(int blockX, int blockY, int blockZ, LocalMaterialData material)
    {
        IBlockState state = ((ForgeMaterialData) material).internalBlock();
    	if(blockY < VANILLA_HEIGHT)
    	{
    		this.chunkPrimer.setBlockState(blockX, blockY, blockZ, state);
    		return;
    	}
    	if(blockY >= this.worldHeight)
    	{
    		// Terrain above the world's build height (WorldHeightCapBits higher than the world allows) is cut off.
    		return;
    	}
    	if(this.upperBlocks == null)
    	{
    		if(state == null || state == AIR)
    		{
    			return;
    		}
    		this.upperBlocks = new IBlockState[(this.worldHeight - VANILLA_HEIGHT) << 8];
    	}
    	this.upperBlocks[upperIndex(blockX, blockY, blockZ)] = state;
    }

    public LocalMaterialData getBlock(int blockX, int blockY, int blockZ)
    {
    	IBlockState blockState;
    	if(blockY < VANILLA_HEIGHT)
    	{
    		blockState = this.chunkPrimer.getBlockState(blockX, blockY, blockZ);
    	}
    	else if(this.upperBlocks == null || blockY >= this.worldHeight)
    	{
    		blockState = AIR;
    	} else {
    		blockState = this.upperBlocks[upperIndex(blockX, blockY, blockZ)];
    		if(blockState == null)
    		{
    			blockState = AIR;
    		}
    	}
        return ForgeMaterialData.ofMinecraftBlockState(blockState);
    }

    private static int upperIndex(int blockX, int blockY, int blockZ)
    {
    	return (blockY - VANILLA_HEIGHT) << 8 | blockX << 4 | blockZ;
    }

    /**
     * Creates a Minecraft chunk of the data of this chunk buffer.
     *
     * @param world
     *            The world the chunk will be in.
     * @return The chunk.
     */
    Chunk toChunk(World world)
    {
        Chunk chunk = new Chunk(world, this.chunkPrimer, this.chunkCoord.getChunkX(), this.chunkCoord.getChunkZ());
        if(this.upperBlocks != null)
        {
        	// The constructor computed the height map from the primer alone. Callers that keep the chunk run
        	// generateSkylightMap(), which recomputes it with these blocks included.
        	copyUpperBlocks(world, chunk);
        }
        return chunk;
    }

    private void copyUpperBlocks(World world, Chunk chunk)
    {
    	ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
    	boolean hasSkyLight = world.provider.hasSkyLight();
    	IBlockState state;
    	int sectionY;
    	ExtendedBlockStorage section;
    	for(int y = VANILLA_HEIGHT; y < this.worldHeight; y++)
    	{
    		sectionY = y >> 4;
    		if(sectionY >= sections.length)
    		{
    			break;
    		}
    		for(int x = 0; x < 16; x++)
    		{
    			for(int z = 0; z < 16; z++)
    			{
    				state = this.upperBlocks[upperIndex(x, y, z)];
    				if(state == null || state == AIR)
    				{
    					continue;
    				}
    				section = sections[sectionY];
    				if(section == Chunk.NULL_BLOCK_STORAGE)
    				{
    					section = new ExtendedBlockStorage(sectionY << 4, hasSkyLight);
    					sections[sectionY] = section;
    				}
    				section.set(x, y & 15, z, state);
    			}
    		}
    	}
    }
}
