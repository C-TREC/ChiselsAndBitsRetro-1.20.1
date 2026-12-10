package mod.chiselsandbits.retro.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import mod.chiselsandbits.api.blockinformation.IBlockInformation;
import mod.chiselsandbits.api.chiseling.eligibility.IEligibilityManager;
import mod.chiselsandbits.blockinformation.BlockInformation;
import mod.chiselsandbits.item.bit.BitItem;
import mod.chiselsandbits.retro.RetroConfig;
import mod.chiselsandbits.retro.fine.BlockInformationIds;
import mod.chiselsandbits.retro.fine.RetroVoxel;
import mod.chiselsandbits.retro.text.TextRasterizer;
import mod.chiselsandbits.retro.text.TextTemplate;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Chisels &amp; Bits Retro text tool editor: text, font, size, resolution, depth, plate, materials, a turning 3D preview,
 * then "Create" uploads the template. Same layout and behaviour as the 1.12.2 Retro editor.
 */
public class GuiTextTool extends Screen
{
    private static final int[] SUBDIVISIONS = new int[] {1, 2, 4, 8};

    private static final double MIN_HEIGHT = 0.05, MAX_HEIGHT = 16;

    // kept between openings.
    private static TextRasterizer.Params last;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        final Thread t = new Thread(r, "C&B Retro text preview");
        t.setDaemon(true);
        return t;
    });

    private final Player                player;
    private final TextRasterizer.Params params;
    private final List<Integer>         materials = new ArrayList<>();

    private final EditBox[]    lines = new EditBox[3];
    private       EditBox      fontFilter;
    private       EditBox      heightField;
    private       List<String> fontMatches = new ArrayList<>();
    private       int          fontScroll;

    private volatile TextRasterizer.Result result;
    private volatile boolean               working;
    private          TextRasterizer.Params built;
    private          long                  changedAt;

    private Button create, bold, italic, mode, res, material, plateMaterial, plateDown, plateUp;

    private int left, right, top, colW;

    public GuiTextTool(final Player player)
    {
        super(Component.translatable("mod.chiselsandbits.retro.text.title"));
        this.player = player;
        params = last == null ? new TextRasterizer.Params() : last.copy();
        collectMaterials();

        // any material can be picked, start with one the player has.
        if (params.material == 0)
        {
            params.material = materials.isEmpty() ? BlockInformationIds.id(new BlockInformation(Blocks.STONE.defaultBlockState(), Optional.empty())) : materials.get(0);
        }
        if (params.plateMaterial == 0)
        {
            params.plateMaterial = params.material;
        }
        params.subdivision = clampSubdivision(params.subdivision);
    }


    private int clampSubdivision(final int s)
    {
        final int max = player.isCreative() ? RetroConfig.maxSubdivision() : 1;
        return Math.max(1, Math.min(s, max));
    }

    /**
     * Bits in the inventory, in creative also blocks that can be bits.
     */
    private void collectMaterials()
    {
        final Set<Integer> found = new LinkedHashSet<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++)
        {
            final ItemStack is = player.getInventory().getItem(i);
            if (is.isEmpty())
            {
                continue;
            }

            if (is.getItem() instanceof final BitItem bitItem)
            {
                found.add(BlockInformationIds.id(bitItem.getBlockInformation(is)));
            }
            else if (player.isCreative() && is.getItem() instanceof final BlockItem blockItem)
            {
                final BlockInformation information = new BlockInformation(blockItem.getBlock().defaultBlockState(), Optional.empty());
                if (IEligibilityManager.getInstance().canBeChiseled(information))
                {
                    found.add(BlockInformationIds.id(information));
                }
            }
        }

        found.remove(0);
        materials.addAll(found);
    }

    private static Component materialName(final int state)
    {
        if (state == 0)
        {
            return tr("none");
        }

        final IBlockInformation information = BlockInformationIds.get(state);
        return information.getBlockState().getBlock().getName();
    }

    private static Component tr(final String key, final Object... args)
    {
        return Component.translatable("mod.chiselsandbits.retro.text." + key, args);
    }

    // ------------------------------------------------------------------
    // layout

    @Override
    protected void init()
    {
        colW = Math.min(200, (width - 30) / 2);
        left = width / 2 - colW - 5;
        right = width / 2 + 5;
        top = Math.max(2, height / 2 - 116);

        for (int i = 0; i < lines.length; i++)
        {
            final String text = lines[i] == null ? (i < params.lines.length ? params.lines[i] : "") : lines[i].getValue();
            lines[i] = new EditBox(font, left, top + 12 + i * 16, colW, 14, Component.literal("line " + (i + 1)));
            lines[i].setMaxLength(32);
            lines[i].setValue(text);
            lines[i].setResponder(s -> changed());
            addRenderableWidget(lines[i]);
        }
        setInitialFocus(lines[0]);

        final String filter = fontFilter == null ? "" : fontFilter.getValue();
        fontFilter = new EditBox(font, left, top + 72, colW, 12, tr("fontSearch"));
        fontFilter.setMaxLength(40);
        fontFilter.setValue(filter);
        fontFilter.setHint(tr("fontSearch"));
        fontFilter.setResponder(s -> updateFontMatches());
        addRenderableWidget(fontFilter);
        updateFontMatches();

        final int ry = top + 134;
        bold = addRenderableWidget(Button.builder(Component.empty(), b -> act(() -> params.bold = !params.bold)).bounds(left, ry, colW / 2 - 2, 16).build());
        italic = addRenderableWidget(Button.builder(Component.empty(), b -> act(() -> params.italic = !params.italic)).bounds(left + colW / 2 + 2, ry, colW / 2 - 2, 16).build());
        mode = addRenderableWidget(Button.builder(Component.empty(), b -> act(() -> setMode((params.mode + 1) % 3))).bounds(left, ry + 20, colW, 16).build());
        small(left + colW - 38, ry + 40, "-", () -> params.letterSpacing = Math.max(-4 * params.subdivision, params.letterSpacing - (hasShiftDown() ? 4 : 1)));
        small(left + colW - 18, ry + 40, "+", () -> params.letterSpacing = Math.min(16 * params.subdivision, params.letterSpacing + (hasShiftDown() ? 4 : 1)));
        small(left + colW - 38, ry + 56, "-", () -> params.lineSpacing = Math.max(-4 * params.subdivision, params.lineSpacing - (hasShiftDown() ? 4 : 1)));
        small(left + colW - 18, ry + 56, "+", () -> params.lineSpacing = Math.min(32 * params.subdivision, params.lineSpacing + (hasShiftDown() ? 4 : 1)));

        final int sy = top + 96;
        final int bw = 18;
        small(right + colW - 2 * bw - 2, sy, "-", () -> stepHeight(false));
        small(right + colW - bw, sy, "+", () -> stepHeight(true));
        final String heightText = heightField == null ? formatHeight(params.height) : heightField.getValue();
        heightField = new EditBox(font, right + colW - 2 * bw - 2 - 72, sy, 48, 13, tr("heightLabel"));
        heightField.setMaxLength(8);
        heightField.setValue(heightText);
        heightField.setResponder(s -> parseHeight());
        addRenderableWidget(heightField);
        res = addRenderableWidget(Button.builder(Component.empty(), b -> act(this::nextResolution)).bounds(right + colW - 2 * bw - 2, sy + 15, 2 * bw + 2, 13).build());
        small(right + colW - 2 * bw - 2, sy + 30, "-", () -> params.depth = Math.max(1, params.depth - 1));
        small(right + colW - bw, sy + 30, "+", () -> params.depth = Math.min(16 * params.subdivision, params.depth + 1));
        plateDown = small(right + colW - 2 * bw - 2, sy + 45, "-", () -> params.plate = Math.max(0, params.plate - 1));
        plateUp = small(right + colW - bw, sy + 45, "+", () -> {
            params.plate = Math.min(16 * params.subdivision, params.plate + 1);
            if (params.plateMaterial == 0)
            {
                params.plateMaterial = params.material;
            }
        });
        material = addRenderableWidget(Button.builder(Component.empty(), b -> openMaterialPicker()).bounds(right + colW / 2, sy + 60, colW / 2, 13).build());
        plateMaterial = addRenderableWidget(Button.builder(Component.empty(), b -> openPlateMaterialPicker()).bounds(right + colW / 2, sy + 75, colW / 2, 13).build());

        create = addRenderableWidget(Button.builder(tr("create"), b -> createTemplate()).bounds(width / 2 - 102, top + 208, 100, 20).build());
        addRenderableWidget(Button.builder(tr("cancel"), b -> onClose()).bounds(width / 2 + 2, top + 208, 100, 20).build());

        updateLabels();
        changed();
    }

    private Button small(final int x, final int y, final String label, final Runnable action)
    {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> act(action)).bounds(x, y, 18, 13).build());
    }

    private void act(final Runnable action)
    {
        action.run();
        updateLabels();
        changed();
    }

    @Override
    public void removed()
    {
        last = params.copy();
    }

    private void updateLabels()
    {
        bold.setMessage(params.bold ? tr("bold").copy().withStyle(net.minecraft.ChatFormatting.YELLOW) : tr("bold"));
        italic.setMessage(params.italic ? tr("italic").copy().withStyle(net.minecraft.ChatFormatting.YELLOW) : tr("italic"));
        res.setMessage(Component.literal("1/" + 16 * params.subdivision));
        material.active = params.mode != TextRasterizer.ENGRAVE;
        material.setMessage(fit(params.mode == TextRasterizer.RAISED ? materialName(params.material) : params.mode == TextRasterizer.STENCIL ? tr("air") : tr("notNeeded"), colW / 2 - 4));
        plateMaterial.active = params.mode != TextRasterizer.ENGRAVE;
        plateMaterial.setMessage(fit(params.mode == TextRasterizer.ENGRAVE ? tr("notNeeded") : materialName(params.plateMaterial), colW / 2 - 4));
        plateDown.active = params.mode != TextRasterizer.ENGRAVE;
        plateUp.active = params.mode != TextRasterizer.ENGRAVE;
        mode.setMessage(Component.empty().append(tr("style")).append(": ").append(tr(params.mode == TextRasterizer.STENCIL ? "styleStencil" : params.mode == TextRasterizer.ENGRAVE ? "styleEngrave" : "styleRaised")));
    }

    private Component fit(final Component c, final int w)
    {
        final String s = c.getString();
        return font.width(s) <= w ? c : Component.literal(font.plainSubstrByWidth(s, w - 6) + "..");
    }

    private void updateFontMatches()
    {
        final String f = fontFilter.getValue().trim().toLowerCase(Locale.ROOT);
        fontMatches = new ArrayList<>();
        for (final String n : TextRasterizer.fonts())
        {
            if (f.isEmpty() || n.toLowerCase(Locale.ROOT).contains(f))
            {
                fontMatches.add(n);
            }
        }
        fontScroll = Math.max(0, Math.min(fontScroll, fontMatches.size() - 4));
    }

    private void stepHeight(final boolean up)
    {
        // quarter blocks (shift: whole blocks), from the nearest quarter.
        final double step = hasShiftDown() ? 1.0 : 0.25;
        final double q = Math.round(params.height * 4) / 4.0;
        final double next = up ? (q > params.height + 1e-9 ? q : q + step) : (q < params.height - 1e-9 ? q : q - step);
        params.height = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, next));
        heightField.setValue(formatHeight(params.height));
        heightField.setTextColor(0xe0e0e0);
    }

    private void nextResolution()
    {
        // keep the real depth / plate thickness when changing resolution.
        final int old = params.subdivision;
        int next = old;
        for (int i = 0; i < SUBDIVISIONS.length; i++)
        {
            if (SUBDIVISIONS[i] == old)
            {
                next = SUBDIVISIONS[(i + 1) % SUBDIVISIONS.length];
            }
        }
        next = clampSubdivision(next) == next ? next : 1;
        params.depth = Math.max(1, params.depth * next / old);
        params.plate = params.plate * next / old;
        params.letterSpacing = params.letterSpacing * next / old;
        params.lineSpacing = params.lineSpacing * next / old;
        params.subdivision = next;
    }

    private void openMaterialPicker()
    {
        minecraft.setScreen(new GuiMaterialPicker(this, params.mode == TextRasterizer.RAISED ? params.material : 0, materials, true, s -> {
            if (s == 0)
            {
                // air letters: holes in a plate.
                setMode(TextRasterizer.STENCIL);
            }
            else
            {
                params.material = s;
                setMode(TextRasterizer.RAISED);
            }
            changed();
        }));
    }

    private void openPlateMaterialPicker()
    {
        minecraft.setScreen(new GuiMaterialPicker(this, params.plateMaterial, materials, false, s -> {
            params.plateMaterial = s;
            if (params.plate == 0)
            {
                params.plate = Math.max(1, params.subdivision);
            }
            changed();
        }));
    }

    private void setMode(final int m)
    {
        params.mode = m;
        if (m == TextRasterizer.STENCIL)
        {
            if (params.plate == 0)
            {
                params.plate = Math.max(1, params.depth);
            }
            if (params.plateMaterial == 0)
            {
                params.plateMaterial = params.material;
            }
        }
        if (bold != null)
        {
            updateLabels();
        }
    }

    private static String formatHeight(final double h)
    {
        String s = String.format(Locale.ROOT, "%.4f", h);
        s = s.replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    /**
     * "1.5", "0.3" or "3/4" blocks, 0.05 - 16. Red while not valid.
     */
    private void parseHeight()
    {
        final String t = heightField.getValue().trim();
        double v;
        try
        {
            final int slash = t.indexOf('/');
            v = slash < 0 ? Double.parseDouble(t) : Double.parseDouble(t.substring(0, slash)) / Double.parseDouble(t.substring(slash + 1));
        }
        catch (final NumberFormatException e)
        {
            v = -1;
        }

        if (v >= MIN_HEIGHT - 1e-9 && v <= MAX_HEIGHT + 1e-9 && !Double.isNaN(v))
        {
            heightField.setTextColor(0xe0e0e0);
            if (v != params.height)
            {
                params.height = v;
                changed();
            }
        }
        else
        {
            heightField.setTextColor(0xff6060);
        }
    }

    private static String signed(final int v)
    {
        return v > 0 ? "+" + v : String.valueOf(v);
    }

    private void changed()
    {
        changedAt = System.currentTimeMillis();
    }

    /**
     * Uploads the finished template.
     *
     * @return false while there is nothing valid to upload.
     */
    public boolean createTemplate()
    {
        final TextRasterizer.Result r = result;
        if (r != null && r.problem == null && !working && params.sameAs(built))
        {
            TextToolClient.upload(r);
            minecraft.setScreen(null);
            return true;
        }
        return false;
    }


    @Override
    public boolean keyPressed(final int key, final int scan, final int modifiers)
    {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB)
        {
            int focused = -1;
            for (int i = 0; i < lines.length; i++)
            {
                if (getFocused() == lines[i])
                {
                    focused = i;
                }
            }
            setFocused(lines[(focused + 1) % lines.length]);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseClicked(final double x, final double y, final int button)
    {
        // font list.
        final int ly = top + 86;
        if (x >= left && x < left + colW && y >= ly && y < ly + 4 * 11)
        {
            final int i = fontScroll + (int) ((y - ly) / 11);
            if (i < fontMatches.size())
            {
                params.font = fontMatches.get(i);
                changed();
            }
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(final double x, final double y, final double delta)
    {
        if (delta != 0)
        {
            fontScroll = Math.max(0, Math.min(fontMatches.size() - 4, fontScroll + (delta > 0 ? -1 : 1)));
        }
        return true;
    }

    @Override
    public void tick()
    {
        for (final EditBox f : lines)
        {
            f.tick();
        }
        fontFilter.tick();
        heightField.tick();

        params.lines = new String[] {lines[0].getValue(), lines[1].getValue(), lines[2].getValue()};

        // rebuild the preview a moment after the last change.
        if (!working && !params.sameAs(built) && System.currentTimeMillis() - changedAt > 250)
        {
            final TextRasterizer.Params p = params.copy();
            final int maxBlocks = RetroConfig.maxTextBlocks();
            final int maxFine = RetroConfig.maxFineCells();
            working = true;
            built = p;
            WORKER.submit(() -> {
                try
                {
                    result = TextRasterizer.build(p, maxBlocks, maxFine);
                }
                catch (final Throwable t)
                {
                    final TextRasterizer.Result r = new TextRasterizer.Result();
                    r.problem = "mod.chiselsandbits.retro.text.failed";
                    r.problemArgs = new Object[] {String.valueOf(t)};
                    result = r;
                }
                finally
                {
                    working = false;
                }
            });
        }

        final TextRasterizer.Result r = result;
        create.active = r != null && r.problem == null && !working && params.sameAs(built);
    }

    @Override
    public boolean isPauseScreen()
    {
        return false;
    }

    @Override
    public void render(final @NotNull GuiGraphics g, final int mx, final int my, final float partialTicks)
    {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, top, 0xffffff);

        // font list.
        g.drawString(font, Component.empty().append(tr("font")).append(": " + params.font), left, top + 62, 0xa0a0a0);
        final int ly = top + 86;
        g.fill(left, ly, left + colW, ly + 4 * 11, 0x80000000);
        for (int i = 0; i < 4 && fontScroll + i < fontMatches.size(); i++)
        {
            final String n = fontMatches.get(fontScroll + i);
            if (n.equals(params.font))
            {
                g.fill(left, ly + i * 11, left + colW, ly + i * 11 + 11, 0x80406080);
            }
            g.drawString(font, fit(Component.literal(n), colW - 4), left + 2, ly + i * 11 + 2, 0xe0e0e0);
        }

        final int resolution = 16 * params.subdivision;
        g.drawString(font, tr("letterSpacing", signed(params.letterSpacing), resolution), left, top + 177, 0xe0e0e0);
        g.drawString(font, tr("lineSpacing", signed(params.lineSpacing), resolution), left, top + 193, 0xe0e0e0);

        // settings.
        final int sy = top + 96;
        g.drawString(font, tr("heightLabel"), right, sy + 3, 0xe0e0e0);
        g.drawString(font, tr("blocksUnit"), heightField.getX() + 52, sy + 3, 0xe0e0e0);
        g.drawString(font, tr("resolution"), right, sy + 18, 0xe0e0e0);
        g.drawString(font, tr("depth", params.depth, resolution), right, sy + 33, 0xe0e0e0);
        g.drawString(font, params.plate == 0 ? tr("plateNone") : tr("plate", params.plate, resolution), right, sy + 48, 0xe0e0e0);
        g.drawString(font, tr("material"), right, sy + 63, 0xe0e0e0);
        g.drawString(font, tr("plateMaterial"), right, sy + 78, 0xe0e0e0);

        // info.
        final TextRasterizer.Result r = result;
        Component info;
        int color = 0xa0ffa0;
        if (working || r == null || !params.sameAs(built))
        {
            info = tr("working");
            color = 0xa0a0a0;
        }
        else if (r.problem != null)
        {
            info = Component.translatable(r.problem, r.problemArgs);
            color = 0xff8080;
        }
        else
        {
            final TextTemplate t = r.template;
            info = tr("info", t.sizeX, t.sizeY, t.sizeZ, t.blockCount(), r.bits, r.maxFineCells, RetroConfig.maxFineCells());
        }
        int infoY = sy + 91;
        for (final FormattedCharSequence line : font.split(info, colW))
        {
            if (infoY > sy + 100)
            {
                break;
            }
            g.drawString(font, line, right, infoY, color);
            infoY += 9;
        }

        super.render(g, mx, my, partialTicks);

        if (r != null && r.template != null && r.problem == null)
        {
            drawPreview(g, r.template, right, top + 12, colW, 80);
        }
    }

    /**
     * The template turning slowly inside the box.
     */
    private void drawPreview(final GuiGraphics g, final TextTemplate t, final int x, final int y, final int w, final int h)
    {
        g.fill(x, y, x + w, y + h, 0x60000000);

        final double size = Math.max(t.sizeX, Math.max(t.sizeY, t.sizeZ));
        final float scale = (float) (Math.min(w, h) / (size * 1.2));

        g.enableScissor(x, y, x + w, y + h);
        final PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(x + w / 2.0, y + h / 2.0, 150);
        pose.scale(scale, -scale, scale);
        pose.mulPose(Axis.XP.rotationDegrees(20));
        pose.mulPose(Axis.YP.rotationDegrees((float) (Math.sin(System.currentTimeMillis() / 1500.0) * 35.0)));
        pose.translate(-t.sizeX / 2.0, -t.sizeY / 2.0, -t.sizeZ / 2.0);

        Lighting.setupFor3DItems();
        for (int z = 0; z < t.sizeZ; z++)
        {
            for (int yy = 0; yy < t.sizeY; yy++)
            {
                for (int xx = 0; xx < t.sizeX; xx++)
                {
                    final RetroVoxel v = t.voxel(t.index(xx, yy, z));
                    if (v != null)
                    {
                        pose.pushPose();
                        pose.translate(xx, yy, z);
                        TemplateModelRenderer.render(v, pose, g.bufferSource(), Sheets.cutoutBlockSheet(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                        pose.popPose();
                    }
                }
            }
        }
        g.flush();
        Lighting.setupForFlatItems();
        pose.popPose();
        g.disableScissor();
    }
}
