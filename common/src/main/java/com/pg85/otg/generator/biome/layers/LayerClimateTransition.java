package com.pg85.otg.generator.biome.layers;

import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.generator.biome.ArraysCache;
import com.pg85.otg.generator.biome.climate.ClimateBiomeSelector;
import com.pg85.otg.generator.biome.climate.ClimateMap;

/**
 * Enforces MaxTemperatureDifference and MaxWetnessDifference (BiomeMode:
 * Climate and ClimateContinents). The climate maps are smooth, so biomes
 * with very different climates are rarely placed side by side, but where
 * they are, for instance where a biome placed in an early, coarse layer
 * meets one from a later layer, the spot is replaced with the biome closest
 * to its climate that may border all of its neighbours. Diagonal neighbours
 * are checked too, because later zoom layers can make them touch.
 * <p>
 * Each pass only fixes a quarter of the spots, chosen by whether their x and
 * z are odd or even, so two neighbouring spots (diagonals included) are never
 * fixed in the same pass. Each fix is then made against the neighbours as
 * they really are, and always lowers the total climate difference, so a
 * series of four passes can't undo itself (two neighbours fixed at the same
 * time would swap biomes and keep conflicting).
 * <p>
 * Isles and biomes that are in no biome group, such as most border biomes,
 * are never replaced; they are placed where the preset asks for them.
 */
public class LayerClimateTransition extends Layer
{
    private final ClimateBiomeSelector selector;
    private final ClimateMap climate;
    private final boolean continents;
    private final int blocksPerCell;
    private final int phase;

    LayerClimateTransition(long seed, int defaultOceanId, Layer childLayer, ClimateBiomeSelector selector, ClimateMap climate,
            boolean continents, int blocksPerCell, int phase)
    {
        super(seed, defaultOceanId);
        this.child = childLayer;
        this.selector = selector;
        this.climate = climate;
        this.continents = continents;
        this.blocksPerCell = blocksPerCell;
        this.phase = phase & 3;
    }

    private int climateBiome(int piece)
    {
        // Isles are placed where the preset asks for them, never replaced or treated as a conflict.
        if ((piece & LandBit) == 0 || (piece & BiomeBitsAreSetBit) == 0 || (piece & IslandBit) != 0)
        {
            return -1;
        }
        int id = piece & BiomeBits;
        return this.selector.isClimateBiome(id) ? id : -1;
    }

    @Override
    public int[] getInts(LocalWorld world, ArraysCache cache, int x, int z, int xSize, int zSize)
    {
        int paddedX = xSize + 2;
        int[] childInts = this.child.getInts(world, cache, x - 1, z - 1, xSize + 2, zSize + 2);
        int[] thisInts = cache.getArray(xSize * zSize);
        int[] neighbours = new int[8];
        double[] climateAt = new double[2];

        for (int zi = 0; zi < zSize; zi++)
        {
            for (int xi = 0; xi < xSize; xi++)
            {
                int currentPiece = childInts[(xi + 1) + (zi + 1) * paddedX];
                int biomeId = climateBiome(currentPiece);
                if (biomeId >= 0 && (((x + xi) & 1) | (((z + zi) & 1) << 1)) == this.phase)
                {
                    boolean conflict = false;
                    int n = 0;
                    for (int dz = -1; dz <= 1; dz++)
                    {
                        for (int dx = -1; dx <= 1; dx++)
                        {
                            if (dx == 0 && dz == 0)
                            {
                                continue;
                            }
                            int neighbour = climateBiome(childInts[(xi + 1 + dx) + (zi + 1 + dz) * paddedX]);
                            neighbours[n++] = neighbour;
                            if (neighbour >= 0 && !this.selector.canBorder(biomeId, neighbour))
                            {
                                conflict = true;
                            }
                        }
                    }
                    if (conflict)
                    {
                        double blockX = (x + xi + 0.5) * this.blocksPerCell;
                        double blockZ = (z + zi + 0.5) * this.blocksPerCell;
                        if (this.continents)
                        {
                            this.climate.getContinentClimate(blockX, blockZ, climateAt);
                        } else {
                            this.climate.getClimate(blockX, blockZ, climateAt);
                        }
                        int transition = this.selector.findTransition(climateAt[0], climateAt[1], biomeId, neighbours);
                        if (transition >= 0)
                        {
                            currentPiece = (currentPiece & ~BiomeBits) | transition;
                        }
                    }
                }
                thisInts[xi + zi * xSize] = currentPiece;
            }
        }
        return thisInts;
    }
}
