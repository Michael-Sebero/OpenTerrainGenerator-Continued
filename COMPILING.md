# Compiling
Thanks for your interest in compiling OpenTerrainGenerator.

## Before you start
First of all, you need to obtain a copy of the source of OpenTerrainGenerator. Clone
it using Git, or download it as a [ZIP file][].

You also need a JDK installed to run Gradle. Gradle itself always runs on Java 21
(set in `gradle/gradle-daemon-jvm.properties`): if `JAVA_HOME` points to another version, such
as Java 25, which this version of Gradle can't run on, Gradle looks for an installed Java 21 and
uses that. The mod itself is compiled for Java 8, with a Java 8 JDK Gradle finds the same way.
So have a Java 21 and a Java 8 JDK installed.

The Forge version compiles against [Extended Build Height](https://github.com/Michael-Sebero/Extended-Build-Height),
a required dependency. Its `-dev` jar is kept in `platforms/forge/libs/`. To update it, build Extended Build Height,
copy `build/libs/extended-build-height-mc1.12.2-<version>-dev.jar` there and set `extended_build_height_version`
in `gradle.properties`.

It also compiles against [Embeddium Legacy](https://github.com/Michael-Sebero/Embeddium-Legacy), required on the
client only. Its `-dev` jar is kept in `platforms/forge/libs/` as well: build Embeddium Legacy, copy
`build/libs/embeddium-legacy-mc1.12.2-<version>-dev.jar` there and set `embeddium_legacy_version` in
`gradle.properties`. To run OTG in a dev client, put Extended Build Height, Embeddium Legacy and MixinBooter in
`run/mods`.

## Setting up the project

Run:
1. gradle setupDecompWorkspace
2. gradle eclipse
3. gradle build

- For Forge, copy META-INF.jar to run/mods, this will enable OTG-Core, the core-mod part of OTG.
- If you're using an OTG jar in-dev, be sure to copy the accesstransformer rules from \platforms\forge\src\main\resources\META-INF\openterraingenerator_at.cfg and run gradle setupDecompWorkspace.

## Creating JAR files

Run:
1. gradle build
2. gradle createreleasejar

You will be left with a Spigot plugin in `platforms/bukkit/build/distributions/`,
a Forge mod in `platforms/forge/build/distributions` and a file that runs
on both in `releases/build/distributions`.

Some commands will fail if the Forge web servers are offline. In that
case, simply try running the command again.

### Importing the project
Import existing project -> Point to OTG root folder.

### Running the Forge client or server
Create run/debug configurations for Forge and Spigot as for any mod/plugin.