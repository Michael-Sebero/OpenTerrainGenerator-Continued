package com.pg85.otg.forge.asm.excluded;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import net.minecraft.launchwrapper.IClassTransformer;

import static org.objectweb.asm.Opcodes.*;

import java.util.ArrayList;

// TODO: Some of these hacks may interfere with or circumvent other mods' hacks/code.

// TODO: Some methods add lines and update linenumber nodes, they only do it for the method being 
// edited though, shouldn't line numbers be updated for the rest of the file?

public class OTGClassTransformer implements IClassTransformer
{
	static String[] ClassesBeingTransformed =
	{
		"net.minecraftforge.registries.GameData", // Biome registry
		"net.minecraft.world.biome.Biome", // Biome registry
		"net.minecraft.entity.EntityLivingBase", // Gravity
		"net.minecraft.entity.item.EntityMinecart", // Gravity
		"net.minecraft.entity.projectile.EntityArrow", // Gravity
		"net.minecraft.entity.item.EntityBoat", // Gravity
		"net.minecraft.entity.item.EntityFallingBlock", // Gravity
		"net.minecraft.entity.item.EntityItem", // Gravity
		"net.minecraft.entity.projectile.EntityLlamaSpit", // Gravity
		"net.minecraft.entity.projectile.EntityShulkerBullet", // Gravity
		"net.minecraft.entity.projectile.EntityThrowable", // Gravity
		"net.minecraft.entity.item.EntityTNTPrimed", // Gravity
		"net.minecraft.entity.item.EntityXPOrb", // Gravity
		"net.minecraftforge.common.DimensionManager", // Dimensions
		"net.minecraft.server.management.PlayerList", // Worldborder per dimension
		"net.minecraft.world.chunk.Chunk", // Dimension layers: per-layer biomes
		"net.minecraft.world.WorldServer", // Dimension layers: hidden layer worlds
		"net.minecraftforge.fml.common.registry.GameRegistry", // Dimension layers: mod world generators per layer
		"net.minecraft.world.World", // Dimension layers: rain per layer
		"net.minecraft.network.play.server.SPacketChunkData", // Dimension layers: frozen layers aren't sent
		//"net.minecraft.entity.Entity", // Log obf name for debugging
		//"net.minecraft.util.math.BlockPos$PooledMutableBlockPos", // Log obf name for debugging		
		//"net.minecraft.world.border.WorldBorder", // Log obf name for debugging
		//"net.minecraft.world.WorldServer", // Log obf name for debugging		
		//"net.minecraft.entity.player.EntityPlayerMP" // Log obf name for debugging
	};
	
	// Index of the first class patched for dimension layers. These are patched by transformForLayers.
	private static final int FIRST_LAYER_CLASS = 15;
	private static final String HOOKS = "com/pg85/otg/forge/asm/OTGHooks";

	String entityObfuscatedClassName = "vg";
	String pooledMutableBlockPosObfuscatedClassName = "et$b";	
	String worldBorderObfuscatedClassName = "axn";
	String worldServerObfuscatedName = "oo";
	String entityPlayerMPObfuscatedName = "oq";
	
	@Override
	public byte[] transform(String name, String transformedName, byte[] classBeingTransformed)
	{
		if(name != null && transformedName != null)
		{
			if(transformedName.equals("net.minecraft.client.Minecraft"))
			{
				return transformMinecraftFramerate(classBeingTransformed);
			}
			//System.out.println("Transforming: " + name + " : " + transformedName);			
			boolean isObfuscated = !name.equals(transformedName);
			for(int i = 0; i < ClassesBeingTransformed.length; i++)
			{
				if(ClassesBeingTransformed[i].equals(transformedName))
				{
					if(i >= FIRST_LAYER_CLASS)
					{
						return transformForLayers(i, classBeingTransformed, transformedName);
					}
					return transform(i, classBeingTransformed, isObfuscated, transformedName);
				}
			}
		}
		return classBeingTransformed;
	}

	public byte[] transform(int index, byte[] classBeingTransformed, boolean isObfuscated, String transformedName)
	{
		try
		{
			ClassNode classNode = new ClassNode();
			ClassReader classReader = new ClassReader(classBeingTransformed);
			classReader.accept(classNode, 0);

			System.out.println("OTG-Core transforming: " + transformedName + " : " + classNode.name);
			
			// Do the transformation
			switch(index)
			{
				case 0: // net.minecraftforge.registries.GameData.injectSnapshot
					transformInjectSnapshot(classNode, isObfuscated);
				break;
				case 1: // net.minecraft.world.biome.Biome.getIdForBiome(biome)
					transformGetIdForBiome(classNode, isObfuscated);
				break;
				case 2: // net.minecraft.entity.EntityLivingBase.travel
					transformTravel(classNode, isObfuscated);
				break;
				case 3: // net.minecraft.entity.item.EntityMinecart.onUpdate
					transformOnUpdateMineCart(classNode, isObfuscated);
				break;
				case 4: // net.minecraft.entity.projectile.EntityArrow.onUpdate
					transformOnUpdateArrow(classNode, isObfuscated);
				break;
				case 5: // net.minecraft.entity.item.EntityBoat.onUpdate
					transformOnUpdateBoat(classNode, isObfuscated);
				break;
				case 6: // net.minecraft.entity.item.EntityFallingBlock.onUpdate
					transformOnUpdateFallingBlock(classNode, isObfuscated);
				break;
				case 7: // net.minecraft.entity.item.EntityItem.onUpdate
					transformOnUpdateItem(classNode, isObfuscated);
				break;
				case 8: // net.minecraft.entity.projectile.EntityLlamaSpit.onUpdate
					transformOnUpdateLlamaSpit(classNode, isObfuscated);
				break;
				case 9: // net.minecraft.entity.projectile.EntityShulkerBullet.onUpdate
					transformOnUpdateShulkerBullet(classNode, isObfuscated);
				break;
				case 10: // net.minecraft.entity.projectile.EntityThrowable.onUpdate
					transformOnUpdateThrowable(classNode, isObfuscated);
				break;
				case 11: // net.minecraft.entity.item.EntityTNTPrimed.onUpdate
					transformOnUpdateTntPrimed(classNode, isObfuscated);
				break;
				case 12: // net.minecraft.entity.item.EntityXPOrb.onUpdate
					transformOnUpdateXPOrb(classNode, isObfuscated);
				break;
				case 13: // net.minecraftforge.common.DimensionManager.initDimension
					transformInitDimension(classNode, isObfuscated);
				break;
				case 14: // net.minecraft.server.management.PlayerList
					transformPlayerList(classNode, isObfuscated);
				break;
				default:
					break;
			}

			ClassWriter classWriter = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
			classNode.accept(classWriter);
			return classWriter.toByteArray();
		}
		catch(Exception ex)
		{
			ex.printStackTrace();
		}
		return classBeingTransformed;
	}

	// net.minecraft.world.biome.Biome.getIdForBiome(ClassNode gameDataNode, boolean isObfuscated)
	private void transformGetIdForBiome(ClassNode gameDataNode, boolean isObfuscated)
	{	
		String injectSnapShot = isObfuscated ? "a" : "getIdForBiome";
		String injectSnapShotDescriptor = isObfuscated ? "(L" + gameDataNode.name + ";)I" : "(Lnet/minecraft/world/biome/Biome;)I";
		
		for(MethodNode method : gameDataNode.methods)
		{		
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode targetNode = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					if(instruction instanceof FieldInsnNode)
					{
						targetNode = instruction;
						break;
					}
				}

				if(targetNode == null)
				{
					throw new RuntimeException("OTG is not compatible with this version of Forge.");
				}

				/*
				Replacing net.minecraft.world.biome.Biome.getIdForBiome:

				return REGISTRY.getIDForObject(biome);

				mv = cw.visitMethod(ACC_PUBLIC + ACC_STATIC, "getIdForBiome", "(Lnet/minecraft/world/biome/Biome;)I", null, null);
				mv.visitCode();
				Label l0 = new Label();
				mv.visitLabel(l0);
				mv.visitLineNumber(111, l0);

				mv.visitFieldInsn(GETSTATIC, "net/minecraft/world/biome/Biome", "REGISTRY", "Lnet/minecraft/util/registry/RegistryNamespaced;");
				mv.visitVarInsn(ALOAD, 0);
				mv.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/util/registry/RegistryNamespaced", "getIDForObject", "(Ljava/lang/Object;)I", false);
				mv.visitInsn(IRETURN);

				Label l1 = new Label();
				mv.visitLabel(l1);
				mv.visitLocalVariable("biome", "Lnet/minecraft/world/biome/Biome;", null, l0, l1, 0);
				mv.visitMaxs(2, 1);
				mv.visitEnd();

				With:

				if(biome instanceof IOTGASMBiome)
				{
					return OTGHooks.getIdForBiome(Biome biome);
				}
				REGISTRY.getIDForObject(biome);

				mv = cw.visitMethod(ACC_PUBLIC + ACC_STATIC, "getIdForBiome", "(Lnet/minecraft/world/biome/Biome;)I", null, null);
				mv.visitCode();
				Label l0 = new Label();
				mv.visitLabel(l0);
				mv.visitLineNumber(111, l0);

				mv.visitVarInsn(ALOAD, 0);
				mv.visitTypeInsn(INSTANCEOF, "com/pg85/otg/asm/IOTGASMBiome");
				Label l1 = new Label();
				mv.visitJumpInsn(IFEQ, l1);
				Label l2 = new Label();
				mv.visitLabel(l2);
				mv.visitLineNumber(113, l2);
				mv.visitVarInsn(ALOAD, 0);
				mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/asm/OTGHooks", "getIDForObject", "(Lnet/minecraft/world/biome/Biome;)I", false);
				mv.visitInsn(IRETURN);
				mv.visitLabel(l1);
				mv.visitLineNumber(115, l1);
				mv.visitFrame(Opcodes.F_SAME, 0, null, 0, null);

				mv.visitFieldInsn(GETSTATIC, "net/minecraft/world/biome/Biome", "REGISTRY", "Lnet/minecraft/util/registry/RegistryNamespaced;");
				mv.visitVarInsn(ALOAD, 0);
				mv.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/util/registry/RegistryNamespaced", "getIDForObject", "(Ljava/lang/Object;)I", false);
				mv.visitInsn(IRETURN);

				Label l3 = new Label();
				mv.visitLabel(l3);
				mv.visitLocalVariable("biome", "Lnet/minecraft/world/biome/Biome;", null, l0, l3, 0);
				mv.visitMaxs(2, 1);
				mv.visitEnd();
				*/

				InsnList toInsert = new InsnList();
				toInsert.add(new VarInsnNode(ALOAD, 0));
				toInsert.add(new TypeInsnNode(INSTANCEOF, "com/pg85/otg/forge/asm/excluded/IOTGASMBiome"));
				LabelNode l1 = new LabelNode();
				toInsert.add(new JumpInsnNode(IFEQ, l1));
				LabelNode l2 = new LabelNode();
				toInsert.add(l2);
				toInsert.add(new LineNumberNode(113, l2));
				toInsert.add(new VarInsnNode(ALOAD, 0));
				toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getIDForObject",  injectSnapShotDescriptor, false));
				toInsert.add(new InsnNode(IRETURN));
				toInsert.add(l1);
				toInsert.add(new LineNumberNode(115, l1));
				toInsert.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));

				method.instructions.insertBefore(targetNode, toInsert);

				return;
			}
		}

		//for(MethodNode method : gameDataNode.methods)
		{
			//System.out.println("Biome: " + method.name + " + " + method.desc + " + " + method.signature);
		}

		throw new RuntimeException("OTG is not compatible with this version of Forge.");
	}

	// net.minecraftforge.registries.GameData.injectSnapshot()
	private void transformInjectSnapshot(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "injectSnapshot" : "injectSnapshot";
		String injectSnapShotDescriptor = isObfuscated ? "(Ljava/util/Map;ZZ)Lcom/google/common/collect/Multimap;" : "(Ljava/util/Map;ZZ)Lcom/google/common/collect/Multimap;";
		
		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode targetNode = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					if(instruction.getOpcode() == ALOAD)
					{
						AbstractInsnNode instruction2 = instruction.getNext();
						if(instruction2 instanceof MethodInsnNode && ((MethodInsnNode)instruction2).desc.equals("()Ljava/util/Collection;"))
						{
							AbstractInsnNode instruction3 = instruction2.getNext();
							if(instruction3 instanceof MethodInsnNode && ((MethodInsnNode)instruction3).desc.equals("()Ljava/util/stream/Stream;"))
							{
								AbstractInsnNode instruction4 = instruction3.getNext();
								if(instruction4 instanceof InvokeDynamicInsnNode && ((InvokeDynamicInsnNode)instruction4).desc.equals("()Ljava/util/function/ToIntFunction;"))
								{
									AbstractInsnNode instruction5 = instruction4.getNext();
									if(instruction5 instanceof MethodInsnNode && ((MethodInsnNode)instruction5).desc.equals("(Ljava/util/function/ToIntFunction;)Ljava/util/stream/IntStream;"))
									{
										AbstractInsnNode instruction6 = instruction5.getNext();
										if(instruction6 instanceof MethodInsnNode && ((MethodInsnNode)instruction6).desc.equals("()I"))
										{
											AbstractInsnNode instruction7 = instruction6.getNext();
											if(instruction7.getOpcode() == ISTORE)
											{
												targetNode = instruction;
												break;
											}
										}
									}
								}
							}
						}
					}
				}

				if(targetNode == null)
				{
					throw new RuntimeException("OTG is not compatible with this version of Forge.");
				}

				/*
				Replacing net.minecraftforge.registries.GameData.transformInjectSnapshot:

				int count = missing.values().stream().mapToInt(Map::size).sum();

				mv.visitMethodInsn(INVOKEVIRTUAL, "java/util/LinkedHashMap", "values", "()Ljava/util/Collection;", false);
				mv.visitMethodInsn(INVOKEINTERFACE, "java/util/Collection", "stream", "()Ljava/util/stream/Stream;", true);
				mv.visitInvokeDynamicInsn("applyAsInt", "()Ljava/util/function/ToIntFunction;", new Handle(Opcodes.H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory", "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;"), new Object[]{Type.getType("(Ljava/lang/Object;)I"), new Handle(Opcodes.H_INVOKEINTERFACE, "java/util/Map", "size", "()I"), Type.getType("(Ljava/util/Map;)I")});
				mv.visitMethodInsn(INVOKEINTERFACE, "java/util/stream/Stream", "mapToInt", "(Ljava/util/function/ToIntFunction;)Ljava/util/stream/IntStream;", true);
				mv.visitMethodInsn(INVOKEINTERFACE, "java/util/stream/IntStream", "sum", "()I", true);

				With:

				int count = OTGHooks.countMissingRegistryEntries(missing);

				mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/asm/OTGHooks", "countMissingRegistryEntries", "(Ljava/util/LinkedHashMap;)I", false);
				*/

				AbstractInsnNode removeNode = targetNode.getNext();
				for(int i = 0; i < 5; i++)
				{
					removeNode = removeNode.getNext();
					method.instructions.remove(removeNode.getPrevious());
				}

				InsnList toInsert = new InsnList();
				toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "countMissingRegistryEntries", "(Ljava/util/LinkedHashMap;)I", false));

				method.instructions.insertBefore(removeNode, toInsert);

				return;
			}
		}

		//for(MethodNode method : gameDataNode.methods)
		{
			//System.out.println("Biome: " + method.name + " + " + method.desc + " + " + method.signature);
		}

		throw new RuntimeException("OTG is not compatible with this version of Forge.");
	}
	
	// Gravity settings for players
	// net.minecraft.entity.EntityLivingBase.travel(float strafe, float vertical, float forward)
	private void transformTravel(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "a" : "travel";
		String injectSnapShotDescriptor = isObfuscated ? "(FFF)V" : "(FFF)V";

		String entityLivingBaseObfuscatedClassName = gameDataNode.name;
		
		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode instructionToRemove = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//this.motionY -= 0.08D;

					if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Double && ((Double)((LdcInsnNode)instruction).cst).doubleValue() == 0.08D)
					{
						instructionToRemove = instruction;
						InsnList toInsert = new InsnList();

						toInsert.add(new VarInsnNode(ALOAD, 0));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactor", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
						method.instructions.insertBefore(instructionToRemove, toInsert);
						break;
					}
				}
				if(instructionToRemove != null)
				{
					method.instructions.remove(instructionToRemove);
				} else {
					// Galacticraft inserts getGravityForEntity(this)
					boolean bFound = false;
					for(AbstractInsnNode instruction : method.instructions.toArray())
					{		
						if(instruction.getOpcode() == INVOKESTATIC && ((MethodInsnNode)instruction).name.equals("getGravityForEntity")) // TODO: Will this work in dev environment?
						{
							bFound = true;
							
							// Before:
							// this.motionY -= getGravityForEntity(this);
							/*
								mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactor", "(Lnet/minecraft/entity/Entity;)D", false);
							*/
							
							// After:
							// motionY -= isOTGWorld(entity) ? getGravityFactor1(this) : getGravityForEntity(this);
							/*
								mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "isOTGWorld", "(Lnet/minecraft/entity/Entity;)Z", false);
								Label l83 = new Label();
								mv.visitJumpInsn(IFEQ, l83);
								mv.visitVarInsn(ALOAD, 0);
								mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactor1", "(Lnet/minecraft/entity/Entity;)D", false);
								Label l84 = new Label();
								mv.visitJumpInsn(GOTO, l84);
								mv.visitLabel(l83);
								mv.visitFrame(Opcodes.F_FULL, 8, new Object[] {"net/minecraft/entity/EntityLivingBase", Opcodes.FLOAT, Opcodes.FLOAT, Opcodes.FLOAT, Opcodes.FLOAT, "net/minecraft/util/math/BlockPos$PooledMutableBlockPos", Opcodes.FLOAT, Opcodes.FLOAT}, 2, new Object[] {"net/minecraft/entity/EntityLivingBase", Opcodes.DOUBLE});
								mv.visitVarInsn(ALOAD, 0);
								
								mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactor", "(Lnet/minecraft/entity/Entity;)D", false);
								
								mv.visitLabel(l84);
								mv.visitFrame(Opcodes.F_FULL, 8, new Object[] {"net/minecraft/entity/EntityLivingBase", Opcodes.FLOAT, Opcodes.FLOAT, Opcodes.FLOAT, Opcodes.FLOAT, "net/minecraft/util/math/BlockPos$PooledMutableBlockPos", Opcodes.FLOAT, Opcodes.FLOAT}, 3, new Object[] {"net/minecraft/entity/EntityLivingBase", Opcodes.DOUBLE, Opcodes.DOUBLE});
							*/
							
							InsnList toInsertBefore = new InsnList();
							toInsertBefore.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "isOTGWorld", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)Z" : "(Lnet/minecraft/entity/Entity;)Z", false));
							LabelNode l201 = new LabelNode();							
							toInsertBefore.add(new JumpInsnNode(IFEQ, l201));
							toInsertBefore.add(new VarInsnNode(ALOAD, 0));
							toInsertBefore.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactor", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
							LabelNode l202 = new LabelNode();
							toInsertBefore.add(new JumpInsnNode(GOTO, l202));
							toInsertBefore.add(l201);
							toInsertBefore.add(new FrameNode(Opcodes.F_FULL, 8, new Object[] { isObfuscated ? entityLivingBaseObfuscatedClassName : "net/minecraft/entity/EntityLivingBase", Opcodes.FLOAT, Opcodes.FLOAT, Opcodes.FLOAT, Opcodes.FLOAT, isObfuscated ? this.pooledMutableBlockPosObfuscatedClassName : "net/minecraft/util/math/BlockPos$PooledMutableBlockPos", Opcodes.FLOAT, Opcodes.FLOAT}, 2, new Object[] { isObfuscated ? entityLivingBaseObfuscatedClassName : "net/minecraft/entity/EntityLivingBase", Opcodes.DOUBLE}));
							toInsertBefore.add(new VarInsnNode(ALOAD, 0));
							
							method.instructions.insertBefore(instruction, toInsertBefore);
							
							InsnList toInsertAfter = new InsnList();
							toInsertAfter.add(l202);
							toInsertAfter.add(new FrameNode(Opcodes.F_FULL, 8, new Object[] { isObfuscated ? entityLivingBaseObfuscatedClassName : "net/minecraft/entity/EntityLivingBase", Opcodes.FLOAT, Opcodes.FLOAT, Opcodes.FLOAT, Opcodes.FLOAT, isObfuscated ? this.pooledMutableBlockPosObfuscatedClassName : "net/minecraft/util/math/BlockPos$PooledMutableBlockPos", Opcodes.FLOAT, Opcodes.FLOAT}, 3, new Object[] { isObfuscated ? entityLivingBaseObfuscatedClassName : "net/minecraft/entity/EntityLivingBase", Opcodes.DOUBLE, Opcodes.DOUBLE}));
							
							method.instructions.insertBefore(instruction.getNext(), toInsertAfter);
							
							break;
						}
					}
					if(!bFound)
					{
						System.out.println("OTG-Core could not override net.minecraft.entity.EntityLivingBase.travel, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
					}
				}
				return;
			}
		}

		System.out.println("OTG-Core could not override net.minecraft.entity.EntityLivingBase.travel, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}

	// Gravity settings for minecarts
	// net.minecraft.entity.item.EntityMinecart.onUpdate()
	private void transformOnUpdateMineCart(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "B_" : "onUpdate";
		String injectSnapShotDescriptor = isObfuscated ? "()V" : "()V";

		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode instructionToRemove = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//this.motionY -= 0.03999999910593033D;

					if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Double && ((Double)((LdcInsnNode)instruction).cst).doubleValue() == 0.03999999910593033D)
					{
						instructionToRemove = instruction;
						InsnList toInsert = new InsnList();

						toInsert.add(new VarInsnNode(ALOAD, 0));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorMineCart", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
						method.instructions.insertBefore(instructionToRemove, toInsert);
						break;
					}
				}
				if(instructionToRemove != null)
				{
					method.instructions.remove(instructionToRemove);
				} else {
					System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityMinecart.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
				}
				return;
			}
		}

		System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityMinecart.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}

	// Gravity settings for arrows
	// net.minecraft.entity.projectile.EntityArrow.onUpdate()
	private void transformOnUpdateArrow(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "B_" : "onUpdate";
		String injectSnapShotDescriptor = isObfuscated ? "()V" : "()V";

		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode instructionToRemove = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//this.motionY -= 0.05000000074505806D;

					if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Double && ((Double)((LdcInsnNode)instruction).cst).doubleValue() == 0.05000000074505806D)
					{
						instructionToRemove = instruction;
						InsnList toInsert = new InsnList();

						toInsert.add(new VarInsnNode(ALOAD, 0));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorArrow", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
						method.instructions.insertBefore(instructionToRemove, toInsert);
						break;
					}
				}
				if(instructionToRemove != null)
				{
					method.instructions.remove(instructionToRemove);
				} else {
					System.out.println("OTG-Core could not override net.minecraft.entity.projectile.EntityArrow.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
				}
				return;
			}
		}

		System.out.println("OTG-Core could not override net.minecraft.entity.projectile.EntityArrow.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}

	// net.minecraft.entity.item.EntityBoat.updateMotion()
	private void transformOnUpdateBoat(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "x" : "updateMotion";
		String injectSnapShotDescriptor = isObfuscated ? "()V" : "()V";

		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode instructionToRemove = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//double d1 = this.hasNoGravity() ? 0.0D : -0.03999999910593033D;

					if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Double && ((Double)((LdcInsnNode)instruction).cst).doubleValue() == -0.03999999910593033D)
					{
						instructionToRemove = instruction;
						InsnList toInsert = new InsnList();

						toInsert.add(new VarInsnNode(ALOAD, 0));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorBoat", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
						method.instructions.insertBefore(instructionToRemove, toInsert);
						break;
					}
				}
				if(instructionToRemove != null)
				{
					method.instructions.remove(instructionToRemove);
				} else {
					System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityBoat.updateMotion, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
				}
				return;
			}
		}

		System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityBoat.updateMotion, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}

	// net.minecraft.entity.item.EntityFallingBlock.onUpdate
	private void transformOnUpdateFallingBlock(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "B_" : "onUpdate";
		String injectSnapShotDescriptor = isObfuscated ? "()V" : "()V";

		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode instructionToRemove = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//this.motionY -= 0.03999999910593033D;

					if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Double && ((Double)((LdcInsnNode)instruction).cst).doubleValue() == 0.03999999910593033D)
					{
						instructionToRemove = instruction;
						InsnList toInsert = new InsnList();

						toInsert.add(new VarInsnNode(ALOAD, 0));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorFallingBlock", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
						method.instructions.insertBefore(instructionToRemove, toInsert);
						break;
					}
				}
				if(instructionToRemove != null)
				{
					method.instructions.remove(instructionToRemove);
				} else {
					System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityFallingBlock.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
				}
				return;
			}
		}
		System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityFallingBlock.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}

	// net.minecraft.entity.item.EntityItem.onUpdate
	private void transformOnUpdateItem(ClassNode gameDataNode, boolean isObfuscated)
	{	
		String injectSnapShot = isObfuscated ? "B_" : "onUpdate";
		String injectSnapShotDescriptor = isObfuscated ? "()V" : "()V";

		String entityItemObfuscatedClassName = gameDataNode.name;
		
		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode instructionToRemove = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//this.motionY -= 0.03999999910593033D;

					if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Double && ((Double)((LdcInsnNode)instruction).cst).doubleValue() ==  0.03999999910593033D)
					{
						instructionToRemove = instruction;
						InsnList toInsert = new InsnList();

						toInsert.add(new VarInsnNode(ALOAD, 0));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorItem", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
						method.instructions.insertBefore(instructionToRemove, toInsert);
						break;
					}
				}
				if(instructionToRemove != null)
				{
					method.instructions.remove(instructionToRemove);
				}  else {
					// Galacticraft inserts getGravityForEntity(this)
					boolean bFound = false;
					for(AbstractInsnNode instruction : method.instructions.toArray())
					{		
						if(instruction.getOpcode() == INVOKESTATIC && ((MethodInsnNode)instruction).name.equals("getItemGravity"))
						{
							bFound = true;
							
							// Before:
							// this.motionY -= getItemGravity(this);
							/*
								mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorItem", "(Lnet/minecraft/entity/Entity;)D", false);
							*/
							
							// After:
							// this.motionY -= isOTGWorld(entity) ? getGravityFactorItem(this) : getItemGravity(this);
							/*
								mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "isOTGWorld", "(Lnet/minecraft/entity/Entity;)Z", false);
								Label l83 = new Label();
								mv.visitJumpInsn(IFEQ, l83);
								mv.visitVarInsn(ALOAD, 0);
								mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorItem", "(Lnet/minecraft/entity/Entity;)D", false);
								Label l84 = new Label();
								mv.visitJumpInsn(GOTO, l84);
								mv.visitLabel(l83);
								mv.visitFrame(Opcodes.F_FULL, 4, new Object[] {"net/minecraft/entity/item/EntityItem", Opcodes.DOUBLE, Opcodes.DOUBLE, Opcodes.DOUBLE}, 2, new Object[] {"net/minecraft/entity/item/EntityItem", Opcodes.DOUBLE});
								mv.visitVarInsn(ALOAD, 0);
								
								mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getItemGravity", "(Lnet/minecraft/entity/Entity;)D", false);
								
								mv.visitLabel(l84);
								mv.visitFrame(Opcodes.F_FULL, 4, new Object[] {"net/minecraft/entity/item/EntityItem", Opcodes.DOUBLE, Opcodes.DOUBLE, Opcodes.DOUBLE}, 3, new Object[] {"net/minecraft/entity/item/EntityItem", Opcodes.DOUBLE, Opcodes.DOUBLE});
							*/
							
							InsnList toInsertBefore = new InsnList();
							toInsertBefore.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "isOTGWorld", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)Z" : "(Lnet/minecraft/entity/Entity;)Z", false));
							LabelNode l201 = new LabelNode();							
							toInsertBefore.add(new JumpInsnNode(IFEQ, l201));
							toInsertBefore.add(new VarInsnNode(ALOAD, 0));
							toInsertBefore.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorItem", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
							LabelNode l202 = new LabelNode();
							toInsertBefore.add(new JumpInsnNode(GOTO, l202));
							toInsertBefore.add(l201);
							toInsertBefore.add(new FrameNode(Opcodes.F_FULL, 4, new Object[] { isObfuscated ? entityItemObfuscatedClassName : "net/minecraft/entity/item/EntityItem", Opcodes.DOUBLE, Opcodes.DOUBLE, Opcodes.DOUBLE}, 2, new Object[] { isObfuscated ? entityItemObfuscatedClassName : "net/minecraft/entity/item/EntityItem", Opcodes.DOUBLE}));
							toInsertBefore.add(new VarInsnNode(ALOAD, 0));
							
							method.instructions.insertBefore(instruction, toInsertBefore);
							
							InsnList toInsertAfter = new InsnList();
							toInsertAfter.add(l202);
							toInsertAfter.add(new FrameNode(Opcodes.F_FULL, 4, new Object[] { isObfuscated ? entityItemObfuscatedClassName : "net/minecraft/entity/item/EntityItem", Opcodes.DOUBLE, Opcodes.DOUBLE, Opcodes.DOUBLE}, 3, new Object[] { isObfuscated ? entityItemObfuscatedClassName : "net/minecraft/entity/item/EntityItem", Opcodes.DOUBLE, Opcodes.DOUBLE}));
							
							method.instructions.insertBefore(instruction.getNext(), toInsertAfter);
							
							break;
						}
					}
					if(!bFound)
					{
						System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityItem.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
					}
				}
				return;
			}
		}

		System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityItem.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}

	// net.minecraft.entity.projectile.LlamaSpit.onUpdate
	private void transformOnUpdateLlamaSpit(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "B_" : "onUpdate";
		String injectSnapShotDescriptor = isObfuscated ? "()V" : "()V";

		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode instructionToRemove = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//this.motionY -= 0.05999999865889549D;

					if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Double && ((Double)((LdcInsnNode)instruction).cst).doubleValue() == 0.05999999865889549D)
					{
						instructionToRemove = instruction;
						InsnList toInsert = new InsnList();

						toInsert.add(new VarInsnNode(ALOAD, 0));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorLlamaSpit", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
						method.instructions.insertBefore(instructionToRemove, toInsert);
						break;
					}
				}
				if(instructionToRemove != null)
				{
					method.instructions.remove(instructionToRemove);
				} else {
					System.out.println("OTG-Core could not override net.minecraft.entity.projectile.LlamaSpit.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
				}
				return;
			}
		}

		System.out.println("OTG-Core could not override net.minecraft.entity.projectile.LlamaSpit.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}

	// net.minecraft.entity.projectile.EntityShulkerBullet.onUpdate
	private void transformOnUpdateShulkerBullet(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "B_" : "onUpdate";
		String injectSnapShotDescriptor = isObfuscated ? "()V" : "()V";

		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode instructionToRemove = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//this.motionY -= 0.05000000074505806D;

					if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Double && ((Double)((LdcInsnNode)instruction).cst).doubleValue() == 0.04D)
					{
						instructionToRemove = instruction;
						InsnList toInsert = new InsnList();

						toInsert.add(new VarInsnNode(ALOAD, 0));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorShulkerBullet", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
						method.instructions.insertBefore(instructionToRemove, toInsert);
						break;
					}
				}
				if(instructionToRemove != null)
				{
					method.instructions.remove(instructionToRemove);
				} else {
					System.out.println("OTG-Core could not override net.minecraft.entity.projectile.EntityShulkerBullet, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
				}
				return;
			}
		}

		System.out.println("OTG-Core could not override net.minecraft.entity.projectile.EntityShulkerBullet, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}

	// net.minecraft.entity.projectile.EntityThrowable.getGravityVelocity
	private void transformOnUpdateThrowable(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "j" : "getGravityVelocity";
		String injectSnapShotDescriptor = isObfuscated ? "()F" : "()F";

		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode instructionToRemove = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//return 0.03F;

					if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Float && ((Float)((LdcInsnNode)instruction).cst).floatValue() == 0.03F)
					{
						instructionToRemove = instruction;
						InsnList toInsert = new InsnList();

						toInsert.add(new VarInsnNode(ALOAD, 0));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorThrowable", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)F" : "(Lnet/minecraft/entity/Entity;)F", false));
						method.instructions.insertBefore(instructionToRemove, toInsert);
						break;
					}
				}
				if(instructionToRemove != null)
				{
					method.instructions.remove(instructionToRemove);
				} else {
					System.out.println("OTG-Core could not override net.minecraft.entity.projectile.EntityThrowable.getGravityVelocity, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
				}
				return;
			}
		}

		System.out.println("OTG-Core could not override net.minecraft.entity.projectile.EntityThrowable.getGravityVelocity, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}

	// net.minecraft.entity.item.EntityTntPrimed",
	private void transformOnUpdateTntPrimed(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "B_" : "onUpdate";
		String injectSnapShotDescriptor = isObfuscated ? "()V" : "()V";

		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode instructionToRemove = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//this.motionY -= 0.03999999910593033D;

					if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Double && ((Double)((LdcInsnNode)instruction).cst).doubleValue() == 0.03999999910593033D)
					{
						instructionToRemove = instruction;
						InsnList toInsert = new InsnList();

						toInsert.add(new VarInsnNode(ALOAD, 0));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorTNTPrimed", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
						method.instructions.insertBefore(instructionToRemove, toInsert);
						break;
					}
				}
				if(instructionToRemove != null)
				{
					method.instructions.remove(instructionToRemove);
				} else {
					System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityTntPrimed, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
				}
				return;
			}
		}

		System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityTntPrimed, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}

	// net.minecraft.entity.item.EntityXPOrb.onUpdate
	private void transformOnUpdateXPOrb(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "B_" : "onUpdate";
		String injectSnapShotDescriptor = isObfuscated ? "()V" : "()V";

		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode instructionToRemove = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//this.motionY -= 0.029999999329447746D;

					if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Double && ((Double)((LdcInsnNode)instruction).cst).doubleValue() == 0.029999999329447746D)
					{
						instructionToRemove = instruction;
						InsnList toInsert = new InsnList();

						toInsert.add(new VarInsnNode(ALOAD, 0));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getGravityFactorXPOrb", isObfuscated ? "(L" + this.entityObfuscatedClassName + ";)D" : "(Lnet/minecraft/entity/Entity;)D", false));
						method.instructions.insertBefore(instructionToRemove, toInsert);
						break;
					}
				}
				if(instructionToRemove != null)
				{
					method.instructions.remove(instructionToRemove);
				} else {
					System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityXPOrb.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
				}
				return;
			}
		}

		System.out.println("OTG-Core could not override net.minecraft.entity.item.EntityXPOrb.onUpdate, this may cause problems with OTG dimensions using non-default gravity settings. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}
	
	// Make sure that OTG dimensions get initialised by OTGDimensionManager.initDimension
	// net.minecraftforge.common.DimensionManager.initDimension(int dim)
	private void transformInitDimension(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "initDimension" : "initDimension";
		String injectSnapShotDescriptor = isObfuscated ? "(I)V" : "(I)V";

		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				AbstractInsnNode targetNode = null;
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					if(instruction instanceof LineNumberNode)
					{
						if(targetNode == null)
						{
							targetNode = instruction;
						} else {
							// Inserting 5 new lines before this, so add +5 to all linenumber nodes.
							// TODO: Shouldn't this be done for everything in the class after this method??
							((LineNumberNode)instruction).line += 5;
						}
					}
				}

				if(targetNode == null)
				{
					throw new RuntimeException("OTG is not compatible with this version of Forge.");
				}				
				
				/*
				Inserting at start of net.minecraftforge.common.DimensionManager.initDimension(int dim):
				if(OTGHooks.InitOTGDimension(dim))
				{
					return;
				}
				
				mv.visitVarInsn(ILOAD, 0);
				mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "InitOTGDimension", "(I)Z", false);
				Label l4 = new Label();
				mv.visitJumpInsn(IFEQ, l4);
				Label l5 = new Label();
				mv.visitLabel(l5);
				mv.visitLineNumber(247, l5);
				mv.visitInsn(RETURN);
				mv.visitLabel(l4);
				mv.visitLineNumber(250, l4);
				mv.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
				Inserting 5 lines of code directly below:
				
				mv.visitLineNumber(245, l3);
			 	*/
				
				InsnList toInsert = new InsnList();
				toInsert.add(new VarInsnNode(ILOAD, 0));
							
				toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "initOTGDimension",  "(I)Z", false));
				LabelNode l4 = new LabelNode();
				toInsert.add(new JumpInsnNode(IFEQ, l4));
				LabelNode l5 = new LabelNode();
				toInsert.add(l5);
				toInsert.add(new LineNumberNode(247, l5));
				toInsert.add(new InsnNode(RETURN));
				toInsert.add(l4);
				toInsert.add(new LineNumberNode(250, l5));
				toInsert.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
				
				method.instructions.insertBefore(targetNode, toInsert);

				return;
			}
		}

		throw new RuntimeException("OTG is not compatible with this version of Forge.");
	}
		
	// Allow worldborder per dimension
	private void transformPlayerList(ClassNode gameDataNode, boolean isObfuscated)
	{
		System.out.println("OTG-Core transforming PlayerList.transformPlayerListUpdateTimeAndWeather");
		transformPlayerListUpdateTimeAndWeather(gameDataNode, isObfuscated);
		System.out.println("OTG-Core transforming PlayerList.setPlayerManager");
		transformPlayerListSetPlayerManager(gameDataNode, isObfuscated);
	}

	// net.minecraft.server.management.PlayerList.updateTimeAndWeatherForPlayer
	private void transformPlayerListUpdateTimeAndWeather(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "b" : "updateTimeAndWeatherForPlayer";
		String injectSnapShotDescriptor = isObfuscated ? "(L" + this.entityPlayerMPObfuscatedName + ";L" + this.worldServerObfuscatedName + ";)V" : "(Lnet/minecraft/entity/player/EntityPlayerMP;Lnet/minecraft/world/WorldServer;)V";	
		
		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				// Transforming
				/*
		            WorldBorder worldborder = this.server.worlds[0].getWorldBorder();
				
					Label l0 = new Label();
					mv.visitLabel(l0);
					mv.visitLineNumber(1047, l0);
					mv.visitVarInsn(ALOAD, 0);
					mv.visitFieldInsn(GETFIELD, "net/minecraft/server/management/PlayerList", "server", "Lnet/minecraft/server/MinecraftServer;");
					mv.visitFieldInsn(GETFIELD, "net/minecraft/server/MinecraftServer", "worlds", "[Lnet/minecraft/world/WorldServer;");
					mv.visitInsn(ICONST_0);
					mv.visitInsn(AALOAD);
					mv.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/world/WorldServer", "getWorldBorder", "()Lnet/minecraft/world/border/WorldBorder;", false);
					mv.visitVarInsn(ASTORE, 3);
				*/
				
				// Into
				/*
		        	WorldBorder worldborder = OTGHooks.getWorldBorder(this.server.worlds[0].getWorldBorder(), worldIn);
		        	
					Label l0 = new Label();
					mv.visitLabel(l0);
					mv.visitLineNumber(1047, l0);
					mv.visitVarInsn(ALOAD, 0);
					mv.visitFieldInsn(GETFIELD, "net/minecraft/server/management/PlayerList", "server", "Lnet/minecraft/server/MinecraftServer;");
					mv.visitFieldInsn(GETFIELD, "net/minecraft/server/MinecraftServer", "worlds", "[Lnet/minecraft/world/WorldServer;");
					mv.visitInsn(ICONST_0);
					mv.visitInsn(AALOAD);
					mv.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/world/WorldServer", "getWorldBorder", "()Lnet/minecraft/world/border/WorldBorder;", false);
					mv.visitVarInsn(ALOAD, 2);
					mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getWorldBorder", "(Lnet/minecraft/world/border/WorldBorder;Lnet/minecraft/world/WorldServer;)Lnet/minecraft/world/border/WorldBorder;", false);
					mv.visitVarInsn(ASTORE, 3);
				*/
				
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					//if(instruction.getOpcode() == LDC && ((LdcInsnNode)instruction).cst instanceof Double && ((Double)((LdcInsnNode)instruction).cst).doubleValue() == 0.029999999329447746D)
					if(instruction.getOpcode() == INVOKEVIRTUAL)
					{
						InsnList toInsert = new InsnList();
						
						toInsert.add(new VarInsnNode(ALOAD, 2));
						toInsert.add(new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "getWorldBorder", isObfuscated ? "(L" + this.worldBorderObfuscatedClassName + ";L" + this.worldServerObfuscatedName +";)L" + this.worldBorderObfuscatedClassName + ";" : "(Lnet/minecraft/world/border/WorldBorder;Lnet/minecraft/world/WorldServer;)Lnet/minecraft/world/border/WorldBorder;", false));
						method.instructions.insert(instruction, toInsert);
						break;
					}
				}						
				return;
			}
		}
		System.out.println("OTG-Core could not override net.minecraft.server.management.PlayerList.updateTimeAndWeatherForPlayer, this may cause problems with WorldBorders for OTG dimensions. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
	}

	// net.minecraft.server.management.PlayerList.setPlayerManager
	private void transformPlayerListSetPlayerManager(ClassNode gameDataNode, boolean isObfuscated)
	{
		String injectSnapShot = isObfuscated ? "a" : "setPlayerManager";
		String injectSnapShotDescriptor = isObfuscated ? "([L" + this.worldServerObfuscatedName + ";)V" : "([Lnet/minecraft/world/WorldServer;)V";
		for(MethodNode method : gameDataNode.methods)
		{
			if(method.name.equals(injectSnapShot) && method.desc.equals(injectSnapShotDescriptor))
			{
				// Transforming
		    	// From
		    	/*
		        this.playerDataManager = worldServers[0].getSaveHandler().getPlayerNBTManager();
		        worldServers[0].getWorldBorder().addListener(new IBorderListener()
		        {
		            public void onSizeChanged(WorldBorder border, double newSize)
		            {
		                PlayerList.this.sendPacketToAllPlayers(new SPacketWorldBorder(border, SPacketWorldBorder.Action.SET_SIZE));
		            }
		            public void onTransitionStarted(WorldBorder border, double oldSize, double newSize, long time)
		            {
		                PlayerList.this.sendPacketToAllPlayers(new SPacketWorldBorder(border, SPacketWorldBorder.Action.LERP_SIZE));
		            }
		            public void onCenterChanged(WorldBorder border, double x, double z)
		            {
		                PlayerList.this.sendPacketToAllPlayers(new SPacketWorldBorder(border, SPacketWorldBorder.Action.SET_CENTER));
		            }
		            public void onWarningTimeChanged(WorldBorder border, int newTime)
		            {
		                PlayerList.this.sendPacketToAllPlayers(new SPacketWorldBorder(border, SPacketWorldBorder.Action.SET_WARNING_TIME));
		            }
		            public void onWarningDistanceChanged(WorldBorder border, int newDistance)
		            {
		                PlayerList.this.sendPacketToAllPlayers(new SPacketWorldBorder(border, SPacketWorldBorder.Action.SET_WARNING_BLOCKS));
		            }
		            public void onDamageAmountChanged(WorldBorder border, double newAmount)
		            {
		            }
		            public void onDamageBufferChanged(WorldBorder border, double newSize)
		            {
		            }
		        });
		 
		    	mv = cw.visitMethod(ACC_PUBLIC, "setPlayerManager", "([Lnet/minecraft/world/WorldServer;)V", null, null);
				mv.visitCode();
				Label l0 = new Label();
				mv.visitLabel(l0);
				mv.visitLineNumber(263, l0);
				mv.visitVarInsn(ALOAD, 0);
				mv.visitVarInsn(ALOAD, 1);
				mv.visitInsn(ICONST_0);
				mv.visitInsn(AALOAD);
				mv.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/world/WorldServer", "getSaveHandler", "()Lnet/minecraft/world/storage/ISaveHandler;", false);
				mv.visitMethodInsn(INVOKEINTERFACE, "net/minecraft/world/storage/ISaveHandler", "getPlayerNBTManager", "()Lnet/minecraft/world/storage/IPlayerFileData;", true);
				mv.visitFieldInsn(PUTFIELD, "net/minecraft/server/management/PlayerList", "playerDataManager", "Lnet/minecraft/world/storage/IPlayerFileData;");		
				Label l1 = new Label();
				mv.visitLabel(l1);
				mv.visitLineNumber(264, l1);				
				mv.visitVarInsn(ALOAD, 1);
				
				mv.visitInsn(ICONST_0);
				mv.visitInsn(AALOAD);
				mv.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/world/WorldServer", "getWorldBorder", "()Lnet/minecraft/world/border/WorldBorder;", false);
				mv.visitTypeInsn(NEW, "net/minecraft/server/management/PlayerList$1");
				mv.visitInsn(DUP);
				mv.visitVarInsn(ALOAD, 0);
				mv.visitMethodInsn(INVOKESPECIAL, "net/minecraft/server/management/PlayerList$1", "<init>", "(Lnet/minecraft/server/management/PlayerList;)V", false);
				mv.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/world/border/WorldBorder", "addListener", "(Lnet/minecraft/world/border/IBorderListener;)V", false);
				
				Label l2 = new Label();
				mv.visitLabel(l2);
				mv.visitLineNumber(293, l2);
				mv.visitInsn(RETURN);
				Label l3 = new Label();
				mv.visitLabel(l3);
				mv.visitLocalVariable("this", "Lnet/minecraft/server/management/PlayerList;", null, l0, l3, 0);
				mv.visitLocalVariable("worldServers", "[Lnet/minecraft/world/WorldServer;", null, l0, l3, 1);
				mv.visitMaxs(4, 2);
				mv.visitEnd();
		    	*/
		    	
		    	// Into
		    	/*
		        this.playerDataManager = worldServers[0].getSaveHandler().getPlayerNBTManager();
		        OTGHooks.setPlayerManager(worldServers);
		        
				mv = cw.visitMethod(ACC_PUBLIC, "setPlayerManager", "([Lnet/minecraft/world/WorldServer;)V", null, null);
				mv.visitCode();
				Label l0 = new Label();
				mv.visitLabel(l0);
				mv.visitLineNumber(261, l0);
				mv.visitVarInsn(ALOAD, 0);
				mv.visitVarInsn(ALOAD, 1);
				mv.visitInsn(ICONST_0);
				mv.visitInsn(AALOAD);
				mv.visitMethodInsn(INVOKEVIRTUAL, "net/minecraft/world/WorldServer", "getSaveHandler", "()Lnet/minecraft/world/storage/ISaveHandler;", false);
				mv.visitMethodInsn(INVOKEINTERFACE, "net/minecraft/world/storage/ISaveHandler", "getPlayerNBTManager", "()Lnet/minecraft/world/storage/IPlayerFileData;", true);
				mv.visitFieldInsn(PUTFIELD, "com/pg85/otg/forge/asm/OTGHooks", "playerDataManager", "Lnet/minecraft/world/storage/IPlayerFileData;");
				Label l1 = new Label();
				mv.visitLabel(l1);
				mv.visitLineNumber(262, l1);
				mv.visitVarInsn(ALOAD, 1);
				
				mv.visitMethodInsn(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "setPalayerManager", "([Lnet/minecraft/world/WorldServer;)V", false);
				
				Label l2 = new Label();
				mv.visitLabel(l2);
				mv.visitLineNumber(263, l2);
				mv.visitInsn(RETURN);
				Label l3 = new Label();
				mv.visitLabel(l3);
				mv.visitLocalVariable("this", "Lcom/pg85/otg/forge/asm/OTGHooks;", null, l0, l3, 0);
				mv.visitLocalVariable("worldServers", "[Lnet/minecraft/world/WorldServer;", null, l0, l3, 1);
				mv.visitMaxs(3, 2);
				mv.visitEnd();
		    	*/
				
				boolean putFieldFound = false;
				ArrayList<AbstractInsnNode> instructionsToRemove = new ArrayList<AbstractInsnNode>();
				for(AbstractInsnNode instruction : method.instructions.toArray())
				{
					if(instruction.getOpcode() == PUTFIELD)
					{
						putFieldFound = true;
						continue;
					}
					if(putFieldFound && instruction.getOpcode() == ICONST_0)
					{
						// Remove 8 instructions
						for(int i = 0; i < 8; i++)
						{
							instructionsToRemove.add(instruction);
							instruction = instruction.getNext();
						}
						// Verify that label is next instruction
						if(!(instruction instanceof LabelNode) || instructionsToRemove.size() == 0 || !(instruction.getNext() instanceof LineNumberNode))
						{
							System.out.println("OTG-Core could not override net.minecraft.server.management.PlayerList.setPlayerManager, this may cause problems with WorldBorders for OTG dimensions. Either another mod has edited the code, or OTG-Core is not compatible with this version of Forge.");
						} else {
							instruction = instruction.getNext();
							// Removing 29 lines, adding 1.
							// TODO: Shouldn't this be done for everything in the class after this method??
							((LineNumberNode)instruction).line -= 28;
							
							for(AbstractInsnNode instructionToRemove : instructionsToRemove)
							{
								method.instructions.remove(instructionToRemove);
							}
							
							method.instructions.insertBefore(instruction, new VarInsnNode(ALOAD, 1));						
							method.instructions.insertBefore(instruction, new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGHooks", "setPlayerManager", isObfuscated ? "([L" + this.worldServerObfuscatedName + ";)V" : "([Lnet/minecraft/world/WorldServer;)V", false));
						}
						break;
					}
				}
			}
		}
	}

	// Dimension layers

	/**
	 * Patches a class for stacked dimension layers. Frames are kept expanded and
	 * written as they are, so no class has to be loaded to compute them. If a
	 * class can't be patched, it is left as it was and the reason is printed;
	 * layered worlds then lose that one feature.
	 */
	private byte[] transformForLayers(int index, byte[] classBeingTransformed, String transformedName)
	{
		try
		{
			ClassNode classNode = new ClassNode();
			new ClassReader(classBeingTransformed).accept(classNode, ClassReader.EXPAND_FRAMES);
			boolean patched;
			switch(index)
			{
				case FIRST_LAYER_CLASS:
					patched = transformChunkForLayers(classNode);
				break;
				case FIRST_LAYER_CLASS + 1:
					patched = transformWorldServerForLayers(classNode);
				break;
				case FIRST_LAYER_CLASS + 2:
					patched = transformGameRegistryForLayers(classNode);
				break;
				case FIRST_LAYER_CLASS + 3:
					patched = transformWorldForLayers(classNode);
				break;
				default:
					patched = transformChunkPacketForLayers(classNode);
				break;
			}
			if(!patched)
			{
				System.out.println("OTG-Core: could not patch " + transformedName + " for dimension layers, this version of Minecraft or Forge is not supported.");
				return classBeingTransformed;
			}
			System.out.println("OTG-Core transforming: " + transformedName + " : " + classNode.name);
			ClassWriter classWriter = new ClassWriter(ClassWriter.COMPUTE_MAXS);
			classNode.accept(classWriter);
			return classWriter.toByteArray();
		}
		catch(Exception ex)
		{
			System.out.println("OTG-Core: failed to patch " + transformedName + " for dimension layers.");
			ex.printStackTrace();
		}
		return classBeingTransformed;
	}

	// Makes Minecraft.getLimitFramerate pass its result through OTGClientHooks.getLimitFramerate,
	// so OTG's menus aren't held at 30 frames a second:
	//   return OTGClientHooks.getLimitFramerate(<vanilla result>);
	private byte[] transformMinecraftFramerate(byte[] classBeingTransformed)
	{
		try
		{
			ClassNode classNode = new ClassNode();
			new ClassReader(classBeingTransformed).accept(classNode, 0);
			boolean patched = false;
			for(MethodNode method : classNode.methods)
			{
				if(
					!method.desc.equals("()I") ||
					!(method.name.equals("getLimitFramerate") || method.name.equals("func_90020_K") || (method.name.equals("k") && classNode.name.equals("bib")))
				)
				{
					continue;
				}
				for(AbstractInsnNode insn : method.instructions.toArray())
				{
					if(insn.getOpcode() == IRETURN)
					{
						method.instructions.insertBefore(insn, new MethodInsnNode(INVOKESTATIC, "com/pg85/otg/forge/asm/OTGClientHooks", "getLimitFramerate", "(I)I", false));
						patched = true;
					}
				}
				break;
			}
			if(!patched)
			{
				System.out.println("OTG-Core: could not find Minecraft.getLimitFramerate, OTG's menus keep vanilla's frame rate.");
				return classBeingTransformed;
			}
			System.out.println("OTG-Core transforming: net.minecraft.client.Minecraft : " + classNode.name);
			ClassWriter classWriter = new ClassWriter(ClassWriter.COMPUTE_MAXS);
			classNode.accept(classWriter);
			return classWriter.toByteArray();
		}
		catch(Exception ex)
		{
			System.out.println("OTG-Core: failed to patch Minecraft.getLimitFramerate.");
			ex.printStackTrace();
		}
		return classBeingTransformed;
	}

	// Adds IOTGLayeredChunk to Chunk and makes Chunk.getBiome(BlockPos, BiomeProvider) return the
	// biome of the dimension layer at the given y, if there is one:
	//   Object biome = OTGHooks.getLayerBiome(this, pos);
	//   if(biome != null) return (Biome)biome;
	private boolean transformChunkForLayers(ClassNode classNode)
	{
		MethodNode getBiome = null;
		for(MethodNode method : classNode.methods)
		{
			boolean deobfName = method.name.equals("getBiome") || method.name.equals("func_177411_a");
			if(
				(deobfName && method.desc.equals("(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/world/biome/BiomeProvider;)Lnet/minecraft/world/biome/Biome;")) ||
				(method.name.equals("a") && method.desc.equals("(Let;Lanl;)Lanh;"))
			)
			{
				getBiome = method;
				break;
			}
		}
		if(getBiome == null)
		{
			return false;
		}

		String owner = classNode.name;
		String fieldName = "otgLayerBiomes";
		classNode.interfaces.add("com/pg85/otg/forge/asm/excluded/IOTGLayeredChunk");
		classNode.fields.add(new org.objectweb.asm.tree.FieldNode(ACC_PUBLIC, fieldName, "Ljava/lang/Object;", null, null));

		MethodNode getter = new MethodNode(ACC_PUBLIC, "otgGetLayerBiomes", "()Ljava/lang/Object;", null, null);
		getter.instructions.add(new VarInsnNode(ALOAD, 0));
		getter.instructions.add(new FieldInsnNode(GETFIELD, owner, fieldName, "Ljava/lang/Object;"));
		getter.instructions.add(new InsnNode(ARETURN));
		classNode.methods.add(getter);

		MethodNode setter = new MethodNode(ACC_PUBLIC, "otgSetLayerBiomes", "(Ljava/lang/Object;)V", null, null);
		setter.instructions.add(new VarInsnNode(ALOAD, 0));
		setter.instructions.add(new VarInsnNode(ALOAD, 1));
		setter.instructions.add(new FieldInsnNode(PUTFIELD, owner, fieldName, "Ljava/lang/Object;"));
		setter.instructions.add(new InsnNode(RETURN));
		classNode.methods.add(setter);

		org.objectweb.asm.Type[] args = org.objectweb.asm.Type.getArgumentTypes(getBiome.desc);
		String returnType = org.objectweb.asm.Type.getReturnType(getBiome.desc).getInternalName();
		InsnList toInsert = new InsnList();
		toInsert.add(new VarInsnNode(ALOAD, 0));
		toInsert.add(new VarInsnNode(ALOAD, 1));
		toInsert.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "getLayerBiome", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false));
		toInsert.add(new InsnNode(DUP));
		LabelNode noLayerBiome = new LabelNode();
		toInsert.add(new JumpInsnNode(IFNULL, noLayerBiome));
		toInsert.add(new TypeInsnNode(CHECKCAST, returnType));
		toInsert.add(new InsnNode(ARETURN));
		toInsert.add(noLayerBiome);
		toInsert.add(new FrameNode(F_NEW, 3, new Object[] { owner, args[0].getInternalName(), args[1].getInternalName() }, 1, new Object[] { "java/lang/Object" }));
		toInsert.add(new InsnNode(POP));
		getBiome.instructions.insert(toInsert);

		String stateField = "otgLayerState";
		classNode.fields.add(new org.objectweb.asm.tree.FieldNode(ACC_PUBLIC, stateField, "Ljava/lang/Object;", null, null));
		MethodNode stateGetter = new MethodNode(ACC_PUBLIC, "otgGetLayerState", "()Ljava/lang/Object;", null, null);
		stateGetter.instructions.add(new VarInsnNode(ALOAD, 0));
		stateGetter.instructions.add(new FieldInsnNode(GETFIELD, owner, stateField, "Ljava/lang/Object;"));
		stateGetter.instructions.add(new InsnNode(ARETURN));
		classNode.methods.add(stateGetter);
		MethodNode stateSetter = new MethodNode(ACC_PUBLIC, "otgSetLayerState", "(Ljava/lang/Object;)V", null, null);
		stateSetter.instructions.add(new VarInsnNode(ALOAD, 0));
		stateSetter.instructions.add(new VarInsnNode(ALOAD, 1));
		stateSetter.instructions.add(new FieldInsnNode(PUTFIELD, owner, stateField, "Ljava/lang/Object;"));
		stateSetter.instructions.add(new InsnNode(RETURN));
		classNode.methods.add(stateSetter);

		for(MethodNode method : classNode.methods)
		{
			// Chunk.setBlockState(BlockPos, IBlockState): frozen layers can't be changed.
			//   if(OTGHooks.isLayerFrozen(this, pos)) return null;
			if(
				isMethod(method, "setBlockState", "func_177436_a", "a") &&
				(method.desc.equals("(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/IBlockState;)Lnet/minecraft/block/state/IBlockState;") || method.desc.equals("(Let;Lawt;)Lawt;"))
			)
			{
				InsnList insert = new InsnList();
				insert.add(new VarInsnNode(ALOAD, 0));
				insert.add(new VarInsnNode(ALOAD, 1));
				insert.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "isLayerFrozen", "(Ljava/lang/Object;Ljava/lang/Object;)Z", false));
				LabelNode notFrozen = new LabelNode();
				insert.add(new JumpInsnNode(IFEQ, notFrozen));
				insert.add(new InsnNode(ACONST_NULL));
				insert.add(new InsnNode(ARETURN));
				insert.add(notFrozen);
				insert.add(new FrameNode(F_NEW, 3, frameLocals(owner, method.desc, false), 0, new Object[0]));
				insert.add(new InsnNode(NOP));
				method.instructions.insert(insert);
			}
			// Chunk.getPrecipitationHeight(BlockPos): within the layer the camera is in, on the client.
			//   Object height = OTGHooks.getLayerPrecipitationHeight(this, pos);
			//   if(height != null) return (BlockPos)height;
			else if(
				isMethod(method, "getPrecipitationHeight", "func_177440_h", "f") &&
				(method.desc.equals("(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/util/math/BlockPos;") || method.desc.equals("(Let;)Let;"))
			)
			{
				insertObjectHook(method, owner, "getLayerPrecipitationHeight");
			}
			// Chunk.read(PacketBuffer, int, boolean), client only: forget what was worked out from the old blocks.
			//   OTGHooks.onLayerChunkRead(this);
			else if(
				isMethod(method, "read", "func_186033_a", "a") &&
				(method.desc.equals("(Lnet/minecraft/network/PacketBuffer;IZ)V") || method.desc.equals("(Lgy;IZ)V"))
			)
			{
				InsnList insert = new InsnList();
				insert.add(new VarInsnNode(ALOAD, 0));
				insert.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "onLayerChunkRead", "(Ljava/lang/Object;)V", false));
				method.instructions.insert(insert);
			}
		}
		return true;
	}

	private static boolean isMethod(MethodNode method, String mcpName, String srgName, String notchName)
	{
		return method.name.equals(mcpName) || method.name.equals(srgName) || method.name.equals(notchName);
	}

	/** The locals at the start of an instance or static method: the owner (if not static) and the arguments. */
	private static Object[] frameLocals(String owner, String desc, boolean isStatic)
	{
		org.objectweb.asm.Type[] args = org.objectweb.asm.Type.getArgumentTypes(desc);
		ArrayList<Object> locals = new ArrayList<Object>();
		if(!isStatic)
		{
			locals.add(owner);
		}
		for(org.objectweb.asm.Type arg : args)
		{
			switch(arg.getSort())
			{
				case org.objectweb.asm.Type.BOOLEAN:
				case org.objectweb.asm.Type.BYTE:
				case org.objectweb.asm.Type.CHAR:
				case org.objectweb.asm.Type.SHORT:
				case org.objectweb.asm.Type.INT:
					locals.add(INTEGER);
				break;
				case org.objectweb.asm.Type.FLOAT:
					locals.add(FLOAT);
				break;
				case org.objectweb.asm.Type.LONG:
					locals.add(LONG);
				break;
				case org.objectweb.asm.Type.DOUBLE:
					locals.add(DOUBLE);
				break;
				default:
					locals.add(arg.getInternalName());
				break;
			}
		}
		return locals.toArray();
	}

	/**
	 * Inserts at the start of a one-argument instance method returning an object:
	 *   Object result = OTGHooks.hook(this, arg);
	 *   if(result != null) return (ReturnType)result;
	 * A NOP after the frame keeps it apart from a frame the method may have at its start.
	 */
	private static void insertObjectHook(MethodNode method, String owner, String hook)
	{
		String returnType = org.objectweb.asm.Type.getReturnType(method.desc).getInternalName();
		InsnList insert = new InsnList();
		insert.add(new VarInsnNode(ALOAD, 0));
		insert.add(new VarInsnNode(ALOAD, 1));
		insert.add(new MethodInsnNode(INVOKESTATIC, HOOKS, hook, "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false));
		insert.add(new InsnNode(DUP));
		LabelNode noResult = new LabelNode();
		insert.add(new JumpInsnNode(IFNULL, noResult));
		insert.add(new TypeInsnNode(CHECKCAST, returnType));
		insert.add(new InsnNode(ARETURN));
		insert.add(noResult);
		insert.add(new FrameNode(F_NEW, 2, frameLocals(owner, method.desc, false), 1, new Object[] { "java/lang/Object" }));
		insert.add(new InsnNode(POP));
		method.instructions.insert(insert);
	}

	// World.isRainingAt(BlockPos) answers for the layer at the position:
	//   int raining = OTGHooks.layerRainingAt(this, pos);
	//   if(raining >= 0) return raining != 0;
	private boolean transformWorldForLayers(ClassNode classNode)
	{
		for(MethodNode method : classNode.methods)
		{
			if(
				isMethod(method, "isRainingAt", "func_175727_C", "B") &&
				(method.desc.equals("(Lnet/minecraft/util/math/BlockPos;)Z") || method.desc.equals("(Let;)Z"))
			)
			{
				InsnList insert = new InsnList();
				insert.add(new VarInsnNode(ALOAD, 0));
				insert.add(new VarInsnNode(ALOAD, 1));
				insert.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "layerRainingAt", "(Ljava/lang/Object;Ljava/lang/Object;)I", false));
				insert.add(new InsnNode(DUP));
				LabelNode notLayered = new LabelNode();
				insert.add(new JumpInsnNode(IFLT, notLayered));
				insert.add(new InsnNode(IRETURN));
				insert.add(notLayered);
				insert.add(new FrameNode(F_NEW, 2, frameLocals(classNode.name, method.desc, false), 1, new Object[] { INTEGER }));
				insert.add(new InsnNode(POP));
				method.instructions.insert(insert);
				return true;
			}
		}
		return false;
	}

	// SPacketChunkData reads the chunk's sections through OTGHooks.getPacketSections, which leaves
	// out the sections of frozen dimension layers, so players are only sent the layers that are live.
	private boolean transformChunkPacketForLayers(ClassNode classNode)
	{
		boolean patched = false;
		for(MethodNode method : classNode.methods)
		{
			for(AbstractInsnNode instruction : method.instructions.toArray())
			{
				if(instruction.getOpcode() != INVOKEVIRTUAL)
				{
					continue;
				}
				MethodInsnNode call = (MethodInsnNode)instruction;
				boolean deobf = call.owner.equals("net/minecraft/world/chunk/Chunk") &&
					(call.name.equals("getBlockStorageArray") || call.name.equals("func_76587_i")) &&
					call.desc.equals("()[Lnet/minecraft/world/chunk/storage/ExtendedBlockStorage;");
				boolean obf = call.owner.equals("axw") && call.name.equals("h") && call.desc.equals("()[Laxx;");
				if(deobf || obf)
				{
					String arrayType = org.objectweb.asm.Type.getReturnType(call.desc).getInternalName();
					InsnList replacement = new InsnList();
					replacement.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "getPacketSections", "(Ljava/lang/Object;)Ljava/lang/Object;", false));
					replacement.add(new TypeInsnNode(CHECKCAST, arrayType));
					method.instructions.insert(call, replacement);
					method.instructions.remove(call);
					patched = true;
				}
			}
		}
		return patched;
	}

	// The WorldServer constructor registers the new world with DimensionManager. Layer worlds are
	// hidden helper worlds that must not be registered (the server would tick and save them as the
	// dimension they generate), so the call goes through OTGHooks.setWorldFromConstructor.
	private boolean transformWorldServerForLayers(ClassNode classNode)
	{
		boolean patched = false;
		for(MethodNode method : classNode.methods)
		{
			if(!method.name.equals("<init>"))
			{
				continue;
			}
			for(AbstractInsnNode instruction : method.instructions.toArray())
			{
				if(
					instruction.getOpcode() == INVOKESTATIC &&
					((MethodInsnNode)instruction).owner.equals("net/minecraftforge/common/DimensionManager") &&
					((MethodInsnNode)instruction).name.equals("setWorld")
				)
				{
					((MethodInsnNode)instruction).owner = HOOKS;
					((MethodInsnNode)instruction).name = "setWorldFromConstructor";
					patched = true;
				}
			}
		}
		// WorldServer.tick: mobs of stacked worlds are spawned per layer, each with its own mob cap.
		//   entitySpawner.findChunksForSpawning(this, hostile, peaceful, animals)
		// becomes
		//   OTGHooks.findChunksForSpawning(entitySpawner, this, hostile, peaceful, animals)
		boolean spawningPatched = false;
		for(MethodNode method : classNode.methods)
		{
			for(AbstractInsnNode instruction : method.instructions.toArray())
			{
				if(instruction.getOpcode() != INVOKEVIRTUAL)
				{
					continue;
				}
				MethodInsnNode call = (MethodInsnNode)instruction;
				boolean deobf = call.owner.equals("net/minecraft/world/WorldEntitySpawner") &&
					(call.name.equals("findChunksForSpawning") || call.name.equals("func_77192_a")) &&
					call.desc.equals("(Lnet/minecraft/world/WorldServer;ZZZ)I");
				boolean obf = call.owner.equals("anb") && call.name.equals("a") && call.desc.equals("(Loo;ZZZ)I");
				if(deobf || obf)
				{
					method.instructions.set(call, new MethodInsnNode(INVOKESTATIC, HOOKS, "findChunksForSpawning", "(Ljava/lang/Object;Ljava/lang/Object;ZZZ)I", false));
					spawningPatched = true;
				}
			}
		}
		if(patched && !spawningPatched)
		{
			System.out.println("OTG-Core: could not patch mob spawning for dimension layers; layers share the world's mob cap.");
		}
		return patched;
	}

	// Mod world generators (ores and such) run once per layer, in that layer's own world, instead of
	// once for the whole column:
	//   if(OTGHooks.generateLayeredModWorld(chunkX, chunkZ, world, chunkGenerator, chunkProvider)) return;
	private boolean transformGameRegistryForLayers(ClassNode classNode)
	{
		for(MethodNode method : classNode.methods)
		{
			if(!method.name.equals("generateWorld") || (method.access & ACC_STATIC) == 0)
			{
				continue;
			}
			org.objectweb.asm.Type[] args = org.objectweb.asm.Type.getArgumentTypes(method.desc);
			if(
				args.length != 5 || 
				args[0].getSort() != org.objectweb.asm.Type.INT || 
				args[1].getSort() != org.objectweb.asm.Type.INT
			)
			{
				continue;
			}
			InsnList toInsert = new InsnList();
			toInsert.add(new VarInsnNode(ILOAD, 0));
			toInsert.add(new VarInsnNode(ILOAD, 1));
			toInsert.add(new VarInsnNode(ALOAD, 2));
			toInsert.add(new VarInsnNode(ALOAD, 3));
			toInsert.add(new VarInsnNode(ALOAD, 4));
			toInsert.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "generateLayeredModWorld", "(IILjava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Z", false));
			LabelNode notLayered = new LabelNode();
			toInsert.add(new JumpInsnNode(IFEQ, notLayered));
			toInsert.add(new InsnNode(RETURN));
			toInsert.add(notLayered);
			toInsert.add(new FrameNode(F_NEW, 5, new Object[] { INTEGER, INTEGER, args[2].getInternalName(), args[3].getInternalName(), args[4].getInternalName() }, 0, new Object[0]));
			method.instructions.insert(toInsert);
			return true;
		}
		return false;
	}
}
