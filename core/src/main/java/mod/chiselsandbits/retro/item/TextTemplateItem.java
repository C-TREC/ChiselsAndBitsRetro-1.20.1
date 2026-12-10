package mod.chiselsandbits.retro.item;

import mod.chiselsandbits.retro.RetroConfig;
import mod.chiselsandbits.retro.fine.RetroVoxel;
import mod.chiselsandbits.retro.text.TextPlacement;
import mod.chiselsandbits.retro.text.TextTemplate;
import mod.chiselsandbits.retro.text.TextTemplateStore;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Chisels &amp; Bits Retro: a text made by the text tool. The item only carries the template id, the data stays on the
 * server (see {@link TextTemplateStore}). Right click a block to place the whole text, with a ghost preview while held.
 * <p>
 * NBT: id, sx, sy, sz, sub, engrave, label (same keys as the 1.7.10 / 1.12.2 Retro builds).
 */
public class TextTemplateItem extends Item
{
    public TextTemplateItem(final Properties properties)
    {
        super(properties);
    }

    public static ItemStack create(final Item item, final String id, final TextTemplate t)
    {
        final ItemStack stack = new ItemStack(item);
        final CompoundTag tag = stack.getOrCreateTag();
        tag.putString("id", id);
        tag.putInt("sx", t.sizeX);
        tag.putInt("sy", t.sizeY);
        tag.putInt("sz", t.sizeZ);
        tag.putInt("sub", t.subdivision);
        tag.putBoolean("engrave", t.engrave);
        tag.putString("label", t.label.length() > 64 ? t.label.substring(0, 64) : t.label);
        return stack;
    }

    public static String getId(final ItemStack stack)
    {
        return stack != null && !stack.isEmpty() && stack.hasTag() ? stack.getTag().getString("id") : null;
    }

    @Override
    public @NotNull Component getName(final @NotNull ItemStack stack)
    {
        final Component name = super.getName(stack);
        final String label = stack.hasTag() ? stack.getTag().getString("label") : "";
        return label.isEmpty() ? name : Component.empty().append(name).append(" - " + label.replace('\n', ' '));
    }

    @Override
    public void appendHoverText(final @NotNull ItemStack stack, @Nullable final Level level, final @NotNull List<Component> tooltip, final @NotNull TooltipFlag flag)
    {
        super.appendHoverText(stack, level, tooltip, flag);
        if (stack.hasTag())
        {
            final CompoundTag t = stack.getTag();
            tooltip.add(Component.translatable("mod.chiselsandbits.retro.text.templateSize", t.getInt("sx"), t.getInt("sy"), t.getInt("sz"), 16 * Math.max(1, t.getInt("sub"))));
            if (t.getBoolean("engrave"))
            {
                tooltip.add(Component.translatable("mod.chiselsandbits.retro.text.templateEngrave"));
            }
        }
        tooltip.add(Component.translatable("mod.chiselsandbits.retro.text.templateHelp"));
    }

    // turned blocks per template and direction, both sides.
    private static final Map<String, RetroVoxel[]> TURNED = new LinkedHashMap<>(8, 0.75f, true)
    {
        @Override
        protected boolean removeEldestEntry(final Map.Entry<String, RetroVoxel[]> eldest)
        {
            return size() > 16;
        }
    };

    public static synchronized RetroVoxel[] turned(final String id, final TextTemplate t, final TextPlacement p, final boolean client)
    {
        final String key = (client ? "c" : "s") + id + Arrays.toString(p.matrix);
        return TURNED.computeIfAbsent(key, k -> p.turnedVoxels(t));
    }

    /**
     * The placement for a click, null while the template is not known yet.
     */
    public static TextPlacement placementFor(final Level level, final ItemStack stack, final Player player, final BlockPos pos, final net.minecraft.core.Direction face, final Vec3 hitInBlock)
    {
        final String id = getId(stack);
        final TextTemplate t = level.isClientSide() ? TextTemplateStore.client(id) : level instanceof ServerLevel serverLevel ? TextTemplateStore.server(serverLevel.getServer(), id) : null;
        if (t == null)
        {
            return null;
        }

        final TextPlacement p = TextPlacement.compute(t, pos, face, player.getYRot(), player.isShiftKeyDown(), hitInBlock);
        return p.resolve(turned(id, t, p, level.isClientSide()));
    }

    @Override
    public @NotNull InteractionResult useOn(final @NotNull UseOnContext context)
    {
        final Level level = context.getLevel();
        final Player player = context.getPlayer();
        if (player == null)
        {
            return InteractionResult.PASS;
        }

        if (!RetroConfig.textToolEnabled())
        {
            if (level.isClientSide())
            {
                player.displayClientMessage(Component.translatable("mod.chiselsandbits.retro.text.disabled"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        final BlockPos pos = context.getClickedPos();
        final Vec3 hit = context.getClickLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        final TextPlacement placed = placementFor(level, context.getItemInHand(), player, pos, context.getClickedFace(), hit);
        if (placed == null)
        {
            if (level.isClientSide())
            {
                player.displayClientMessage(Component.translatable("mod.chiselsandbits.retro.text.loading"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        String problem = placed.check(level, player);
        if (problem == null && !level.isClientSide() && level instanceof ServerLevel serverLevel)
        {
            problem = placed.place(level, player, TextTemplateStore.server(serverLevel.getServer(), getId(context.getItemInHand())));
        }
        else if (problem == null && !player.isCreative())
        {
            final TextTemplate t = TextTemplateStore.client(getId(context.getItemInHand()));
            if (t != null && t.subdivision > 1)
            {
                problem = "mod.chiselsandbits.retro.text.creativeOnly";
            }
        }

        // the client shows why, the server just refuses.
        if (problem != null && level.isClientSide())
        {
            player.displayClientMessage(Component.translatable(problem), true);
        }

        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}
