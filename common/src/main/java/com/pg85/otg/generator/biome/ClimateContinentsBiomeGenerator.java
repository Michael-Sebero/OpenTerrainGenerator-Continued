package com.pg85.otg.generator.biome;

import com.pg85.otg.common.LocalWorld;
import com.pg85.otg.generator.biome.layers.Layer;
import com.pg85.otg.generator.biome.layers.LayerFactory;

/**
 * The ClimateContinents biome mode: land forms separate continents divided by
 * ocean, each with its own climate, and biomes are placed by climate.
 */
public class ClimateContinentsBiomeGenerator extends LayeredBiomeGenerator
{
    public ClimateContinentsBiomeGenerator(LocalWorld world)
    {
        super(world);
    }

    @Override
    protected Layer[] initLayers()
    {
        return LayerFactory.createClimateContinents(world);
    }
}
