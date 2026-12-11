package com.pg85.otg.generator.biome.layers;

import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.generator.biome.ArraysCache;
import com.pg85.otg.generator.biome.climate.ClimateBiomeSelector;
import com.pg85.otg.generator.biome.climate.ClimateMap;

/**
 * Places land biomes by climate (BiomeMode: Climate and ClimateContinents),
 * in place of the biome group and biome layers of the Normal mode. Runs once
 * per generation depth; a spot gets a biome in the layer matching that
 * biome's BiomeSize, so biome sizes work as in the Normal mode.
 */
public class LayerClimateBiome extends Layer
{
    private final ClimateBiomeSelector selector;
    private final ClimateMap climate;
    private final boolean continents;
    private final int depth;
    private final boolean last;
    private final int blocksPerCell;
    private final double freezeTemperature;

    /**
     * @param blocksPerCell How many blocks one cell of this layer covers, to find a cell's position in the world.
     */
    LayerClimateBiome(long seed, int defaultOceanId, Layer childLayer, ClimateBiomeSelector selector, ClimateMap climate,
            boolean continents, int depth, boolean last, int blocksPerCell, double freezeTemperature)
    {
        super(seed, defaultOceanId);
        this.child = childLayer;
        this.selector = selector;
        this.climate = climate;
        this.continents = continents;
        this.depth = depth;
        this.last = last;
        this.blocksPerCell = blocksPerCell;
        this.freezeTemperature = freezeTemperature;
    }

    @Override
    public int[] getInts(LocalWorld world, ArraysCache cache, int x, int z, int xSize, int zSize)
    {
        int[] childInts = this.child.getInts(world, cache, x, z, xSize, zSize);
        int[] thisInts = cache.getArray(xSize * zSize);
        double[] climateAt = new double[2];

        for (int zi = 0; zi < zSize; zi++)
        {
            for (int xi = 0; xi < xSize; xi++)
            {
                int currentPiece = childInts[xi + zi * xSize];
                if (
                    (currentPiece & LandBit) != 0 &&
                    ((currentPiece & BiomeBitsAreSetBit) == 0 || (currentPiece & BiomeBits) == this.defaultOceanId)
                )
                {
                    initChunkSeed(x + xi, z + zi);
                    double blockX = (x + xi + 0.5) * this.blocksPerCell;
                    double blockZ = (z + zi + 0.5) * this.blocksPerCell;
                    if (this.continents)
                    {
                        this.climate.getContinentClimate(blockX, blockZ, climateAt);
                    } else {
                        this.climate.getClimate(blockX, blockZ, climateAt);
                    }
                    int index = this.selector.choose(climateAt[0], climateAt[1], this.depth, this.last, this::nextInt);
                    if (index >= 0)
                    {
                        ClimateBiomeSelector.Entry entry = this.selector.getEntry(index);
                        currentPiece = (currentPiece & ~(BiomeBits | IceBit))
                            | entry.id
                            | (entry.temperature <= this.freezeTemperature ? IceBit : 0)
                            | BiomeBitsAreSetBit;
                    }
                }
                thisInts[xi + zi * xSize] = currentPiece;
            }
        }
        return thisInts;
    }
}
