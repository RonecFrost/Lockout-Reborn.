package dev.lockoutreborn;

import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

@EventBusSubscriber(modid="lockoutreborn",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class ClientKeys {
    public static final KeyMapping TOGGLE=new KeyMapping("key.lockoutreborn.toggle_hud",KeyConflictContext.IN_GAME,InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_H,"key.categories.lockoutreborn");
    @SubscribeEvent public static void register(RegisterKeyMappingsEvent event){event.register(TOGGLE);}
}
