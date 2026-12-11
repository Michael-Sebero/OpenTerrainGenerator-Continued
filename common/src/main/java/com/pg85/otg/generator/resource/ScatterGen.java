package com.pg85.otg.generator.resource;

import java.util.List;
import java.util.Random;

import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.configuration.biome.BiomeConfig;
import com.pg85.otg.exception.InvalidConfigException;
import com.pg85.otg.util.ChunkCoordinate;

/**
 * Scatter(Plant,VerticalMode,Environment,Frequency,Rarity,MinAltitude,MaxAltitude,BlockSource[,BlockSource2,...])
 * <p>
 * Places single plants spread over the chunk. Ported from OTG 1.16+.
 */
public class ScatterGen extends VegetationGen
{
    public ScatterGen(BiomeConfig biomeConfig, List<String> args) throws InvalidConfigException
    {
        super(biomeConfig, args, 7);
    }

    @Override
    public void spawn(LocalWorld world, Random random, boolean villageInChunk, int x, int z, ChunkCoordinate chunkBeingPopulated)
    {
        spawnPlant(world, x, startY(world, random, x, z, chunkBeingPopulated), z, chunkBeingPopulated);
    }

    @Override
    public String toString()
    {
        return "Scatter(" + commonArgs() + makeMaterials(this.sourceBlocks) + ")";
    }
}
