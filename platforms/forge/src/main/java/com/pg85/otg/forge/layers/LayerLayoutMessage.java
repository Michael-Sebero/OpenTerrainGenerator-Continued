package com.pg85.otg.forge.layers;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * Tells the client how the world it is in is stacked, and sends the biome
 * configs of the OTG preset layers, which a multiplayer client doesn't have.
 */
public class LayerLayoutMessage implements IMessage
{
	int dimension;
	/** Null if the world has no layers. */
	LayerLayout layout;
	/** Biome configs of preset layers, as written by ConfigToNetworkSender. */
	List<byte[]> presetConfigs = new ArrayList<byte[]>();

	public LayerLayoutMessage() { }

	LayerLayoutMessage(int dimension, LayerLayout layout, List<byte[]> presetConfigs)
	{
		this.dimension = dimension;
		this.layout = layout;
		this.presetConfigs = presetConfigs;
	}

	@Override
	public void fromBytes(ByteBuf buf)
	{
		this.dimension = buf.readInt();
		if (buf.readBoolean())
		{
			this.layout = LayerLayout.read(buf);
		}
		int count = buf.readInt();
		for (int i = 0; i < count; i++)
		{
			byte[] data = new byte[buf.readInt()];
			buf.readBytes(data);
			this.presetConfigs.add(data);
		}
	}

	@Override
	public void toBytes(ByteBuf buf)
	{
		buf.writeInt(this.dimension);
		buf.writeBoolean(this.layout != null);
		if (this.layout != null)
		{
			this.layout.write(buf);
		}
		buf.writeInt(this.presetConfigs.size());
		for (byte[] data : this.presetConfigs)
		{
			buf.writeInt(data.length);
			buf.writeBytes(data);
		}
	}

	public static class Handler implements IMessageHandler<LayerLayoutMessage, IMessage>
	{
		@Override
		public IMessage onMessage(final LayerLayoutMessage message, MessageContext ctx)
		{
			com.pg85.otg.forge.layers.client.ClientLayers.receiveLayout(message.dimension, message.layout, message.presetConfigs);
			return null;
		}
	}
}
