package dev.real.life;

import java.util.List;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class LifeItems {
    private LifeItems() {}

    static final class Waterskin extends Item {
        private static final int CAPACITY = 4;
        Waterskin(Properties properties) { super(properties); }

        @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            int drinks = stack.getOrDefault(RealLife.DRINKS.get(),0);
            var hit = getPlayerPOVHitResult(level,player,ClipContext.Fluid.SOURCE_ONLY);
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                var fluid = level.getFluidState(hit.getBlockPos());
                if (fluid.isSource() && fluid.is(FluidTags.WATER)) {
                    if (!level.isClientSide && drinks < CAPACITY && player.mayInteract(level,hit.getBlockPos())) {
                        stack.set(RealLife.DRINKS.get(),CAPACITY);
                        level.playSound(null,player.blockPosition(),SoundEvents.BOTTLE_FILL,SoundSource.PLAYERS,0.7f,1);
                        LifeService.tell(player,"filled");
                    }
                    return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
                }
            }
            if (drinks == 0) {
                if (!level.isClientSide) LifeService.tell(player,"empty");
                return InteractionResultHolder.fail(stack);
            }
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }

        @Override public int getUseDuration(ItemStack stack,LivingEntity user) { return 24; }
        @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.DRINK; }

        @Override public ItemStack finishUsingItem(ItemStack stack,Level level,LivingEntity user) {
            int drinks = stack.getOrDefault(RealLife.DRINKS.get(),0);
            if (user instanceof ServerPlayer player && drinks > 0) {
                if (!player.getAbilities().instabuild) stack.set(RealLife.DRINKS.get(),drinks-1);
                LifeService.drank(player,0.25);
            }
            return stack;
        }

        @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> tooltip,TooltipFlag flags) {
            tooltip.add(Component.translatable("real_life.waterskin_tooltip",stack.getOrDefault(RealLife.DRINKS.get(),0)));
        }
    }

    static final class Towel extends Item {
        Towel(Properties properties) { super(properties); }
        @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer server) {
                LifeService.cool(server);
                if (!player.getAbilities().instabuild) stack.shrink(1);
                LifeService.tell(player,"cooling");
            }
            return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
        }
    }

    static final class ChamberPot extends Block {
        private static final MapCodec<ChamberPot> CODEC = simpleCodec(ChamberPot::new);
        private static final VoxelShape OUTLINE = box(3,0,3,13,9,13);
        ChamberPot(Properties properties) { super(properties); }
        @Override protected MapCodec<ChamberPot> codec() { return CODEC; }
        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) { return OUTLINE; }

        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
            if (player instanceof ServerPlayer server && level instanceof ServerLevel world) {
                boolean success = LifeService.relieve(server);
                if (success) world.sendParticles(ParticleTypes.SPLASH,pos.getX()+0.5,pos.getY()+0.5,pos.getZ()+0.5,5,0.1,0.1,0.1,0.02);
                LifeService.tell(player,success ? "relieved" : "no_need");
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
