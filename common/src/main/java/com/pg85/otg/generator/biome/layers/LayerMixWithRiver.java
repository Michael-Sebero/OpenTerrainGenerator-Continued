package com.pg85.otg.generator.biome.layers;

import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.generator.biome.ArraysCache;
import com.pg85.otg.network.ConfigProvider;

/**
 * {@link LayerMix} for RandomRivers: true, like OTG 1.16 and later's
 * FinalizeWithRiverLayer. The rivers come from a separate river layer, so
 * they don't follow the biome borders.
 */
public class LayerMixWithRiver extends LayerMix
{
    private final Layer riverLayer;

    LayerMixWithRiver(long seed, Layer childLayer, Layer riverLayer, ConfigProvider configs, LocalWorld world, int defaultOceanId, int defaultFrozenOceanId)
    {
        super(seed, childLayer, configs, world, defaultOceanId, defaultFrozenOceanId);
        this.riverLayer = riverLayer;
    }

    @Override
    public void initWorldGenSeed(long worldSeed)
    {
        super.initWorldGenSeed(worldSeed);
        this.riverLayer.initWorldGenSeed(worldSeed + 31337);
    }

    @Override
    public int[] getInts(LocalWorld world, ArraysCache cache, int x, int z, int xSize, int zSize)
    {
        int[] childInts = this.child.getInts(world, cache, x, z, xSize, zSize);
        int[] riverInts = this.riversEnabled ? this.riverLayer.getInts(world, cache, x, z, xSize, zSize) : null;
        int[] thisInts = cache.getArray(xSize * zSize);

        for (int zi = 0; zi < zSize; zi++)
        {
            for (int xi = 0; xi < xSize; xi++)
            {
                int index = xi + zi * xSize;
                int biomeId = biomeId(childInts[index], x + xi, z + zi);
                thisInts[index] = riverInts == null ? biomeId : withRiver(biomeId, riverInts[index]);
            }
        }
        return thisInts;
    }
}
