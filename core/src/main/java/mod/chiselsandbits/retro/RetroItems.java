package mod.chiselsandbits.retro;

import com.communi.suggestu.scena.core.registries.deferred.IRegistrar;
import com.communi.suggestu.scena.core.registries.deferred.IRegistryObject;
import mod.chiselsandbits.api.util.constants.Constants;
import mod.chiselsandbits.retro.item.TextTemplateItem;
import mod.chiselsandbits.retro.item.TextToolItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;

/**
 * Chisels &amp; Bits Retro items.
 */
public final class RetroItems
{
    private static final IRegistrar<Item> ITEM_REGISTRAR = IRegistrar.create(Registries.ITEM, Constants.MOD_ID);

    public static final IRegistryObject<TextToolItem> TEXT_TOOL =
      ITEM_REGISTRAR.register("text_tool", () -> new TextToolItem(new Item.Properties().stacksTo(1)));

    public static final IRegistryObject<TextTemplateItem> TEXT_TEMPLATE =
      ITEM_REGISTRAR.register("text_template", () -> new TextTemplateItem(new Item.Properties().stacksTo(1)));

    private RetroItems()
    {
    }

    public static void onModConstruction()
    {
        // loads the class, the registrar does the rest.
    }
}
