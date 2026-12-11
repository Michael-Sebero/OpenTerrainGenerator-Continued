package com.pg85.otg.generator.biome;

import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.generator.biome.layers.Layer;
import com.pg85.otg.generator.biome.layers.LayerFactory;

/**
 * The Climate biome mode: biomes are placed by temperature and wetness, so
 * neighbouring biomes always have similar climates.
 */
public class ClimateBiomeGenerator extends LayeredBiomeGenerator
{
    public ClimateBiomeGenerator(LocalWorld world)
    {
        super(world);
    }

    @Override
    protected Layer[] initLayers()
    {
        return LayerFactory.createClimate(world);
    }
}
