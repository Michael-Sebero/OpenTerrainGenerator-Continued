package com.pg85.otg.forge.layers;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/** The biomes of each layer of one chunk, sent along with the chunk. */
public class LayerBiomesMessage implements IMessage
{
	int dimension;
	int chunkX;
	int chunkZ;
	/** 256 biome ids per layer, null for layers without biomes. */
	byte[][] biomes;

	public LayerBiomesMessage() { }

	LayerBiomesMessage(int dimension, int chunkX, int chunkZ, byte[][] biomes)
	{
		this.dimension = dimension;
		this.chunkX = chunkX;
		this.chunkZ = chunkZ;
		this.biomes = biomes;
	}

	@Override
	public void fromBytes(ByteBuf buf)
	{
		this.dimension = buf.readInt();
		this.chunkX = buf.readInt();
		this.chunkZ = buf.readInt();
		int count = buf.readUnsignedByte();
		this.biomes = new byte[count][];
		for (int i = 0; i < count; i++)
		{
			if (buf.readBoolean())
			{
				this.biomes[i] = new byte[256];
				buf.readBytes(this.biomes[i]);
			}
		}
	}

	@Override
	public void toBytes(ByteBuf buf)
	{
		buf.writeInt(this.dimension);
		buf.writeInt(this.chunkX);
		buf.writeInt(this.chunkZ);
		buf.writeByte(this.biomes.length);
		for (byte[] layer : this.biomes)
		{
			buf.writeBoolean(layer != null);
			if (layer != null)
			{
				buf.writeBytes(layer);
			}
		}
	}

	public static class Handler implements IMessageHandler<LayerBiomesMessage, IMessage>
	{
		@Override
		public IMessage onMessage(final LayerBiomesMessage message, MessageContext ctx)
		{
			com.pg85.otg.forge.layers.client.ClientLayers.receiveBiomes(message.dimension, message.chunkX, message.chunkZ, message.biomes);
			return null;
		}
	}
}
