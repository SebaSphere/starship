package dev.sebastianb.starship.mixin;

import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes Entity's interpolation yaw/pitch fields so the camera animation can set them. */
@Mixin(Entity.class)
public interface EntityViewAccessor {
    @Accessor("prevYaw")   float starship_getPrevYaw();
    @Mutable @Accessor("prevYaw")   void  starship_setPrevYaw(float yaw);
    @Accessor("prevPitch") float starship_getPrevPitch();
    @Mutable @Accessor("prevPitch") void  starship_setPrevPitch(float pitch);
}
