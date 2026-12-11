##  OpenTerrainGenerator by PG85/PeeGee85

OpenTerrainGenerator is an advanced world generator for Minecraft. Through various configuration files it gives the user control over almost every aspect of Minecraft terrain generation, with no knowledge of Java required. It can be used on Bukkit (Spigot) and Forge servers and on single-player with Forge . OpenTerrainGenerator is a fork of Terrain Control, which is the successor to <a href="http://www.minecraftforum.net/topic/313991-phoenixterrainmod/">PhoenixTerrainMod</a>, which was based on <a href="http://www.minecraftforum.net/topic/71565-biomemod/">BiomeTerrainMod</a>. 

<ul>
<li>Create and customise biomes</li>
<li>Control horizontal and vertical noise of terrain generation</li>
<li>Control terrain height and volatility per biome</li>
<li>Control the size of biomes, islands and continents</li>
<li>Generate biome maps from images</li>
<li>Many options for caves, canyons</li>
<li>Control vanilla structures like mineshafts, strongholds and villages</li>
<li>Full control of ores, plants, dungeons, ponds and many more</li>
<li>Visual settings like custom foliage colors (OpenTerrainGenerator Forge client required)</li>
<li>Control mob spawning settings per biome</li>
<li>Block replacement</li>
<li>Custom trees and other objects (BO2 and BO3)</li>
<li>Add entities with meta data to your custom objects and structures, for instance chests with contents and mobs with equipment.</li>
<li>Procedurally generated custom structures with randomised parts and layouts (BO3, Forge only atm)</li>
<li>Add particles and invisible entity spawners (for spawning mobs, projectiles or minecarts etc) to custom structures (BO3, Forge only atm). </li>
<li>Custom dimensions with their own terrain, game rules and settings. Settings include gravity, block protect, no block placing, add/remove items on join/leave/respawn (Forge only atm).</li>
</ul>
To learn more, check out <a href="https://biomebundle.wixsite.com/openterraingen"><strong>all of OpenTerrainGenerator's features</strong></a>.

## Extended Build Height
On Forge, OpenTerrainGenerator requires [Extended Build Height](https://github.com/Michael-Sebero/Extended-Build-Height) 0.1.0 or newer, which raises the build limit to up to 512 blocks. Terrain is no longer cut off at y=256: with `WorldHeightCapBits` 8 or 9, mountains can rise up to the world's build height (512 with EBH's default `buildHeight`). Below that, existing presets generate the same terrain as before. Lower caps, such as 7 for nether-like ceilings, still apply. Objects and resources that spawn on the surface with a maximum height of 255 or 256 now also spawn up to the top of the world.

On the client, OpenTerrainGenerator also requires [Embeddium Legacy](https://github.com/Michael-Sebero/Embeddium-Legacy) 0.1.0 or newer. Extended Build Height leaves rendering to it, because vanilla's renderer stops at y=256, so without it nothing above y=256 (the upper part of a stacked world, tall mountains) would be drawn. Servers don't need it. The cloud height set in Embeddium's video settings also applies in OTG worlds; left at its default, clouds float at the height of the world's settings, moved up with the terrain in a stacked world's middle layer.

## Climate biome modes
Two new `BiomeMode` values in `WorldConfig.ini` place biomes by climate instead of by biome group:

* **`Climate`** places every biome listed in the biome groups by its `BiomeTemperature` and `BiomeWetness`. Smooth temperature and wetness maps cover the world, and each spot gets the biome whose climate fits best, weighted by `BiomeRarity`. `BiomeSize` still sets each biome's size. Neighbouring biomes may differ by at most `MaxTemperatureDifference` (default 0.8) and `MaxWetnessDifference` (default 0.6). Where two biomes would break that, a biome whose climate fits between them is placed instead, so a jungle never borders a tundra and a desert never borders a swamp. Other settings: `ClimateScale` (size of climate zones), `ClimateTolerance` (variety versus strictness), and `ClimateLatitude` with `ClimateLatitudeInfluence` (colder towards the poles).
* **`ClimateContinents`** works like `Climate`, but land forms separate continents divided by ocean, each with its own climate: an arctic continent, a tropical one, a desert one. Settings: `ContinentSize`, `ContinentOceanGap`, `ContinentLandChance`, `ContinentCoastRoughness` and `ContinentClimateVariation`. Continents never touch: land always stays at least `ContinentOceanGap` blocks inside its continent's area, so two continents are always at least twice that apart.

## Separated isles
In earlier versions, isles placed in the ocean (`IsleInBiome: Ocean`) could touch the mainland. Only the diagonal neighbours were checked for land, and later zoom layers and terrain blending could close narrow gaps. All eight neighbours are now checked, and parts of an ocean isle closer than `IsleSeparation` blocks (default 24) to the mainland are left as ocean. This works in every biome mode.

## Stacked dimension layers
A world can be made of several dimensions stacked on top of each other, all in the one world: the Nether at the bottom, an overworld in the middle and a sky dimension on top, for example. All layers are real blocks of the same world, so you can see one from the other, dig or fall from one into the next, and a giant hole can lead down into the Nether. Unlike the DimensionalLayers mod, this does not need Cubic Chunks: the layers share Extended Build Height's 512-block column.

The easiest way is the **Layers** page of the OTG world menu (when creating a world, or when adding a dimension in game with the O key). Layers are optional: leave the page as it is and the world generates normally. Otherwise pick a **Top layer**, a **Middle layer** and a **Bottom layer**. Each box opens a list of the Nether, the End, the overworld and its world types, dimensions and world types from other installed mods, and OTG presets, including ones you made yourself. The top and bottom layers default to none and the middle layer to the world's own terrain; players spawn in the middle layer. Pick how high the top and bottom layers are (64 to 256 blocks; the middle layer keeps at least 128), whether the bedrock between layers can be dug through, and whether natural holes lead down into the layer below. The page shows the resulting stack. Layers are chosen when the world or dimension is created and can't be changed afterwards. Layers chosen in the menu are used instead of any `DimensionLayer` lines in the preset.

The older Dimension above / Dimension below settings, which teleported players who fell out of the world, are no longer in the menu. A world made with them has no layers; make a new world and use the Layers page.

For full control, add one `DimensionLayer` line per layer to `WorldConfig.ini`:

```
DimensionLayer(Dimension:-1, 0, 127, 0)
DimensionLayer(Self, 128, 383, 0, Spawn, Openings:32:6:12)
DimensionLayer(Preset:Skylands, 384, 511, 0)
```

The syntax is `DimensionLayer(Source, MinY, MaxY, SourceY[, Option...])`. The blocks at `SourceY` and up in the source end up at `MinY` to `MaxY` in this world. Layers are made of whole 16-block chunk sections, so `MinY`, `MaxY + 1` and `MinY - SourceY` must be multiples of 16. The space between layers, and above or below all of them, stays empty.

Sources:
* `Self` uses this preset's own terrain.
* `Preset:<name>` uses another OTG preset, including custom ones made in the OTG menu.
* `Dimension:<id or name>` uses any registered dimension, vanilla or from a mod, such as `Dimension:-1` or `Dimension:the_nether`. Use `Preset:` for OTG dimensions.
* `WorldType:<name>[:options]` uses an overworld made by a world type, such as `WorldType:amplified` or a modded world type.
* `Solid:<block>` fills the layer with one block.
* `Void` leaves the layer empty.

Options:
* `Spawn` makes players spawn and respawn in this layer. Without it, the tallest generated layer is the main one.
* `Seed:<number>` gives the layer its own seed.
* `ReplaceBedrock:<block>` replaces the source's bedrock, for example so the floor of the layer above the Nether can be dug through. The bedrock at the very bottom of the world (below y 5) is always kept.
* `Openings:<spacing>:<min radius>:<max radius>` cuts round holes from the surface of this layer down into the layer below, about `<spacing>` chunks apart. Columns whose surface is water or lava are left alone.
* `NoPortals` keeps portals from being redirected to this layer.

How it works:
* **Generation.** Each layer is generated by its own dimension's generator, including its structures and the world generators of other mods, as if it were that dimension, at its own heights. The result is moved into the layer's place.
* **Only what is seen is loaded.** A layer is generated, and runs, only where a player is in it or can see it. You see the layer you are in all around you. You see the next layer up or down where its floor or ceiling is open (dug through, an opening, or the open sky above an overworld) and nothing blocks the line from your eyes to the opening, and from there the layers beyond. Dig down into the Nether and that part of the Nether loads and can be seen from the surface. Walk away from the hole and, after about five seconds, it is frozen again. A frozen layer keeps its blocks, but nothing in it happens: its mobs, items and other entities are put away, its furnaces and other block entities stop, its crops don't grow, and its blocks can't change. Which way you are facing doesn't count, so turning around doesn't make terrain pop in and out. A layer is populated (ores, trees, structures) the first time it is generated in four neighbouring chunks.
* **Biomes.** Each layer keeps its own biomes, which are saved with the chunk and sent to clients. Grass colours, weather, mob spawns and `/locate` follow the layer you are in.
* **Weather.** The spawn layer has the world's weather. Every other layer whose dimension has a sky has its own rain and thunder, with its own cycle, saved in `otg_layers/weather.dat`. Rain, snow, ice and lightning fall in each layer from its own weather, onto its own ground, and the client shows the weather of the layer the camera is in. `/weather` in a layer with its own weather changes that layer's. Sleeping through the night clears the weather of the layer you slept in.
* **Mob caps.** Each layer has its own mob cap, counted from the mobs in that layer and the chunks around players where the layer is loaded. Mobs spawn only where their layer is loaded.
* **Sky, fog and gravity.** The sky, fog, clouds and light of the layer the camera is in come from that layer's dimension or preset. Gravity comes from the preset in OTG preset layers.
* **Portals.** A portal that would take you to a layer's dimension takes you to that layer instead. A Nether portal leads to the Nether layer and builds or links to a portal there, and the same portal brings you back. An End portal leads to the End layer. Water poured from a bucket evaporates in Nether-like layers, and beds explode in Nether and End layers.

Limits:
* All layers share one world, so they share its time and world border. The Ender Dragon fight isn't run in an End layer.
* Frozen layers still take memory on the server while their chunk is loaded, as all of a vanilla chunk does; they just cost no time. Chunk loaders from other mods keep what is already generated running.
* With Bobby, the client keeps showing the layers it was sent once they are frozen, and its own copies of chunks beyond the view distance show the main layer's biomes only.
* The biomes of all `Preset:` layers and OTG dimensions together must fit in the 256 saved biome ids of 1.12.2.
* Settings that look at the world as a whole, such as `WorldHeightCapBits` of this preset, apply to the `Self` layer only.

## Features ported from OpenTerrainGenerator 1.16+
* **Ocean temperatures:** `DefaultWarmOceanBiome`, `DefaultLukewarmOceanBiome` and `DefaultColdOceanBiome`. Oceans pick the ocean biome whose `BiomeTemperature` is closest to the local climate, so warm seas lie next to hot land and cold seas next to cold land. This works in every biome mode.
* **Terrain shaping:** `BaseHeightFraction`, `BiomeHeightWeight`, `ContinentalHeightWeight`, `ContinentalScale`, `ContinentalBias`, `FalloffSteepness` and `NoiseAmplitude` expose the constants of the terrain formula. The defaults give classic OTG terrain.
* **`UnderWaterSurfaceBlock`** (biome setting): the top block of the ground under water, such as sand or gravel on sea and river floors. It defaults to `GroundBlock`.
* **`Scatter` and `Group` resources** place plants on the surface, on cave and sea floors, or hanging from ceilings, in air, water or any other environment:
  * `Scatter(Plant,VerticalMode,Environment,Frequency,Rarity,MinAltitude,MaxAltitude,BlockSource,...)`
  * `Group(Plant,VerticalMode,Environment,Frequency,Rarity,MinAltitude,MaxAltitude,HorizontalSpread,VerticalSpread,GroupSize,Variance,BlockSource,...)`

  `VerticalMode` is `Surface`, `Floor`, `Ceiling` or `Random`. `Environment` is `All`, `Solid`, `NonSolid`, `Liquid` or `Air`.

## Links
* [Project home](https://biomebundle.wixsite.com/openterraingen)
* [CurseForge](https://minecraft.curseforge.com/projects/open-terrain-generator)
* [Wiki](http://openterraingen.wikia.com/wiki/Open_Terrain_Generator_Wiki)
* [OTGEdit](https://minecraft.curseforge.com/projects/otgedit-gui-for-openterraingenerator-terraincontrol-and-minecraft-worlds-mod)
* [Old Wiki](https://github.com/MCTCP/TerrainControl/wiki/)
* [Old Forum](http://forum.mctcp.com/)
* [Installation](https://github.com/MCTCP/TerrainControl/wiki/Installation-instructions) for Spigot and Forge
* [Compilation](./COMPILING.md) instructions for command-line, Eclipse and IntelliJ
* [Version history](https://github.com/MCTCP/TerrainControl/wiki/Version-history)

## Original TerrainControl developers and maintainers
* <a href="https://github.com/rutgerkok">Rutgerkok</a>
* <a href="https://github.com/Timethor">Timethor</a>
* <a href="https://github.com/oloflarsson">Oloflarsson</a>
* <a href="http://dev.bukkit.org/profiles/Khoorn/">Khoorn</a> (known as <a href="https://github.com/Wickth">Wickth</a> on GitHub)
