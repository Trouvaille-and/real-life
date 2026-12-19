package dev.real.life;

import dev.real.life.api.LifeApi;
import dev.real.life.api.Need;
import dev.real.life.api.PlayerState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.Blocks;

public final class LifeService {
    private static final ResourceLocation FATIGUE = id("fatigue");
    private static final ResourceLocation COLD = id("cold");
    private static final List<Item> RAW = List.of(Items.BEEF,Items.PORKCHOP,Items.CHICKEN,Items.MUTTON,Items.RABBIT,Items.COD,Items.SALMON);
    private record Climate(String id,int priority,LifeApi.ClimateProvider provider) {}
    private static volatile List<Climate> climates = List.of();
    public static volatile LifeApi.ClothingProvider clothing;
    public static volatile Predicate<ItemStack> foodRisk;
    public static volatile java.util.function.ToDoubleFunction<ServerPlayer> fever;

    public static void addBodyHeatK(ServerPlayer player,double deltaK) {
        if (!Double.isFinite(deltaK)) return;
        update(player,withCoreHeat(state(player),deltaK));
    }

    private static PlayerState withCoreHeat(PlayerState state,double deltaK) {
        return new PlayerState(state.bodyWaterL(),state.energyKcal(),state.coreTemperatureK()+deltaK,state.fatigue(),
                state.bladder(),state.bowel(),state.wetness(),state.nauseaSeconds(),state.awakeSeconds());
    }

    private LifeService() {}
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(RealLife.ID,path); }

    public static PlayerState state(Player player) { return player.getData(RealLife.STATE.get()); }
    private static void update(ServerPlayer player,PlayerState next) {
        if (!next.equals(state(player))) player.setData(RealLife.STATE.get(),next);
    }

    public static void addNeed(Player player,Need need,double amount) {
        if (player instanceof ServerPlayer server && Double.isFinite(amount)) update(server,LifeModel.addNeed(state(player),need,amount));
    }

    public static void wet(Player player,double amount) {
        if (player instanceof ServerPlayer server && Double.isFinite(amount)) update(server,LifeModel.wet(state(player),amount));
    }

    static void drank(ServerPlayer player,double liters) {
        update(player,LifeModel.addNeed(LifeModel.addNeed(state(player),Need.WATER,liters),Need.BLADDER,liters/2));
    }

    static boolean relieve(ServerPlayer player) {
        PlayerState state = state(player);
        if (state.bladder() < 0.08 && state.bowel() < 0.08) return false;
        update(player,LifeModel.relieve(state));
        return true;
    }

    static void cool(ServerPlayer player) {
        PlayerState s = state(player);
        double cooler = Math.max(309.65,s.coreTemperatureK()-0.28);
        double temperature = Math.min(s.coreTemperatureK(),cooler);
        update(player,LifeModel.wet(new PlayerState(s.bodyWaterL(),s.energyKcal(),temperature,s.fatigue(),s.bladder(),
                s.bowel(),s.wetness(),s.nauseaSeconds(),s.awakeSeconds()),0.12));
    }

    static void rested(ServerPlayer player,int ticksSlept) {
        if (ticksSlept > 0) update(player,LifeModel.rested(state(player),ticksSlept));
    }

    static void ate(ServerPlayer player,ItemStack stack) {
        if (stack.is(Items.POTION) && stack.getOrDefault(DataComponents.POTION_CONTENTS,PotionContents.EMPTY).is(Potions.WATER)) {
            drank(player,0.25);
            return;
        }
        var nutrition = stack.get(DataComponents.FOOD);
        if (nutrition == null) return;
        var source = foodRisk;
        boolean risky = !RealLife.lenient() && (source == null ? RAW.contains(stack.getItem()) : source.test(stack));
        update(player,LifeModel.eat(state(player),nutrition.nutrition()*80.0,risky));
        if (risky) player.addEffect(new MobEffectInstance(MobEffects.CONFUSION,200,0,false,false));
    }

    public static synchronized void registerClimate(String id,int priority,LifeApi.ClimateProvider provider) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(provider);
        var next = new ArrayList<>(climates);
        next.removeIf(existing -> existing.id.equals(id));
        next.add(new Climate(id,priority,provider));
        next.sort(Comparator.comparingInt(Climate::priority).reversed().thenComparing(Climate::id));
        climates = List.copyOf(next);
    }

    private static double ambient(ServerPlayer player) {
        for (Climate entry : climates) {
            double kelvin = entry.provider.ambientK(player);
            if (Double.isFinite(kelvin) && kelvin > 0) return Math.clamp(kelvin,170,400);
        }
        ServerLevel level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        double celsius = 10 + (level.getBiome(pos).value().getBaseTemperature()-0.35)*28;
        if (level.isRainingAt(pos.above())) celsius -= 4;
        if (player.isInWater()) celsius -= 8;
        if (!level.canSeeSky(pos.above())) celsius += 3;
        double heat = 0;
        for (BlockPos spot : BlockPos.withinManhattan(pos,3,3,3)) {
            double distance = spot.distSqr(pos);
            if (distance > 9 || !level.hasChunkAt(spot)) continue;
            var block = level.getBlockState(spot);
            if (CampfireBlock.isLitCampfire(block) || block.is(Blocks.FIRE)) heat = Math.max(heat,40-3*distance);
        }
        return Math.clamp(celsius+heat+273.15,220,360);
    }

    private static LifeApi.Clothing clothing(ServerPlayer player) {
        var provider = clothing;
        LifeApi.Clothing sample = provider == null ? null : provider.sample(player);
        if (sample != null && Double.isFinite(sample.insulation()) && Double.isFinite(sample.wetness())) {
            return new LifeApi.Clothing(Math.clamp(sample.insulation(),0,20),Math.clamp(sample.wetness(),0,1));
        }
        int pieces = 0;
        for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))
            if (!player.getItemBySlot(slot).isEmpty()) pieces++;
        return new LifeApi.Clothing(pieces*0.9,0);
    }

    static void tick(ServerPlayer player) {
        if (player.isSpectator() || player.getAbilities().instabuild || !player.isAlive()) return;
        var set = clothing(player);
        double activity = player.isSprinting() || player.isSwimming() ? 1
                : Math.min(0.55,player.getDeltaMovement().horizontalDistance()*2);
        boolean soaked = player.isInWater();
        var before = state(player);
        if (!soaked && player.serverLevel().isRainingAt(player.blockPosition().above())) before = LifeModel.wet(before,0.018);
        var step = LifeModel.step(before,new LifeModel.Environment(ambient(player),set.insulation()/10,set.wetness(),activity,player.isSleeping(),soaked));
        boolean lenient = RealLife.lenient();
        PlayerState next = step.state();
        var currentFever = fever;
        if (currentFever != null) {
            double offset = currentFever.applyAsDouble(player);
            if (Double.isFinite(offset) && offset > 0)
                next = withCoreHeat(next,Math.min(2,offset)*-Math.expm1(-1.0/36));
        }
        if (lenient) next = new PlayerState(next.bodyWaterL(),before.energyKcal(),next.coreTemperatureK(),0,0,0,
                next.wetness(),0,0);
        update(player,next);
        adjust(player,Attributes.BLOCK_BREAK_SPEED,FATIGUE,lenient ? 0 : -0.3*next.fatigue());
        adjust(player,Attributes.MOVEMENT_SPEED,COLD,next.coreTemperatureK()<308.25 ? -0.2 : 0);
        if (!lenient && step.vomited()) {
            player.getFoodData().setFoodLevel(Math.max(0,player.getFoodData().getFoodLevel()-3));
            player.hurt(player.damageSources().generic(),1);
            player.serverLevel().sendParticles(ParticleTypes.SPLASH,player.getX(),player.getEyeY()-0.25,player.getZ(),10,0.3,0.2,0.3,0.04);
            tell(player,"vomit");
        }
        if (!lenient && step.accident()) tell(player,"accident");
        if (step.cold() && player.tickCount%80==0) player.addEffect(new MobEffectInstance(MobEffects.DARKNESS,90,0,false,false));
        if (step.overheated() && player.tickCount%100==0) player.addEffect(new MobEffectInstance(MobEffects.CONFUSION,110,0,false,false));
        if (player.tickCount%100==0) {
            if (next.coreTemperatureK()<308.25) player.hurt(player.damageSources().freeze(),1);
            else if (step.overheated()) player.hurt(player.damageSources().onFire(),1);
            else if (step.dehydrated() || !lenient && next.energyKcal()<=0) player.hurt(player.damageSources().starve(),1);
        }
    }

    private static void adjust(ServerPlayer player,Holder<Attribute> attribute,ResourceLocation id,double amount) {
        var instance = player.getAttribute(attribute);
        if (instance == null) return;
        var old = instance.getModifier(id);
        if (old != null && old.amount()==amount || old == null && amount==0) return;
        instance.removeModifier(id);
        if (amount != 0) instance.addTransientModifier(new AttributeModifier(id,amount,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    static void tell(Player player,String key) { player.displayClientMessage(Component.translatable("real_life."+key),true); }
}
