package com.suwako.creategluelatethannever.mixin;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SchematicannonBlockEntity.class, remap = false)
public abstract class SchematicannonMixin {
    @Shadow protected abstract void launchBlock(BlockPos target, ItemStack icon, BlockState state, CompoundTag data);

    // The schematic preview never ticks. Resolve the chain here, after rotation and
    // cropping, before Create uses (length - 1) to compute the other pulley.
    @Inject(method = "launchBlockOrBelt", at = @At("HEAD"), cancellable = true)
    private void gltn$checkBelt(BlockPos target, ItemStack icon, BlockState state, BlockEntity be, CallbackInfo ci) {
        if (!(be instanceof BeltBlockEntity belt) || !AllBlocks.BELT.has(state)
                || !AllBlocks.BELT.has(SchematicannonBlockEntity.stripBeltIfNotLast(state))) return;
        int length = gltn$length(belt, target, state);
        if (length >= 2) {
            belt.beltLength = length;
            return;
        }
        // A cut chain has no valid second endpoint. Use Create's normal shaft fallback.
        launchBlock(target, icon, SchematicannonBlockEntity.stripBeltIfNotLast(
                state.setValue(BeltBlock.PART, BeltPart.PULLEY)), null);
        ci.cancel();
    }

    @Unique
    private static int gltn$length(BeltBlockEntity belt, BlockPos pos, BlockState end) {
        boolean forward = end.getValue(BeltBlock.PART) == BeltPart.START;
        BeltPart other = forward ? BeltPart.END : BeltPart.START;
        // Match Create's belt traversal limit. Only follow a straight, contiguous chain.
        for (int length = 2; length <= 1000; length++) {
            pos = BeltBlock.nextSegmentPosition(end, pos, forward);
            var segment = belt.getLevel().getBlockState(pos);
            if (!AllBlocks.BELT.has(segment)
                    || segment.getValue(BeltBlock.SLOPE) != end.getValue(BeltBlock.SLOPE)
                    || segment.getValue(BeltBlock.HORIZONTAL_FACING) != end.getValue(BeltBlock.HORIZONTAL_FACING))
                return 0;
            var part = segment.getValue(BeltBlock.PART);
            if (part == other) return length;
            if (part == end.getValue(BeltBlock.PART)) return 0;
        }
        return 0;
    }
}
