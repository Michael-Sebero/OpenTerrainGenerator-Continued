package com.pg85.otg.forge.layers;

import java.util.ArrayList;
import java.util.List;

import com.pg85.otg.configuration.world.DimensionLayer.SourceType;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.ByteBufUtils;

/**
 * Where the layers of a stacked world are, and what the client needs to know
 * about each of them: which dimension's sky and fog to show, and the sky, fog
 * and gravity settings of OTG preset layers. The same object is used on the
 * server and, after being sent over the network, on the client.
 */
public final class LayerLayout
{
	/** Number of chunk sections covered by the lookup table, enough for a 512 block world. */
	public static final int SECTIONS = 32;

	public static final class Entry
	{
		public int index;
		public int minY;
		public int maxY;
		public int sourceY;
		public SourceType sourceType;
		/** Dimension whose WorldProvider decides the sky, fog and lighting of this layer, or NO_DIMENSION. */
		public int providerDimension = NO_DIMENSION;
		public boolean spawn;

		// Settings of OTG preset layers (Self and Preset). hasPresetSettings is false for other layers.
		public boolean hasPresetSettings;
		/** Name of the layer's OTG world, used to find its biome configs on the client. */
		public String presetWorldName = "";
		public double gravityFactor = -1;
		public boolean useCustomFogColor;
		public double fogRed, fogGreen, fogBlue;
		public boolean doesXZShowFog;
		public double voidFogYFactor;
		public boolean isSkyColored;
		public float cloudHeight;
		public boolean isSurfaceWorld = true;
		public boolean isNightWorld;
		public boolean hasSkyLight = true;
		/** Whether water placed in this layer turns to steam, as in the Nether. Sent for every layer. */
		public boolean doesWaterVaporize;
		public double horizon;

		public int getOffset()
		{
			return this.minY - this.sourceY;
		}

		public boolean contains(int y)
		{
			return y >= this.minY && y <= this.maxY;
		}

		void write(ByteBuf buf)
		{
			buf.writeInt(this.minY);
			buf.writeInt(this.maxY);
			buf.writeInt(this.sourceY);
			buf.writeByte(this.sourceType.ordinal());
			buf.writeInt(this.providerDimension);
			buf.writeBoolean(this.spawn);
			buf.writeBoolean(this.doesWaterVaporize);
			buf.writeBoolean(this.hasPresetSettings);
			if (this.hasPresetSettings)
			{
				ByteBufUtils.writeUTF8String(buf, this.presetWorldName);
				buf.writeDouble(this.gravityFactor);
				buf.writeBoolean(this.useCustomFogColor);
				buf.writeDouble(this.fogRed);
				buf.writeDouble(this.fogGreen);
				buf.writeDouble(this.fogBlue);
				buf.writeBoolean(this.doesXZShowFog);
				buf.writeDouble(this.voidFogYFactor);
				buf.writeBoolean(this.isSkyColored);
				buf.writeFloat(this.cloudHeight);
				buf.writeBoolean(this.isSurfaceWorld);
				buf.writeBoolean(this.isNightWorld);
				buf.writeBoolean(this.hasSkyLight);
				buf.writeDouble(this.horizon);
			}
		}

		static Entry read(ByteBuf buf)
		{
			Entry entry = new Entry();
			entry.minY = buf.readInt();
			entry.maxY = buf.readInt();
			entry.sourceY = buf.readInt();
			int type = buf.readByte();
			SourceType[] types = SourceType.values();
			entry.sourceType = type >= 0 && type < types.length ? types[type] : SourceType.Void;
			entry.providerDimension = buf.readInt();
			entry.spawn = buf.readBoolean();
			entry.doesWaterVaporize = buf.readBoolean();
			entry.hasPresetSettings = buf.readBoolean();
			if (entry.hasPresetSettings)
			{
				entry.presetWorldName = ByteBufUtils.readUTF8String(buf);
				entry.gravityFactor = buf.readDouble();
				entry.useCustomFogColor = buf.readBoolean();
				entry.fogRed = buf.readDouble();
				entry.fogGreen = buf.readDouble();
				entry.fogBlue = buf.readDouble();
				entry.doesXZShowFog = buf.readBoolean();
				entry.voidFogYFactor = buf.readDouble();
				entry.isSkyColored = buf.readBoolean();
				entry.cloudHeight = buf.readFloat();
				entry.isSurfaceWorld = buf.readBoolean();
				entry.isNightWorld = buf.readBoolean();
				entry.hasSkyLight = buf.readBoolean();
				entry.horizon = buf.readDouble();
			}
			return entry;
		}
	}

	public static final int NO_DIMENSION = Integer.MIN_VALUE;

	private final Entry[] entries;
	/** Index of the layer that has the world's own weather. */
	public int mainIndex;
	/** Index into entries for each chunk section, -1 where there is no layer. */
	private final byte[] layerBySection = new byte[SECTIONS];

	public LayerLayout(List<Entry> entries)
	{
		this.entries = entries.toArray(new Entry[0]);
		java.util.Arrays.fill(this.layerBySection, (byte) -1);
		for (int i = 0; i < this.entries.length; i++)
		{
			Entry entry = this.entries[i];
			entry.index = i;
			for (int section = entry.minY >> 4; section <= entry.maxY >> 4 && section < SECTIONS; section++)
			{
				this.layerBySection[section] = (byte) i;
			}
		}
	}

	public Entry[] getEntries()
	{
		return this.entries;
	}

	/** The layer at the given y, or null for the gaps between layers. */
	public Entry getLayerAt(int y)
	{
		int section = y >> 4;
		if (section < 0 || section >= SECTIONS)
		{
			return null;
		}
		int index = this.layerBySection[section];
		return index < 0 ? null : this.entries[index];
	}

	/** The layer at the given y, or the nearest one if y is between or outside the layers. */
	public Entry getNearestLayer(double y)
	{
		Entry nearest = null;
		double nearestDistance = Double.MAX_VALUE;
		for (Entry entry : this.entries)
		{
			double distance = y < entry.minY ? entry.minY - y : y > entry.maxY + 1 ? y - entry.maxY - 1 : 0;
			if (distance < nearestDistance)
			{
				nearestDistance = distance;
				nearest = entry;
			}
		}
		return nearest;
	}

	public Entry getSpawnLayer()
	{
		for (Entry entry : this.entries)
		{
			if (entry.spawn)
			{
				return entry;
			}
		}
		return null;
	}

	public void write(ByteBuf buf)
	{
		buf.writeByte(this.entries.length);
		for (Entry entry : this.entries)
		{
			entry.write(buf);
		}
		buf.writeByte(this.mainIndex);
	}

	public static LayerLayout read(ByteBuf buf)
	{
		int count = buf.readUnsignedByte();
		List<Entry> entries = new ArrayList<Entry>(count);
		for (int i = 0; i < count; i++)
		{
			entries.add(Entry.read(buf));
		}
		LayerLayout layout = new LayerLayout(entries);
		layout.mainIndex = buf.readUnsignedByte();
		return layout;
	}
}
