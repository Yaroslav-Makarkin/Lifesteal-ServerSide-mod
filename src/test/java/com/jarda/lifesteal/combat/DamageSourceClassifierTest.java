package com.jarda.lifesteal.combat;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DamageSourceClassifierTest {

    @Test
    void genericKillDamageTypeIsClassifiedAsNonAttributable() {
        DamageSource genericKill = new GenericKillDamageSource();

        DamageSourceClassifier.Classification classification =
                DamageSourceClassifier.classify(genericKill);

        assertEquals(DamageAttribution.DamageSourceType.OTHER, classification.sourceType());
    }

    @Test
    void explosionTagIsClassifiedAsExplosionPlayer() {
        DamageSource source = new TagBasedDamageSource(DamageTypeTags.IS_EXPLOSION);

        DamageSourceClassifier.Classification classification =
                DamageSourceClassifier.classify(source);

        assertEquals(DamageAttribution.DamageSourceType.EXPLOSION_PLAYER, classification.sourceType());
    }

    @Test
    void fireTagIsClassifiedAsIndirectFireEvenWhenCausedByPlayer() {
        DamageSource source = new TagBasedDamageSource(DamageTypeTags.IS_FIRE);

        DamageSourceClassifier.Classification classification =
                DamageSourceClassifier.classify(source);

        assertEquals(DamageAttribution.DamageSourceType.INDIRECT_FIRE, classification.sourceType());
        assertNotEquals(DamageAttribution.DamageSourceType.EXPLOSION_PLAYER, classification.sourceType());
    }

    @Test
    void fallTagIsClassifiedAsIndirectFall() {
        DamageSource source = new TagBasedDamageSource(DamageTypeTags.IS_FALL);

        DamageSourceClassifier.Classification classification =
                DamageSourceClassifier.classify(source);

        assertEquals(DamageAttribution.DamageSourceType.INDIRECT_FALL, classification.sourceType());
    }

    @Test
    void projectileTagIsClassifiedAsOtherWhenNoProjectileEntity() {
        DamageSource source = new TagBasedDamageSource(DamageTypeTags.IS_PROJECTILE);

        DamageSourceClassifier.Classification classification =
                DamageSourceClassifier.classify(source);

        assertEquals(DamageAttribution.DamageSourceType.OTHER, classification.sourceType());
    }

    @Test
    void noTagAndNoSpecialTypeIsClassifiedAsOther() {
        DamageSource source = new NoTagDamageSource();

        DamageSourceClassifier.Classification classification =
                DamageSourceClassifier.classify(source);

        assertEquals(DamageAttribution.DamageSourceType.OTHER, classification.sourceType());
    }

    @Test
    void playerCausedNonExplosionNonFireNonFallDamageIsOtherNotExplosionPlayer() {
        DamageSource source = new NoTagDamageSource();

        DamageSourceClassifier.Classification classification =
                DamageSourceClassifier.classify(source);

        assertEquals(DamageAttribution.DamageSourceType.OTHER, classification.sourceType());
        assertNotEquals(DamageAttribution.DamageSourceType.EXPLOSION_PLAYER, classification.sourceType());
    }

    // --- Test DamageSource implementations ---

    private static final class GenericKillDamageSource extends DamageSource {
        private GenericKillDamageSource() {
            super((Holder<DamageType>) null);
        }

        @Override
        public boolean is(TagKey<DamageType> tag) {
            return false;
        }

        @Override
        public boolean is(ResourceKey<DamageType> key) {
            return DamageTypes.GENERIC_KILL.equals(key);
        }

        @Override
        public net.minecraft.world.entity.Entity getDirectEntity() {
            return null;
        }

        @Override
        public net.minecraft.world.entity.Entity getEntity() {
            return null;
        }
    }

    private static final class TagBasedDamageSource extends DamageSource {
        private final TagKey<DamageType> tag;

        private TagBasedDamageSource(TagKey<DamageType> tag) {
            super((Holder<DamageType>) null);
            this.tag = tag;
        }

        @Override
        public boolean is(TagKey<DamageType> tag) {
            return this.tag.equals(tag);
        }

        @Override
        public boolean is(ResourceKey<DamageType> key) {
            return false;
        }

        @Override
        public net.minecraft.world.entity.Entity getDirectEntity() {
            return null;
        }

        @Override
        public net.minecraft.world.entity.Entity getEntity() {
            return null;
        }
    }

    private static final class NoTagDamageSource extends DamageSource {
        private NoTagDamageSource() {
            super((Holder<DamageType>) null);
        }

        @Override
        public boolean is(TagKey<DamageType> tag) {
            return false;
        }

        @Override
        public boolean is(ResourceKey<DamageType> key) {
            return false;
        }

        @Override
        public net.minecraft.world.entity.Entity getDirectEntity() {
            return null;
        }

        @Override
        public net.minecraft.world.entity.Entity getEntity() {
            return null;
        }
    }
}