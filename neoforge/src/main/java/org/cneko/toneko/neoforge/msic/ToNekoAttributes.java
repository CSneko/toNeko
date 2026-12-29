package org.cneko.toneko.neoforge.msic;

import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import org.cneko.toneko.common.mod.entities.AdventurerNeko;
import org.cneko.toneko.common.mod.entities.ChristmasNekoEntity;
import org.cneko.toneko.common.mod.entities.CourierNekoEntity;
import org.cneko.toneko.common.mod.entities.CrystalNekoEntity;
import org.cneko.toneko.common.mod.entities.FightingNekoEntity;
import org.cneko.toneko.common.mod.entities.GhostNekoEntity;
import org.cneko.toneko.common.mod.entities.NoelleMaidNekoEntity;
import org.cneko.toneko.common.mod.entities.MushroomGirlEntity;
import org.cneko.toneko.common.mod.entities.RavennEntity;
import org.cneko.toneko.common.mod.entities.boss.mouflet.MoufletNekoBoss;
import org.cneko.toneko.neoforge.entities.ToNekoEntities;

import static org.cneko.toneko.common.mod.misc.ToNekoAttributes.MAX_NEKO_ENERGY;
import static org.cneko.toneko.common.mod.misc.ToNekoAttributes.NEKO_DEGREE;


public class ToNekoAttributes {

    public static void init(){
        org.cneko.toneko.common.mod.misc.ToNekoAttributes.init();
    }


    @SubscribeEvent
    public static void onRegisterAttributes(EntityAttributeModificationEvent event){
        event.add(EntityType.PLAYER,NEKO_DEGREE);
        event.add(EntityType.PLAYER,MAX_NEKO_ENERGY);
    }
    public static void registerAttributes(EntityAttributeCreationEvent event){
        event.put(ToNekoEntities.MUSHROOM_GIRL_HOLDER.get(), MushroomGirlEntity.createMushroomAttributes().build());
        event.put(ToNekoEntities.ADVENTURER_NEKO_HOLDER.get(), AdventurerNeko.createAdventurerNekoAttributes().build());
        event.put(ToNekoEntities.CHRISTMAS_NEKO_HOLDER.get(), ChristmasNekoEntity.createNekoAttributes().build());
        event.put(ToNekoEntities.COURIER_NEKO_HOLDER.get(), CourierNekoEntity.createNekoAttributes().build());
        event.put(ToNekoEntities.CRYSTAL_NEKO_HOLDER.get(), CrystalNekoEntity.createNekoAttributes().build());
        event.put(ToNekoEntities.GHOST_NEKO_HOLDER.get(), GhostNekoEntity.createGhostNekoAttributes().build());
        event.put(ToNekoEntities.FIGHTING_NEKO_HOLDER.get(), FightingNekoEntity.createFightingNekoAttributes().build());
        event.put(ToNekoEntities.MOUFLET_NEKO_BOSS_HOLDER.get(), MoufletNekoBoss.createMoufletNekoAttributes().build());
        event.put(ToNekoEntities.RAVENN_HOLDER.get(), RavennEntity.createRavennAttributes().build());
        event.put(ToNekoEntities.NOELLE_MAID_NEKO_HOLDER.get(), NoelleMaidNekoEntity.createNoelleAttributes().build());
    }


}
