package net.gouge;

import com.mojang.brigadier.Command;
import net.gouge.config.GougeConfig;
import net.gouge.physics.GripState;
import net.gouge.platform.GougePlatform;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(Gouge.MOD_ID)
public class Gouge {
    public static final String MOD_ID = "gouge";

    public Gouge() {
        GougePlatform.set(new ForgePlatform());
        GougeConfig.load();
        MinecraftForge.EVENT_BUS.register(this);
        if (FMLEnvironment.dist.isClient() && ModList.get().isLoaded("cloth_config")) {
            net.gouge.extern.cloth.ClothConfigBridge.register();
        }
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.isNoGravity()) {
            player.setNoGravity(false);
        }
    }

    @SubscribeEvent
    public void onPlayerDisconnect(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            player.setNoGravity(false);
            GripState.cleanup(player.getUUID());
        }
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("gouge")
                .requires(source -> source.hasPermission(2)
                        || (source.getServer().isSingleplayer()
                            && source.getEntity() instanceof ServerPlayer player
                            && source.getServer().isSingleplayerOwner(player.getGameProfile())))
                .then(Commands.literal("reload")
                        .executes(context -> {
                            GougeConfig.load();
                            context.getSource().sendSuccess(() -> Component.literal("Gouge config reloaded!"), true);
                            return Command.SINGLE_SUCCESS;
                        })));
    }
}
