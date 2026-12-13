package dev.real.life;

import dev.real.life.api.Need;
import dev.real.life.api.PlayerState;

/** One-second physiology simulation shared by the standalone game rules and their tests. */
public final class LifeModel {
    public static final double SHIVER_TEMPERATURE_K = 309.25;
    public static final double SWEAT_TEMPERATURE_K = 310.35;
    public static final double COLD_TEMPERATURE_K = 308.25;
    public static final double HOT_TEMPERATURE_K = 311.15;
    public static final double DEHYDRATION_WATER_L = 1.0;

    private static final int GAME_DAY_SECONDS = 86_400;
    private static final int DAYLIGHT_SPEEDUP = 72;
    private static final double DAY_SECONDS = GAME_DAY_SECONDS / (double) DAYLIGHT_SPEEDUP;
    private static final double AWAKE_FATIGUE_SECONDS = 2 * DAY_SECONDS;
    private static final double SLEEP_RECOVERY_TICKS = DAY_SECONDS / 3 * 20;
    private static final double TEMPERATURE_RESPONSE = -Math.expm1(-1.0 / 36);
    private static final double COMFORTABLE_AMBIENT_K = 293.15;
    private static final double WATER_PER_SECOND = 2.5 / DAY_SECONDS;
    private static final double ENERGY_PER_SECOND = 2000 / DAY_SECONDS;
    private static final double BLADDER_PER_SECOND = 3 / DAY_SECONDS;
    private static final double BOWEL_PER_SECOND = 1 / (1.5 * DAY_SECONDS);
    private static final int NAUSEA_DELAY_SECONDS = 12;
    private static final double FULL_NEED = 1 - 1.0e-12;

    private LifeModel() {
    }

    /** Effective ambient temperature includes local heat sources. Insulation and activity range from 0 to 1. */
    public record Environment(double ambientK, double insulation, double clothingWetness, double activity,
                              boolean sleeping, boolean immersed) {
        public Environment {
            ambientK = Double.isFinite(ambientK) && ambientK > 0 ? ambientK : COMFORTABLE_AMBIENT_K;
            insulation = fraction(insulation);
            clothingWetness = fraction(clothingWetness);
            activity = fraction(activity);
        }

        private static double fraction(double value) {
            return Math.clamp(Double.isNaN(value) ? 0 : value, 0, 1);
        }
    }

    public record Step(PlayerState state, boolean vomited, boolean accident, boolean cold,
                       boolean overheated, boolean dehydrated) {
    }

    public static Step step(PlayerState state, Environment environment) {
        double wetness = environment.immersed() ? 1 : state.wetness();
        double exposureWetness = Math.max(wetness, environment.clothingWetness());
        double effectiveInsulation = environment.insulation() * (1 - 0.8 * exposureWetness);
        double activity = environment.sleeping() ? 0 : environment.activity();

        // A resting player maintains normal core temperature at the comfortable ambient temperature.
        double ambientDifference = environment.ambientK() - COMFORTABLE_AMBIENT_K;
        double coldExposure = Math.min(0, ambientDifference) * (1 - 0.8 * effectiveInsulation)
                - 8 * exposureWetness;
        double targetK = PlayerState.NORMAL_TEMPERATURE_K + 0.10 * (coldExposure + Math.max(0, ambientDifference))
                + 0.25 * effectiveInsulation + 0.4 * activity;
        double coreK = state.coreTemperatureK() + TEMPERATURE_RESPONSE * (targetK - state.coreTemperatureK());
        double sweat = Math.max(0, coreK - SWEAT_TEMPERATURE_K);
        double shivering = Math.max(0, SHIVER_TEMPERATURE_K - coreK);

        double water = state.bodyWaterL() - WATER_PER_SECOND * (1 + 1.5 * activity) - 0.0008 * sweat;
        double energy = state.energyKcal() - ENERGY_PER_SECOND * (1 + 0.4 * activity) - 0.75 * shivering;
        if (!environment.immersed()) {
            wetness += 0.004 * sweat - 0.0015;
        }

        double bladder = state.bladder() + BLADDER_PER_SECOND;
        double bowel = state.bowel() + BOWEL_PER_SECOND;
        boolean bladderAccident = bladder >= FULL_NEED;
        boolean bowelAccident = bowel >= FULL_NEED;
        if (bladderAccident) {
            bladder = 0;
            water -= 0.15;
        }
        if (bowelAccident) {
            bowel = 0;
            water -= 0.05;
        }

        boolean vomited = state.nauseaSeconds() == 1;
        if (vomited) {
            water -= 0.35;
            energy -= 400;
        }

        int awakeSeconds = state.awakeSeconds();
        double fatigue = state.fatigue();
        if (!environment.sleeping()) {
            awakeSeconds = awakeSeconds == Integer.MAX_VALUE ? awakeSeconds : awakeSeconds + 1;
            fatigue += 1 / AWAKE_FATIGUE_SECONDS;
        }

        PlayerState next = new PlayerState(water, energy, coreK, fatigue, bladder, bowel, wetness,
                state.nauseaSeconds() - 1, awakeSeconds);
        return new Step(next, vomited, bladderAccident || bowelAccident, coreK < COLD_TEMPERATURE_K,
                coreK > HOT_TEMPERATURE_K, next.bodyWaterL() <= DEHYDRATION_WATER_L);
    }

    public static PlayerState addNeed(PlayerState state, Need need, double amount) {
        if (!Double.isFinite(amount) || amount == 0) {
            return state;
        }
        return new PlayerState(
                state.bodyWaterL() + (need == Need.WATER ? amount : 0),
                state.energyKcal() + (need == Need.ENERGY ? amount : 0),
                state.coreTemperatureK(),
                state.fatigue() + (need == Need.FATIGUE ? amount : 0),
                state.bladder() + (need == Need.BLADDER ? amount : 0),
                state.bowel() + (need == Need.BOWEL ? amount : 0),
                state.wetness(), state.nauseaSeconds(), state.awakeSeconds());
    }

    public static PlayerState wet(PlayerState state, double amount) {
        if (!Double.isFinite(amount) || amount == 0) {
            return state;
        }
        return new PlayerState(state.bodyWaterL(), state.energyKcal(), state.coreTemperatureK(), state.fatigue(),
                state.bladder(), state.bowel(), state.wetness() + amount, state.nauseaSeconds(), state.awakeSeconds());
    }

    public static PlayerState eat(PlayerState state, double kcal, boolean rawRisk) {
        PlayerState fed = addNeed(state, Need.ENERGY, kcal);
        if (!rawRisk || fed.nauseaSeconds() > 0) {
            return fed;
        }
        return new PlayerState(fed.bodyWaterL(), fed.energyKcal(), fed.coreTemperatureK(), fed.fatigue(),
                fed.bladder(), fed.bowel(), fed.wetness(), NAUSEA_DELAY_SECONDS, fed.awakeSeconds());
    }

    public static PlayerState relieve(PlayerState state) {
        return new PlayerState(state.bodyWaterL(), state.energyKcal(), state.coreTemperatureK(), state.fatigue(),
                0, 0, state.wetness(), state.nauseaSeconds(), state.awakeSeconds());
    }

    public static PlayerState rested(PlayerState state, int ticksSlept) {
        if (ticksSlept <= 0) {
            return state;
        }
        double rest = Math.min(1, ticksSlept / SLEEP_RECOVERY_TICKS);
        int awakeSeconds = (int) Math.max(0, state.awakeSeconds() - AWAKE_FATIGUE_SECONDS * rest);
        return new PlayerState(state.bodyWaterL(), state.energyKcal(), state.coreTemperatureK(),
                state.fatigue() - rest, state.bladder(), state.bowel(),
                state.wetness(), state.nauseaSeconds(), awakeSeconds);
    }
}
