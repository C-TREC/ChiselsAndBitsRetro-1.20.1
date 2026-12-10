package mod.chiselsandbits.client.screens;

import mod.chiselsandbits.api.client.screen.AbstractChiselsAndBitsScreen;
import mod.chiselsandbits.api.item.withmode.IToolMode;
import mod.chiselsandbits.api.item.withmode.IWithModeItem;
import mod.chiselsandbits.api.item.withmode.group.IToolModeGroup;
import mod.chiselsandbits.api.util.LocalStrings;
import mod.chiselsandbits.client.screens.widgets.ChangeTrackerOperationsWidget;
import mod.chiselsandbits.client.screens.widgets.ToolModeSelectionWidget;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public class ToolModeSelectionScreen<M extends IToolMode<G>, G extends IToolModeGroup> extends AbstractChiselsAndBitsScreen
{
    @SuppressWarnings("unchecked")
    public static <M extends IToolMode<G>, G extends IToolModeGroup> ToolModeSelectionScreen<M, G> create(
      final ItemStack sourceStack
    )
    {
        final Item item = sourceStack.getItem();
        if (!(item instanceof IWithModeItem))
            throw new IllegalArgumentException("Can not open ToolMode UI for none ToolMode item!");

        final IWithModeItem<M> withModeItem = (IWithModeItem<M>) item;

        return new ToolModeSelectionScreen<>(withModeItem, sourceStack);
    }

    private final IWithModeItem<M> toolModeItem;
    private final ItemStack sourceStack;

    private ToolModeSelectionScreen(
      final IWithModeItem<M> toolModeItem,
      final ItemStack sourceStack
    )
    {
        super(LocalStrings.ToolMenuScreenName.getText(sourceStack.getDisplayName()));

        this.toolModeItem = toolModeItem;
        this.sourceStack = sourceStack;
    }

    @Override
    protected void init()
    {
        super.init();
        this.addRenderableWidget(
          new ToolModeSelectionWidget<>(
            this,
            toolModeItem,
            sourceStack
          )
        );

        this.addRenderableWidget(
          new ChangeTrackerOperationsWidget(
            this.width - ChangeTrackerOperationsWidget.WIDTH - 6,
            (int) ((this.height / 2f) - ChangeTrackerOperationsWidget.HEIGHT / 2f),
            this
          )
        );

        retroAddBitSizeButton();
    }

    /**
     * Chisels &amp; Bits Retro: bit size button (1/16, 1/32, 1/64, 1/128), creative only, cycles on click.
     */
    private void retroAddBitSizeButton()
    {
        final net.minecraft.world.entity.player.Player player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null || !player.isCreative() || mod.chiselsandbits.retro.RetroConfig.maxSubdivision() <= 1)
        {
            return;
        }

        if (!(sourceStack.getItem() instanceof mod.chiselsandbits.item.ChiselItem) && !(sourceStack.getItem() instanceof mod.chiselsandbits.item.bit.BitItem))
        {
            return;
        }

        this.addRenderableWidget(
          net.minecraft.client.gui.components.Button.builder(
              retroBitSizeLabel(),
              button -> {
                  mod.chiselsandbits.retro.fine.FineChiseling.setClientSubdivision(mod.chiselsandbits.retro.fine.FineChiseling.nextClientSubdivision(player));
                  button.setMessage(retroBitSizeLabel());
              })
            .bounds(6, (int) (this.height / 2f) - 10, 84, 20)
            .tooltip(net.minecraft.client.gui.components.Tooltip.create(net.minecraft.network.chat.Component.translatable("chiselsandbits.retro.bit_size.tooltip")))
            .build()
        );
    }

    private static net.minecraft.network.chat.Component retroBitSizeLabel()
    {
        return net.minecraft.network.chat.Component.translatable("chiselsandbits.retro.bit_size", "1/" + (16 * mod.chiselsandbits.retro.fine.FineChiseling.getClientSubdivision()));
    }
}
