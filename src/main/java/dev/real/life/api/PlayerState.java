package dev.real.life.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Immutable snapshot of a player's physiology. Temperature uses Kelvin and wetness uses a 0–1 fraction. */
public record PlayerState(
        double bodyWaterL,
        double energyKcal,
        double coreTemperatureK,
        double fatigue,
        double bladder,
        double bowel,
        double wetness,
        int nauseaSeconds,
        int awakeSeconds
) {
    public static final double MAX_WATER_L = 5.0;
    public static final double MAX_ENERGY_KCAL = 3000.0;
    public static final double NORMAL_TEMPERATURE_K = 310.15;
    public static final PlayerState INITIAL = new PlayerState(
            MAX_WATER_L, MAX_ENERGY_KCAL, NORMAL_TEMPERATURE_K, 0, 0, 0, 0, 0, 0);

    private static final int DATA_VERSION = 1;
    private static final Codec<Integer> VERSION_CODEC = Codec.INT.validate(version ->
            version >= 0 && version <= DATA_VERSION
                    ? DataResult.success(version)
                    : DataResult.error(() -> "Unsupported real_life player state data_version " + version));

    public static final Codec<PlayerState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            VERSION_CODEC.optionalFieldOf("data_version", 0).forGetter(state -> DATA_VERSION),
            Codec.DOUBLE.fieldOf("body_water_l").forGetter(PlayerState::bodyWaterL),
            Codec.DOUBLE.fieldOf("energy_kcal").forGetter(PlayerState::energyKcal),
            Codec.DOUBLE.fieldOf("core_temperature_k").forGetter(PlayerState::coreTemperatureK),
            Codec.DOUBLE.fieldOf("fatigue").forGetter(PlayerState::fatigue),
            Codec.DOUBLE.fieldOf("bladder").forGetter(PlayerState::bladder),
            Codec.DOUBLE.fieldOf("bowel").forGetter(PlayerState::bowel),
            Codec.DOUBLE.fieldOf("wetness").forGetter(PlayerState::wetness),
            Codec.INT.fieldOf("nausea_seconds").forGetter(PlayerState::nauseaSeconds),
            Codec.INT.fieldOf("awake_seconds").forGetter(PlayerState::awakeSeconds)
    ).apply(instance, (version, bodyWaterL, energyKcal, coreTemperatureK, fatigue, bladder, bowel,
            wetness, nauseaSeconds, awakeSeconds) -> new PlayerState(bodyWaterL, energyKcal,
            coreTemperatureK, fatigue, bladder, bowel, wetness, nauseaSeconds, awakeSeconds)));

    public PlayerState {
        bodyWaterL = Math.clamp(Double.isNaN(bodyWaterL) ? MAX_WATER_L : bodyWaterL, 0, MAX_WATER_L);
        energyKcal = Math.clamp(Double.isNaN(energyKcal) ? MAX_ENERGY_KCAL : energyKcal, 0, MAX_ENERGY_KCAL);
        coreTemperatureK = Math.clamp(Double.isNaN(coreTemperatureK) ? NORMAL_TEMPERATURE_K : coreTemperatureK,
                298.15, 318.15);
        fatigue = fraction(fatigue);
        bladder = fraction(bladder);
        bowel = fraction(bowel);
        wetness = fraction(wetness);
        nauseaSeconds = Math.max(0, nauseaSeconds);
        awakeSeconds = Math.max(0, awakeSeconds);
    }

    private static double fraction(double value) {
        return Math.clamp(Double.isNaN(value) ? 0 : value, 0, 1);
    }
}
