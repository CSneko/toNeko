package org.cneko.toneko.common.mod;

import net.fabricmc.fabric.api.command.v2.ArgumentTypeRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import org.cneko.toneko.common.mod.settlement.SettlementData;
import org.cneko.toneko.common.mod.settlement.SettlementEvents;
import org.cneko.toneko.common.mod.mail.MailService;
import net.minecraft.commands.synchronization.SingletonArgumentInfo;
import org.cneko.toneko.common.mod.ai.proactive.NekoProactiveTriggers;
import org.cneko.toneko.common.mod.ai.actions.NekoActionExecutor;
import org.cneko.toneko.common.mod.ai.Prompts;
import org.cneko.toneko.common.mod.ai.provider.AIServiceProviderRegistry;
import org.cneko.toneko.common.mod.commands.arguments.CustomStringArgument;
import org.cneko.toneko.common.mod.commands.arguments.NekoArgument;
import org.cneko.toneko.common.mod.api.BaseLevelFactor;
import org.cneko.toneko.common.mod.api.BedRestingPlayer;
import org.cneko.toneko.common.mod.api.CombatLevelFactor;
import org.cneko.toneko.common.mod.api.ExplorationLevelFactor;
import org.cneko.toneko.common.mod.api.FishingLevelFactor;
import org.cneko.toneko.common.mod.api.HomesteadLevelFactor;
import org.cneko.toneko.common.mod.api.InteractionLevelFactor;
import org.cneko.toneko.common.mod.api.NekoLevelRegistry;
import org.cneko.toneko.common.mod.genetics.ToNekoAlleles;
import org.cneko.toneko.common.mod.genetics.ToNekoLocus;
import org.cneko.toneko.common.mod.quirks.ToNekoQuirks;
import org.cneko.toneko.common.util.scheduled.FabricSchedulerPoolImpl;
import org.cneko.toneko.common.util.scheduled.SchedulerPoolProvider;

import static org.cneko.toneko.common.mod.util.ResourceLocationUtil.toNekoLoc;

public class ModBootstrap {
    public static void bootstrap() {
        BedRestingPlayer.init();
        SettlementEvents.init();
        ServerTickEvents.START_SERVER_TICK.register(SettlementData::tick);
        ServerTickEvents.START_SERVER_TICK.register(MailService::tickServer);
        SchedulerPoolProvider.INSTANCE = new FabricSchedulerPoolImpl();
        ArgumentTypeRegistry.registerArgumentType(
                toNekoLoc("neko"),
                NekoArgument.class, SingletonArgumentInfo.contextFree(NekoArgument::neko));
        ArgumentTypeRegistry.registerArgumentType(
                toNekoLoc("custom_string"),
                CustomStringArgument.class,SingletonArgumentInfo.contextFree(CustomStringArgument::replaceWord)
        );
        Prompts.init();
        NekoActionExecutor.registerDefaults();
        NekoProactiveTriggers.init();
        AIServiceProviderRegistry.init();
        ToNekoQuirks.init();
        ToNekoLocus.init();
        ToNekoAlleles.init();

        NekoLevelRegistry.register(new BaseLevelFactor());
        NekoLevelRegistry.register(new InteractionLevelFactor());
        NekoLevelRegistry.register(new CombatLevelFactor());
        NekoLevelRegistry.register(new ExplorationLevelFactor());
        NekoLevelRegistry.register(new FishingLevelFactor());
        NekoLevelRegistry.register(new HomesteadLevelFactor());
    }
}
