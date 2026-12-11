package com.pg85.otg.forge.layers;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/** Rain and thunder strength of each layer that has its own weather, sent as they change. */
public class LayerWeatherMessage implements IMessage
{
	int dimension;
	float[] rain;
	float[] thunder;

	public LayerWeatherMessage() { }

	LayerWeatherMessage(int dimension, float[] rain, float[] thunder)
	{
		this.dimension = dimension;
		this.rain = rain;
		this.thunder = thunder;
	}

	@Override
	public void fromBytes(ByteBuf buf)
	{
		this.dimension = buf.readInt();
		int count = buf.readUnsignedByte();
		this.rain = new float[count];
		this.thunder = new float[count];
		for (int i = 0; i < count; i++)
		{
			this.rain[i] = buf.readFloat();
			this.thunder[i] = buf.readFloat();
		}
	}

	@Override
	public void toBytes(ByteBuf buf)
	{
		buf.writeInt(this.dimension);
		buf.writeByte(this.rain.length);
		for (int i = 0; i < this.rain.length; i++)
		{
			buf.writeFloat(this.rain[i]);
			buf.writeFloat(this.thunder[i]);
		}
	}

	public static class Handler implements IMessageHandler<LayerWeatherMessage, IMessage>
	{
		@Override
		public IMessage onMessage(final LayerWeatherMessage message, MessageContext ctx)
		{
			com.pg85.otg.forge.layers.client.ClientLayers.receiveWeather(message.dimension, message.rain, message.thunder);
			return null;
		}
	}
}
