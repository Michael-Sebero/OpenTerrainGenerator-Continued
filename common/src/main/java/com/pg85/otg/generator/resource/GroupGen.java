package com.pg85.otg.generator.resource;

import java.util.List;
import java.util.Random;

import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.configuration.biome.BiomeConfig;
import com.pg85.otg.exception.InvalidConfigException;
import com.pg85.otg.util.ChunkCoordinate;
import com.pg85.otg.util.helpers.RandomHelper;

/**
 * Group(Plant,VerticalMode,Environment,Frequency,Rarity,MinAltitude,MaxAltitude,
 *       HorizontalSpread,VerticalSpread,GroupSize,Variance,BlockSource[,BlockSource2,...])
 * <p>
 * Places clusters of plants: Frequency groups per chunk, each of GroupSize
 * plants (plus or minus Variance) spread up to HorizontalSpread blocks
 * sideways and VerticalSpread blocks up and down. Ported from OTG 1.16+.
 */
public class GroupGen extends VegetationGen
{
    private final int horizontalSpread;
    private final int verticalSpread;
    private final int groupSize;
    private final int variance;

    public GroupGen(BiomeConfig biomeConfig, List<String> args) throws InvalidConfigException
    {
        super(biomeConfig, args, 11);
        this.horizontalSpread = readInt(args.get(7), 1, 15);
        this.verticalSpread = readInt(args.get(8), 1, 100);
        this.groupSize = readInt(args.get(9), 1, 100);
        this.variance = readInt(args.get(10), 0, 100);
    }

    @Override
    public void spawn(LocalWorld world, Random random, boolean villageInChunk, int originX, int originZ, ChunkCoordinate chunkBeingPopulated)
    {
        int originY = startY(world, random, originX, originZ, chunkBeingPopulated);
        int size = Math.max(1, RandomHelper.numberInRange(random, this.groupSize - this.variance, this.groupSize + this.variance));
        for (int i = 0; i < size; i++)
        {
            int x = originX + random.nextInt(this.horizontalSpread) - random.nextInt(this.horizontalSpread);
            int z = originZ + random.nextInt(this.horizontalSpread) - random.nextInt(this.horizontalSpread);
            int y = originY + random.nextInt(this.verticalSpread) - random.nextInt(this.verticalSpread);
            if (this.verticalMode == VerticalMode.Surface)
            {
                // Follow the terrain, so groups on slopes don't float or end up buried.
                y = world.getHighestBlockYAt(x, z, true, false, true, true, true, chunkBeingPopulated);
            }
            spawnPlant(world, x, y, z, chunkBeingPopulated);
        }
    }

    @Override
    public String toString()
    {
        return "Group(" + commonArgs() + "," + this.horizontalSpread + "," + this.verticalSpread + ","
            + this.groupSize + "," + this.variance + makeMaterials(this.sourceBlocks) + ")";
    }

    @Override
    public boolean equals(Object other)
    {
        if (!super.equals(other))
        {
            return false;
        }
        GroupGen compare = (GroupGen) other;
        return this.horizontalSpread == compare.horizontalSpread && this.verticalSpread == compare.verticalSpread
            && this.groupSize == compare.groupSize && this.variance == compare.variance;
    }

    @Override
    public int hashCode()
    {
        int hash = super.hashCode();
        hash = 31 * hash + this.horizontalSpread;
        hash = 31 * hash + this.verticalSpread;
        hash = 31 * hash + this.groupSize;
        hash = 31 * hash + this.variance;
        return hash;
    }
}
