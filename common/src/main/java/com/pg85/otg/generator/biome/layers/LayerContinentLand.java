package com.pg85.otg.generator.biome.layers;

import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.generator.biome.ArraysCache;
import com.pg85.otg.generator.biome.climate.ClimateMap;

/**
 * Marks land and ocean from the continent layout of the {@link ClimateMap}
 * (BiomeMode: ClimateContinents), in place of LayerLand and LayerLandRandom.
 * <p>
 * It runs at every generation depth, so the coastline gets sharper as the
 * layers zoom in, and it is never more than one cell off the continent's
 * true shape. Isle biomes placed in the ocean keep their land, unless they
 * come too close to a continent's coast; then they are removed, so isles
 * never touch the mainland.
 */
public class LayerContinentLand extends Layer
{
    private final ClimateMap climate;
    private final int blocksPerCell;

    LayerContinentLand(long seed, int defaultOceanId, Layer childLayer, ClimateMap climate, int blocksPerCell)
    {
        super(seed, defaultOceanId);
        this.child = childLayer;
        this.climate = climate;
        this.blocksPerCell = blocksPerCell;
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
                int currentPiece = childInts[xi + zi * xSize];
                double blockX = (x + xi + 0.5) * this.blocksPerCell;
                double blockZ = (z + zi + 0.5) * this.blocksPerCell;
                if ((currentPiece & IslandBit) != 0)
                {
                    // An isle. Inland (an isle inside a biome) or far out at sea it stays.
                    if (this.climate.isContinentLand(blockX, blockZ))
                    {
                        if (!this.climate.isInland(blockX, blockZ))
                        {
                            // The refined coastline reached the isle: it becomes part of the continent.
                            currentPiece = (currentPiece & ~(IslandBit | OceanIsleBit | BiomeBits | BiomeBitsAreSetBit)) | LandBit;
                        }
                    }
                    else if (!this.climate.isIsleAllowed(blockX, blockZ))
                    {
                        // Too close to a coast: ocean.
                        currentPiece &= ~(LandBit | IslandBit | OceanIsleBit | BiomeBits | BiomeBitsAreSetBit);
                    }
                } else {
                    if (this.climate.isContinentLand(blockX, blockZ))
                    {
                        currentPiece |= LandBit;
                    } else {
                        currentPiece &= ~LandBit;
                    }
                }
                thisInts[xi + zi * xSize] = currentPiece;
            }
        }
        return thisInts;
    }
}
