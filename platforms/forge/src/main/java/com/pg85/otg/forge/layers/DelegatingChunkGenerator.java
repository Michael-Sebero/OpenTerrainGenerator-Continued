package com.pg85.otg.forge.layers;

import java.util.Collections;
import java.util.List;

import net.minecraft.entity.EnumCreatureType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome.SpawnListEntry;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.IChunkGenerator;

/**
 * A chunk generator that is set after its world has been made. A layer's
 * world needs a chunk provider while it is being constructed, but an OTG
 * preset's generator can only be made once that world exists.
 * Without a target it generates empty chunks.
 */
final class DelegatingChunkGenerator implements IChunkGenerator
{
	private final World world;
	private IChunkGenerator target;

	DelegatingChunkGenerator(World world)
	{
		this.world = world;
	}

	void setTarget(IChunkGenerator target)
	{
		this.target = target;
	}

	IChunkGenerator getTarget()
	{
		return this.target;
	}

	@Override
	public Chunk generateChunk(int x, int z)
	{
		return this.target != null ? this.target.generateChunk(x, z) : new Chunk(this.world, x, z);
	}

	@Override
	public void populate(int x, int z)
	{
		if (this.target != null)
		{
			this.target.populate(x, z);
		}
	}

	@Override
	public boolean generateStructures(Chunk chunkIn, int x, int z)
	{
		return this.target != null && this.target.generateStructures(chunkIn, x, z);
	}

	@Override
	public List<SpawnListEntry> getPossibleCreatures(EnumCreatureType creatureType, BlockPos pos)
	{
		return this.target != null ? this.target.getPossibleCreatures(creatureType, pos) : Collections.<SpawnListEntry>emptyList();
	}

	@Override
	public BlockPos getNearestStructurePos(World worldIn, String structureName, BlockPos position, boolean findUnexplored)
	{
		return this.target != null ? this.target.getNearestStructurePos(worldIn, structureName, position, findUnexplored) : null;
	}

	@Override
	public void recreateStructures(Chunk chunkIn, int x, int z)
	{
		if (this.target != null)
		{
			this.target.recreateStructures(chunkIn, x, z);
		}
	}

	@Override
	public boolean isInsideStructure(World worldIn, String structureName, BlockPos pos)
	{
		return this.target != null && this.target.isInsideStructure(worldIn, structureName, pos);
	}
}
