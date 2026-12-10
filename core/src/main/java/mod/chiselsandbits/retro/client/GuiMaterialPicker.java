package mod.chiselsandbits.retro.client;

import mod.chiselsandbits.api.blockinformation.IBlockInformation;
import mod.chiselsandbits.api.chiseling.eligibility.IEligibilityManager;
import mod.chiselsandbits.blockinformation.BlockInformation;
import mod.chiselsandbits.retro.fine.BlockInformationIds;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntConsumer;

/**
 * Chisels &amp; Bits Retro: pick any block that can be a bit, a searchable grid of item icons, the player's own bits
 * first (green frame). "Air" is offered for the letters (holes in a plate).
 */
public class GuiMaterialPicker extends Screen
{
    private static List<Entry> all;

    private static final class Entry
    {
        final int       state;
        final ItemStack icon;
        final String    search;

        Entry(final int state, final ItemStack icon)
        {
            this.state = state;
            this.icon = icon;
            if (icon == null)
            {
                search = ("air " + Component.translatable("mod.chiselsandbits.retro.text.air").getString()).toLowerCase(Locale.ROOT);
                return;
            }

            String name;
            try
            {
                name = icon.getHoverName().getString();
            }
            catch (final Throwable t)
            {
                name = "";
            }
            search = (name + " " + BuiltInRegistries.ITEM.getKey(icon.getItem())).toLowerCase(Locale.ROOT);
        }
    }

    private static final Entry AIR = new Entry(0, null);

    private final Screen      parent;
    private final IntConsumer listener;
    private final int         current;
    private final boolean     allowAir;

    private final List<Entry> shown = new ArrayList<>();
    private final List<Entry> own   = new ArrayList<>();

    private EditBox search;
    private int     scroll;
    private int     gridX, gridY, cols, rows;

    public GuiMaterialPicker(final Screen parent, final int current, final Collection<Integer> owned, final boolean allowAir, final IntConsumer listener)
    {
        super(Component.translatable("mod.chiselsandbits.retro.text.pickMaterial"));
        this.parent = parent;
        this.current = current;
        this.allowAir = allowAir;
        this.listener = listener;

        for (final int state : owned)
        {
            own.add(entryFor(state));
        }
    }

    private static Entry entryFor(final int state)
    {
        for (final Entry e : entries())
        {
            if (e.state == state)
            {
                return e;
            }
        }
        final IBlockInformation information = BlockInformationIds.get(state);
        return new Entry(state, new ItemStack(information.getBlockState().getBlock()));
    }

    /**
     * Every block item that can be chiseled, once per state.
     */
    private static synchronized List<Entry> entries()
    {
        if (all != null)
        {
            return all;
        }

        final Map<Integer, Entry> found = new LinkedHashMap<>();
        for (final Item item : BuiltInRegistries.ITEM)
        {
            if (!(item instanceof final BlockItem blockItem))
            {
                continue;
            }

            final Block block = blockItem.getBlock();
            if (block == Blocks.AIR)
            {
                continue;
            }

            try
            {
                final BlockState state = block.defaultBlockState();
                final BlockInformation information = new BlockInformation(state, Optional.empty());
                if (IEligibilityManager.getInstance().canBeChiseled(information))
                {
                    final int id = BlockInformationIds.id(information);
                    if (id != 0 && !found.containsKey(id))
                    {
                        found.put(id, new Entry(id, new ItemStack(item)));
                    }
                }
            }
            catch (final Throwable t)
            {
                // odd block, skip it.
            }
        }

        all = new ArrayList<>(found.values());
        return all;
    }

    @Override
    protected void init()
    {
        final String text = search == null ? "" : search.getValue();
        search = new EditBox(font, width / 2 - 100, 22, 200, 14, Component.translatable("mod.chiselsandbits.retro.text.searchMaterial"));
        search.setValue(text);
        search.setHint(Component.translatable("mod.chiselsandbits.retro.text.searchMaterial"));
        search.setResponder(s -> {
            scroll = 0;
            filter();
        });
        addRenderableWidget(search);
        setInitialFocus(search);

        cols = Math.max(4, Math.min(18, (width - 40) / 18));
        rows = Math.max(3, (height - 90) / 18);
        gridX = width / 2 - cols * 9;
        gridY = 44;

        addRenderableWidget(Button.builder(Component.translatable("mod.chiselsandbits.retro.text.cancel"), b -> onClose())
          .bounds(width / 2 - 50, height - 26, 100, 20).build());
        filter();
    }

    private void filter()
    {
        final String f = search.getValue().trim().toLowerCase(Locale.ROOT);
        shown.clear();

        if (allowAir && (f.isEmpty() || AIR.search.contains(f)))
        {
            shown.add(AIR);
        }

        // own bits first, then everything else.
        for (final Entry e : own)
        {
            if (f.isEmpty() || e.search.contains(f))
            {
                shown.add(e);
            }
        }
        for (final Entry e : entries())
        {
            if (own.stream().noneMatch(o -> o.state == e.state) && (f.isEmpty() || e.search.contains(f)))
            {
                shown.add(e);
            }
        }
    }


    private void pick(final Entry e)
    {
        minecraft.setScreen(parent);
        listener.accept(e.state);
    }

    @Override
    public void onClose()
    {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean mouseClicked(final double mx, final double my, final int button)
    {
        if (mx >= gridX && mx < gridX + cols * 18 && my >= gridY && my < gridY + rows * 18)
        {
            final int i = scroll * cols + (int) ((my - gridY) / 18) * cols + (int) ((mx - gridX) / 18);
            if (i >= 0 && i < shown.size())
            {
                pick(shown.get(i));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(final double mx, final double my, final double delta)
    {
        final int maxScroll = Math.max(0, (shown.size() + cols - 1) / cols - rows);
        scroll = Math.max(0, Math.min(maxScroll, scroll + (delta > 0 ? -1 : 1)));
        return true;
    }

    @Override
    public void render(final @NotNull GuiGraphics g, final int mx, final int my, final float partialTicks)
    {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, 8, 0xffffff);

        g.fill(gridX - 2, gridY - 2, gridX + cols * 18 + 2, gridY + rows * 18 + 2, 0x80000000);
        Entry hovered = null;
        for (int r = 0; r < rows; r++)
        {
            for (int c = 0; c < cols; c++)
            {
                final int i = (scroll + r) * cols + c;
                if (i >= shown.size())
                {
                    break;
                }

                final Entry e = shown.get(i);
                final int x = gridX + c * 18, y = gridY + r * 18;
                if (e.state == current)
                {
                    g.fill(x, y, x + 18, y + 18, 0xa0406080);
                }
                if (e != AIR && own.stream().anyMatch(o -> o.state == e.state))
                {
                    g.renderOutline(x, y, 18, 18, 0xff40c040);
                }

                if (e.icon != null)
                {
                    g.renderItem(e.icon, x + 1, y + 1);
                }
                else
                {
                    g.drawCenteredString(font, "\u2205", x + 9, y + 5, 0xe0e0e0);
                }

                if (mx >= x && mx < x + 18 && my >= y && my < y + 18)
                {
                    hovered = e;
                    g.fill(x, y, x + 18, y + 18, 0x40ffffff);
                }
            }
        }

        if (shown.isEmpty())
        {
            g.drawCenteredString(font, Component.translatable("mod.chiselsandbits.retro.text.noMaterial"), width / 2, gridY + 20, 0xa0a0a0);
        }

        super.render(g, mx, my, partialTicks);

        if (hovered != null)
        {
            g.renderTooltip(font, hovered.icon == null ? Component.translatable("mod.chiselsandbits.retro.text.airTip") : hovered.icon.getHoverName(), mx, my);
        }
    }

    @Override
    public boolean isPauseScreen()
    {
        return false;
    }
}
