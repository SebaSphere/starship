package dev.sebastianb.starship.item;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

public class ShipAlignmentTool extends Item {

    public ShipAlignmentTool(Settings settings) {
        super(settings);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        // Client-side: UseItemCallback in StarshipClient detects the aimed ship and sends the align packet.
        // Server-side: just acknowledge the use so the hand swings.
        return TypedActionResult.success(user.getStackInHand(hand));
    }
}
