package mod.chiselsandbits.config;

import com.communi.suggestu.scena.core.config.ConfigurationType;
import com.communi.suggestu.scena.core.config.IConfigurationBuilder;
import com.communi.suggestu.scena.core.config.IConfigurationManager;
import mod.chiselsandbits.api.config.IServerConfiguration;
import mod.chiselsandbits.api.multistate.StateEntrySize;
import mod.chiselsandbits.api.util.constants.Constants;

import java.util.function.Supplier;

public class ServerConfiguration implements IServerConfiguration
{
    
    private final Supplier<Boolean> blockListRandomTickingBlocks;
    private final Supplier<Boolean> compatibilityMode;
    private final Supplier<Integer>        bagStackSize;
    private final Supplier<StateEntrySize> bitSize;
    private final Supplier<Integer>        changeTrackerSize;
    private final Supplier<Boolean>        deleteExcessBits;
    private final Supplier<Double> lightFactorMultiplier;

    // Chisels & Bits Retro features (default on, synced to clients).
    private final Supplier<Boolean> retroFineBits;
    private final Supplier<Integer> retroMaxFineResolution;
    private final Supplier<Integer> retroMaxFineCellsPerBlock;
    private final Supplier<Boolean> retroTextTool;
    private final Supplier<Integer> retroMaxTextTemplateBlocks;

    public ServerConfiguration() {
        final IConfigurationBuilder builder = IConfigurationManager.getInstance().createBuilder(
          ConfigurationType.SYNCED, Constants.MOD_ID + "-server"
        );

        blockListRandomTickingBlocks = builder.defineBoolean("balancing.blacklist-random-ticking-blocks", false);
        compatibilityMode = builder.defineBoolean("balancing.enable-compatibility-mode", false);
        bagStackSize = builder.defineInteger("balancing.bit-bag-stack-size", 512, 64, Integer.MAX_VALUE);
        bitSize = builder.defineEnum("style.bit-size", StateEntrySize.ONE_SIXTEENTH);
        changeTrackerSize = builder.defineInteger("balancing.change-tracker-size", 20, 10, 40);
        deleteExcessBits = builder.defineBoolean("balancing.delete-excess-bits", true);
        lightFactorMultiplier = builder.defineDouble("balancing.light-factor-multiplier", 1,0, 4096);

        retroFineBits = builder.defineBoolean("retro.enable-fine-bits", true);
        retroMaxFineResolution = builder.defineInteger("retro.max-fine-resolution", 128, 16, 128);
        retroMaxFineCellsPerBlock = builder.defineInteger("retro.max-fine-cells-per-block", 1024, 0, 4096);
        retroTextTool = builder.defineBoolean("retro.enable-text-tool", true);
        retroMaxTextTemplateBlocks = builder.defineInteger("retro.max-text-template-blocks", 128, 1, 4096);

        builder.setup();
    }

    @Override
    public Supplier<Boolean> getBlackListRandomTickingBlocks()
    {
        return blockListRandomTickingBlocks;
    }

    @Override
    public Supplier<Boolean> getCompatabilityMode()
    {
        return compatibilityMode;
    }

    @Override
    public Supplier<Integer> getBagStackSize()
    {
        return bagStackSize;
    }

    @Override
    public Supplier<StateEntrySize> getBitSize()
    {
        // Chisels & Bits Retro: the fine sizes are chiseling resolutions, never a storage size.
        return () -> {
            final StateEntrySize size = bitSize.get();
            return size.getBitsPerBlockSide() > 16 ? StateEntrySize.ONE_SIXTEENTH : size;
        };
    }

    public Supplier<Boolean> getRetroFineBits()
    {
        return retroFineBits;
    }

    public Supplier<Integer> getRetroMaxFineResolution()
    {
        return retroMaxFineResolution;
    }

    public Supplier<Integer> getRetroMaxFineCellsPerBlock()
    {
        return retroMaxFineCellsPerBlock;
    }

    public Supplier<Boolean> getRetroTextTool()
    {
        return retroTextTool;
    }

    public Supplier<Integer> getRetroMaxTextTemplateBlocks()
    {
        return retroMaxTextTemplateBlocks;
    }

    @Override
    public Supplier<Integer> getChangeTrackerSize()
    {
        return changeTrackerSize;
    }

    @Override
    public Supplier<Boolean> getDeleteExcessBits()
    {
        return deleteExcessBits;
    }

    @Override
    public Supplier<Double> getLightFactorMultiplier()
    {
        return lightFactorMultiplier;
    }
}
