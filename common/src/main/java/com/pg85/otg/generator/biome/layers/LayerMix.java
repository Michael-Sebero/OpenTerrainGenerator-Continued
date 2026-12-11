package com.pg85.otg.generator.biome.layers;

import com.pg85.otg.OTG;
import com.pg85.otg.common.LocalBiome;
import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.generator.biome.ArraysCache;
import com.pg85.otg.generator.biome.climate.OceanTemperatures;
import com.pg85.otg.logging.LogMarker;
import com.pg85.otg.network.ConfigProvider;

/**
 * Turns the samples of the layers above into biome ids, the way OTG 1.16 and
 * later do it (their FinalizeLayer): the land, ice and other data bits are
 * dropped, and where the river bits are set the biome's RiverBiome is used.
 * <p>
 * Rivers are biomes and nothing else: the river biome's own terrain settings
 * (BiomeHeight, BiomeVolatility, CustomHeightControl and so on) shape the
 * river bed. This layer reads the river bits from its own samples, which is
 * where they are when RandomRivers is false and rivers follow biome borders;
 * {@link LayerMixWithRiver} reads them from a separate river layer.
 */
public class LayerMix extends Layer
{
    /** The river biome of each biome id, or -1 where that biome has no rivers. */
    final int[] riverBiomes;
    final boolean riversEnabled;
    private final boolean frozenOcean;
    private final int defaultFrozenOceanId;

    /** Ocean biomes by temperature, or null for the classic ocean and frozen ocean. */
    OceanTemperatures oceanTemperatures;

    LayerMix(long seed, Layer childLayer, ConfigProvider configs, LocalWorld world, int defaultOceanId, int defaultFrozenOceanId)
    {
        super(seed, defaultOceanId);
        this.child = childLayer;
        this.defaultFrozenOceanId = defaultFrozenOceanId;
        this.riversEnabled = configs.getWorldConfig().riversEnabled;
        this.frozenOcean = configs.getWorldConfig().frozenOcean;
        this.riverBiomes = new int[world.getMaxBiomesCount()];

        for (int id = 0; id < this.riverBiomes.length; id++)
        {
            this.riverBiomes[id] = -1;
            LocalBiome biome = configs.getBiomeByOTGIdOrNull(id);
            if (biome == null || biome.getBiomeConfig().riverBiome.isEmpty())
            {
                continue;
            }
            LocalBiome riverBiome = world.getBiomeByNameOrNull(biome.getBiomeConfig().riverBiome);
            if (riverBiome != null)
            {
                this.riverBiomes[id] = riverBiome.getIds().getOTGBiomeId();
            } else {
                OTG.log(LogMarker.WARN, "RiverBiome \"" + biome.getBiomeConfig().riverBiome + "\" of biome \"" + biome.getName() + "\" could not be found, so that biome gets no rivers.");
            }
        }
    }

    @Override
    public int[] getInts(LocalWorld world, ArraysCache cache, int x, int z, int xSize, int zSize)
    {
        int[] childInts = this.child.getInts(world, cache, x, z, xSize, zSize);
        int[] thisInts = cache.getArray(xSize * zSize);

        for (int zi = 0; zi < zSize; zi++)
        {
            for (int xi = 0; xi < xSize; xi++)
            {
                int index = xi + zi * xSize;
                int sample = childInts[index];
                thisInts[index] = withRiver(biomeId(sample, x + xi, z + zi), sample);
            }
        }
        return thisInts;
    }

    /** The river biome of the biome when the river bits of the sample are set, else the biome. */
    final int withRiver(int biomeId, int riverSample)
    {
        if (this.riversEnabled && (riverSample & RiverBits) != 0)
        {
            int riverBiomeId = this.riverBiomes[biomeId];
            if (riverBiomeId >= 0)
            {
                return riverBiomeId;
            }
        }
        return biomeId;
    }

    /**
     * The biome id of a sample without its data bits: the land biome, or an
     * ocean for water.
     *
     * @param cellX X of the cell in this layer (one cell is 4x4 blocks)
     * @param cellZ Z of the cell in this layer
     */
    final int biomeId(int sample, int cellX, int cellZ)
    {
        if ((sample & LandBit) != 0)
        {
            // TODO: When does land without a biome happen? Shouldn't there always be a land biome?
            return (sample & BiomeBitsAreSetBit) != 0 ? sample & BiomeBits : this.defaultOceanId;
        }
        if (this.oceanTemperatures != null)
        {
            return this.oceanTemperatures.getOceanBiome(cellX * 4 + 2, cellZ * 4 + 2, (sample & IceBit) != 0);
        }
        return this.frozenOcean && (sample & IceBit) != 0 ? this.defaultFrozenOceanId : this.defaultOceanId;
    }
}
