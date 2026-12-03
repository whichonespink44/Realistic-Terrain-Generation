package com.whichonespink.rtg.decoration.brush.settings;

import java.lang.reflect.Type;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.google.gson.annotations.JsonAdapter;

import com.whichonespink.rtg.decoration.feature.aquaticvegetation.AquaticVegetationSettings;
import com.whichonespink.rtg.decoration.feature.cactus.CactusSettings;
import com.whichonespink.rtg.decoration.feature.cobweb.CobwebSettings;
import com.whichonespink.rtg.decoration.feature.crop.CropSettings;
import com.whichonespink.rtg.decoration.feature.sponge.SpongeSettings;
import com.whichonespink.rtg.decoration.feature.sugarcane.SugarCaneSettings;
import com.whichonespink.rtg.decoration.feature.vine.VineSettings;

/**
 * Exposes feature-specific options while preserving the shared options JSON format.
 *
 * <p>The constructor builds settings for cactus, crops, sugar cane, vines, cobwebs, aquatic vegetation
 * and sponges from the saved fields. Some fields feed more than one feature, such as depth or attachment
 * controls, so they remain synchronized through reconstruction.
 *
 * <p>Editing methods return new instances. The Gson adapter, equality and hash code use the flat payload
 * rather than serializing the internal feature-specific objects.
 */
@JsonAdapter(BrushOptions.Adapter.class)
public final class BrushOptions {

    private final CactusSettings cactus;
    private final CropSettings crop;
    private final SugarCaneSettings sugarCane;
    private final VineSettings vine;
    private final CobwebSettings cobweb;
    private final AquaticVegetationSettings aquaticVegetation;
    private final SpongeSettings sponge;

    public BrushOptions(boolean convertSoil, boolean createWater, String soil, int minAge, int maxAge,
                        int minDepth, int maxDepth, int minAttachment, int searchHeight, String attachment,
                        boolean absorb) {

        cactus = new CactusSettings(convertSoil, soil);
        crop = new CropSettings(convertSoil, createWater, minAge, maxAge);
        sugarCane = new SugarCaneSettings(createWater);
        vine = new VineSettings(searchHeight, attachment);
        cobweb = new CobwebSettings(minAttachment, searchHeight, attachment);
        aquaticVegetation = new AquaticVegetationSettings(minDepth, maxDepth);
        sponge = new SpongeSettings(minDepth, maxDepth, absorb);
    }

    public CactusSettings cactus() {

        return cactus;
    }

    public CropSettings crop() {

        return crop;
    }

    public SugarCaneSettings sugarCane() {

        return sugarCane;
    }

    public VineSettings vine() {

        return vine;
    }

    public CobwebSettings cobweb() {

        return cobweb;
    }

    public AquaticVegetationSettings aquaticVegetation() {

        return aquaticVegetation;
    }

    public SpongeSettings sponge() {

        return sponge;
    }

    public boolean convertSoil() {

        return cactus.convertSoil();
    }

    public boolean createWater() {

        return sugarCane.createWater();
    }

    public String soil() {

        return cactus.soil();
    }

    public int minAge() {

        return crop.minAge();
    }

    public int maxAge() {

        return crop.maxAge();
    }

    public int minDepth() {

        return aquaticVegetation.minDepth();
    }

    public int maxDepth() {

        return aquaticVegetation.maxDepth();
    }

    public int minAttachment() {

        return cobweb.minAttachment();
    }

    public int searchHeight() {

        return vine.searchHeight();
    }

    public String attachment() {

        return vine.attachment();
    }

    public boolean absorb() {

        return sponge.absorb();
    }

    public static BrushOptions defaults() {

        return new BrushOptions(false, false, "minecraft:red_sand", 0, 7, 1, 32, 1, 12, "", false);
    }

    public BrushOptions convertSoil(boolean value) {

        return new BrushOptions(value, createWater(), soil(), minAge(), maxAge(),
            minDepth(), maxDepth(), minAttachment(), searchHeight(), attachment(), absorb());
    }

    public BrushOptions createWater(boolean value) {

        return new BrushOptions(convertSoil(), value, soil(), minAge(), maxAge(),
            minDepth(), maxDepth(), minAttachment(), searchHeight(), attachment(), absorb());
    }

    public BrushOptions absorb(boolean value) {

        return new BrushOptions(convertSoil(), createWater(), soil(), minAge(), maxAge(),
            minDepth(), maxDepth(), minAttachment(), searchHeight(), attachment(), value);
    }

    public BrushOptions soil(String v) {

        return new BrushOptions(convertSoil(), createWater(), v, minAge(), maxAge(), minDepth(), maxDepth(),
            minAttachment(), searchHeight(), attachment(), absorb());
    }

    public BrushOptions attachment(String v) {

        return new BrushOptions(convertSoil(), createWater(), soil(), minAge(), maxAge(), minDepth(), maxDepth(),
            minAttachment(), searchHeight(), v, absorb());
    }

    public BrushOptions minAge(int value) {

        return new BrushOptions(convertSoil(), createWater(), soil(), value, Math.max(value, maxAge()),
            minDepth(), maxDepth(), minAttachment(), searchHeight(), attachment(), absorb());
    }

    public BrushOptions maxAge(int value) {

        return new BrushOptions(convertSoil(), createWater(), soil(), Math.min(minAge(), value), value,
            minDepth(), maxDepth(), minAttachment(), searchHeight(), attachment(), absorb());
    }

    public BrushOptions minDepth(int value) {

        return new BrushOptions(convertSoil(), createWater(), soil(), minAge(), maxAge(),
            value, Math.max(value, maxDepth()), minAttachment(), searchHeight(), attachment(), absorb());
    }

    public BrushOptions maxDepth(int value) {

        return new BrushOptions(convertSoil(), createWater(), soil(), minAge(), maxAge(),
            Math.min(minDepth(), value), value, minAttachment(), searchHeight(), attachment(), absorb());
    }

    public BrushOptions minAttachment(int value) {

        return new BrushOptions(convertSoil(), createWater(), soil(), minAge(), maxAge(),
            minDepth(), maxDepth(), value, searchHeight(), attachment(), absorb());
    }

    public BrushOptions searchHeight(int value) {

        return new BrushOptions(convertSoil(), createWater(), soil(), minAge(), maxAge(),
            minDepth(), maxDepth(), minAttachment(), value, attachment(), absorb());
    }

    private Payload payload() {

        return new Payload(convertSoil(), createWater(), soil(), minAge(), maxAge(), minDepth(), maxDepth(),
            minAttachment(), searchHeight(), attachment(), absorb());
    }

    @Override
    public boolean equals(Object other) {

        return other instanceof BrushOptions settings && payload().equals(settings.payload());
    }

    @Override
    public int hashCode() {

        return payload().hashCode();
    }

    @Override
    public String toString() {

        return "BrushOptions" + payload().toString().substring("Payload".length());
    }

    private record Payload(boolean convertSoil, boolean createWater, String soil, int minAge, int maxAge, int minDepth,
                           int maxDepth, int minAttachment, int searchHeight, String attachment, boolean absorb) {

    }

    public static final class Adapter implements JsonSerializer<BrushOptions>, JsonDeserializer<BrushOptions> {

        @Override
        public JsonElement serialize(BrushOptions value, Type type, JsonSerializationContext context) {

            return context.serialize(value.payload());
        }

        @Override
        public BrushOptions deserialize(JsonElement json, Type type, JsonDeserializationContext context) {

            Payload value = context.deserialize(json, Payload.class);
            return new BrushOptions(value.convertSoil(), value.createWater(), value.soil(), value.minAge(),
                value.maxAge(), value.minDepth(), value.maxDepth(), value.minAttachment(), value.searchHeight(),
                value.attachment(), value.absorb());
        }
    }
}
