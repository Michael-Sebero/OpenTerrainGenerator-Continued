package com.pg85.otg.generator.biome.layers;

import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.generator.biome.ArraysCache;

/**
 * Keeps isles placed in the ocean apart from other land (IsleSeparation).
 * <p>
 * Isles are placed in a coarse layer, and the zoom layers after it can move
 * coastlines by a cell at each step, so an isle could end up touching the
 * mainland or another isle. Terrain height is also blended across nearby
 * biomes, so even a narrow strip of ocean between two biomes can rise above
 * the water. This layer runs on the final biome layout, just before the
 * biomes are mixed: every part of an ocean isle that is closer than the
 * separation distance to the mainland turns back into ocean. Isle shores
 * (border biomes around an isle) count as part of the isle.
 */
public class LayerIsleSeparation extends Layer
{
    private final int radius;

    /**
     * @param radius Separation in cells of this layer (4 blocks each), checked over a square
     *               so it holds diagonally too.
     */
    LayerIsleSeparation(long seed, int defaultOceanId, Layer childLayer, int radius)
    {
        super(seed, defaultOceanId);
        this.child = childLayer;
        this.radius = radius;
    }

    private static boolean isOceanIsle(int piece)
    {
        return (piece & LandBit) != 0 && (piece & OceanIsleBit) != 0;
    }

    @Override
    public int[] getInts(LocalWorld world, ArraysCache cache, int x, int z, int xSize, int zSize)
    {
        int r = this.radius;
        int paddedX = xSize + 2 * r;
        int[] childInts = this.child.getInts(world, cache, x - r, z - r, xSize + 2 * r, zSize + 2 * r);
        int[] thisInts = cache.getArray(xSize * zSize);

        for (int zi = 0; zi < zSize; zi++)
        {
            for (int xi = 0; xi < xSize; xi++)
            {
                int currentPiece = childInts[(xi + r) + (zi + r) * paddedX];
                if (isOceanIsle(currentPiece))
                {
                    boolean tooClose = false;
                    for (int dz = -r; dz <= r && !tooClose; dz++)
                    {
                        for (int dx = -r; dx <= r; dx++)
                        {
                            int other = childInts[(xi + r + dx) + (zi + r + dz) * paddedX];
                            // Land that isn't an ocean isle (or its shore): the mainland.
                            if ((other & LandBit) != 0 && !isOceanIsle(other))
                            {
                                tooClose = true;
                                break;
                            }
                        }
                    }
                    if (tooClose)
                    {
                        currentPiece &= ~(LandBit | IslandBit | OceanIsleBit | BiomeBits | BiomeBitsAreSetBit);
                    }
                }
                thisInts[xi + zi * xSize] = currentPiece;
            }
        }
        return thisInts;
    }
}
