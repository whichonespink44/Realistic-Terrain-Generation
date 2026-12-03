package com.whichonespink.rtg.decoration.feature.ore.mixin;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Replaces recognised native ore callback and iterator allocation sites with reusable section helpers.
 * OreWorkMixin triggers the bytecode changes, while OreSectionWorkMixin gives each section-access
 * instance its helper.
 *
 * <p>Matching is deliberately narrow. Callback replacement checks the method-reference signature, and
 * iterator replacement also checks the target-list field and initialized section owner. Unrecognised
 * sites keep their native instructions.
 *
 * <p>The rtg.disableOreWorkReuse system property disables this mixin group at startup. It doesn't
 * control RTG's deposit restrictions.
 */
public final class OreOptimizationPlugin implements IMixinConfigPlugin {

    private boolean enabled;

    @Override
    public void onLoad(String mixinPackage) {

        enabled = !Boolean.getBoolean("rtg.disableOreWorkReuse");
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {

        return enabled;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo info) {

        if (!mixinClassName.endsWith("OreWorkMixin")) {
            return;
        }

        int replaced = 0;
        int iterators = 0;
        for (MethodNode method : targetClass.methods) {
            if (!method.name.equals("doPlace")) {
                continue;
            }

            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof InvokeDynamicInsnNode dynamic)
                    || !dynamic.desc.equals(
                    "(Lnet/minecraft/world/level/chunk/BulkSectionAccess;)Ljava/util/function/Function;")
                    || !dynamic.name.equals("apply")
                    || !dynamic.bsm.getName().equals("metafactory")
                    || !dynamic.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")
                    || dynamic.bsmArgs.length != 3 || !(dynamic.bsmArgs[1] instanceof Handle handle)
                    || handle.getTag() != Opcodes.H_INVOKEVIRTUAL
                    || !handle.getOwner().equals("net/minecraft/world/level/chunk/BulkSectionAccess")
                    || !handle.getName().equals("getBlockState")
                    || !handle.getDesc().equals(
                    "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;")) {
                    continue;
                }

                VarInsnNode receiver = receiver(dynamic);
                if (receiver != null) {
                    iterators += reuseIterator(method, receiver.var);
                }

                // Keep the native null check, argument evaluation and placement loop intact.
                method.instructions.set(dynamic, new MethodInsnNode(Opcodes.INVOKESTATIC,
                    "com/whichonespink/rtg/decoration/feature/ore/OreSectionAccess", "lookup", dynamic.desc, false));
                replaced++;
            }
        }

        LoggerFactory.getLogger("rtg").info("Ore helper sites reused: lookup={}, iterator={}", replaced, iterators);
    }

    private static AbstractInsnNode previousInstruction(AbstractInsnNode node) {

        AbstractInsnNode previous = node.getPrevious();
        while (previous != null && previous.getOpcode() < 0) {
            previous = previous.getPrevious();
        }

        return previous;
    }

    private static VarInsnNode receiver(InvokeDynamicInsnNode factory) {

        AbstractInsnNode pop = previousInstruction(factory);
        if (pop == null || pop.getOpcode() != Opcodes.POP) {
            return null;
        }

        AbstractInsnNode check = previousInstruction(pop);
        if (!(check instanceof MethodInsnNode method) || method.getOpcode() != Opcodes.INVOKESTATIC
            || !method.owner.equals("java/util/Objects") || !method.name.equals("requireNonNull")
            || !method.desc.equals("(Ljava/lang/Object;)Ljava/lang/Object;")) {
            return null;
        }

        AbstractInsnNode duplicate = previousInstruction(check);
        if (duplicate == null || duplicate.getOpcode() != Opcodes.DUP) {
            return null;
        }

        AbstractInsnNode load = previousInstruction(duplicate);
        if (load instanceof VarInsnNode variable && load.getOpcode() == Opcodes.ALOAD) {
            return variable;
        }

        return null;
    }

    private static int reuseIterator(MethodNode method, int sectionsLocal) {

        MethodInsnNode iterator = null;
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEINTERFACE
                && call.owner.equals("java/util/List") && call.name.equals("iterator")
                && call.desc.equals("()Ljava/util/Iterator;")) {
                if (iterator != null) {
                    return 0;
                }

                iterator = call;
            }
        }

        // Only the native target-list loop and its already initialized section owner qualify.
        if (iterator == null) {
            return 0;
        }

        AbstractInsnNode source = previousInstruction(iterator);
        if (!(source instanceof FieldInsnNode field)
            || field.getOpcode() != Opcodes.GETFIELD
            || !field.owner.equals("net/minecraft/world/level/levelgen/feature/configurations/OreConfiguration")
            || !field.name.equals("targetStates") || !field.desc.equals("Ljava/util/List;")) {
            return 0;
        }

        boolean initialized = false;
        for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != iterator;
             instruction = instruction.getNext()) {
            if (instruction instanceof VarInsnNode variable && variable.var == sectionsLocal
                && variable.getOpcode() == Opcodes.ASTORE) {
                AbstractInsnNode creation = previousInstruction(variable);
                if (!(creation instanceof MethodInsnNode constructor)
                    || constructor.getOpcode() != Opcodes.INVOKESPECIAL
                    || !constructor.owner.equals("net/minecraft/world/level/chunk/BulkSectionAccess")
                    || !constructor.name.equals("<init>")
                    || !constructor.desc.equals("(Lnet/minecraft/world/level/LevelAccessor;)V")) {
                    return 0;
                }

                initialized = true;
            }
        }

        if (!initialized) {
            return 0;
        }

        method.instructions.insertBefore(iterator, new VarInsnNode(Opcodes.ALOAD, sectionsLocal));
        method.instructions.set(iterator, new MethodInsnNode(Opcodes.INVOKESTATIC,
            "com/whichonespink/rtg/decoration/feature/ore/OreSectionAccess", "targets",
            "(Ljava/util/List;Lnet/minecraft/world/level/chunk/BulkSectionAccess;)Ljava/util/Iterator;", false));
        method.maxStack++;
        return 1;
    }

    @Override
    public String getRefMapperConfig() {

        return null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {

    }

    @Override
    public List<String> getMixins() {

        return null;
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo info) {

    }
}
