package mod.chiselsandbits.retro.item;

import com.communi.suggestu.scena.core.dist.Dist;
import com.communi.suggestu.scena.core.dist.DistExecutor;
import mod.chiselsandbits.retro.RetroConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Chisels &amp; Bits Retro text tool: right click opens the text editor, which turns a text in a system font into a
 * text template.
 */
public class TextToolItem extends Item
{
    public TextToolItem(final Properties properties)
    {
        super(properties);
    }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(final @NotNull Level level, final @NotNull Player player, final @NotNull InteractionHand hand)
    {
        if (level.isClientSide())
        {
            if (!RetroConfig.textToolEnabled())
            {
                player.displayClientMessage(Component.translatable("mod.chiselsandbits.retro.text.disabled"), true);
            }
            else
            {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> mod.chiselsandbits.retro.client.TextToolClient::openTextTool);
            }
        }

        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
    }

    @Override
    public void appendHoverText(final @NotNull ItemStack stack, @Nullable final Level level, final @NotNull List<Component> tooltip, final @NotNull TooltipFlag flag)
    {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("mod.chiselsandbits.retro.text.toolHelp"));
    }
}
