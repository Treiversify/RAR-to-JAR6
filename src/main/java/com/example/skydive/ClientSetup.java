package com.example.skydive;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Skydive.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public class ClientSetup {
    static final KeyMapping KEY = new KeyMapping("key.skydive.pull", InputConstants.KEY_G, "key.categories.movement");
    static final KeyMapping DIVE = new KeyMapping("key.skydive.dive", InputConstants.KEY_R, "key.categories.movement");
    static final ResourceLocation TEX = new ResourceLocation(Skydive.ID, "textures/entity/canopy.png");
    static final Map<UUID, Float> OPENED_AT = new HashMap<>();

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent e) {
        e.register(KEY);
        e.register(DIVE);
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent t) -> {
            if (t.phase == TickEvent.Phase.END)
                while (KEY.consumeClick()) Skydive.NET.sendToServer(new Skydive.Pull(true));
            if (t.phase == TickEvent.Phase.END)
                while (DIVE.consumeClick()) Skydive.NET.sendToServer(new Skydive.Pull(false));
        });
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut l) -> {
            Skydive.CLIENT_OPEN.clear();
            OPENED_AT.clear();
        });
        MinecraftForge.EVENT_BUS.addListener(ClientSetup::render);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, ClientSetup::tilt);
    }

    static void tilt(RenderPlayerEvent.Pre e) {
        var p = e.getEntity();
        if (Skydive.CLIENT_OPEN.getOrDefault(p.getUUID(), 0) != Skydive.FALL) return;
        PoseStack s = e.getPoseStack();
        s.pushPose();
        s.translate(0, 0.9, 0);
        s.mulPose(Axis.YP.rotationDegrees(-p.yBodyRot));
        s.mulPose(Axis.XP.rotationDegrees(80));          // belly to earth
        s.mulPose(Axis.YP.rotationDegrees(p.yBodyRot));
        s.translate(0, -0.9, 0);
    }

    @SubscribeEvent
    public static void models(EntityRenderersEvent.AddLayers e) {
        for (String skin : e.getSkins()) {
            boolean slim = skin.equals("slim");
            LivingEntityRenderer<?, ?> r = e.getSkin(skin);
            var part = e.getEntityModels().bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER);
            ObfuscationReflectionHelper.setPrivateValue(LivingEntityRenderer.class, r,
                    new SkydiveModel(part, slim), "f_115290_"); // the renderer's model
        }
    }

    static void render(RenderPlayerEvent.Post e) {
        var p = e.getEntity();
        int state = Skydive.CLIENT_OPEN.getOrDefault(p.getUUID(), 0);
        if (state == Skydive.FALL) e.getPoseStack().popPose(); // undo tilt
        if (state != Skydive.CHUTE) { OPENED_AT.remove(p.getUUID()); return; }
        float now = p.tickCount + e.getPartialTick();
        float open = Math.min(1, (now - OPENED_AT.computeIfAbsent(p.getUUID(), k -> now)) / 10f);
        PoseStack s = e.getPoseStack();
        s.pushPose();
        s.mulPose(Axis.YP.rotationDegrees(-p.yBodyRot));
        s.translate(0, 1.4, 0);                                              // shoulders
        s.mulPose(Axis.ZP.rotationDegrees((float) Math.sin(now * 0.08f) * 4)); // sway
        s.scale(0.2f + 0.8f * open, open, 0.2f + 0.8f * open);               // unfurl
        VertexConsumer b = e.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(TEX));
        int light = e.getPackedLight(), n = 16;
        for (int i = 0; i < n; i++) {                                        // curved canopy
            float x0 = -2 + 4f * i / n, x1 = -2 + 4f * (i + 1) / n;
            float y0 = 2.8f - x0 * x0 * 0.18f, y1 = 2.8f - x1 * x1 * 0.18f;
            float u0 = (float) i / n, u1 = (float) (i + 1) / n;
            v(b, s, x0, y0, -1, u0, 0, light); v(b, s, x1, y1, -1, u1, 0, light);
            v(b, s, x1, y1, 1, u1, 1, light);  v(b, s, x0, y0, 1, u0, 1, light);
        }
        for (int x = -1; x <= 1; x += 2)                                     // cords
            for (int z = -1; z <= 1; z += 2) {
                v(b, s, x * 0.25f, 0, 0, 0, 0, light); v(b, s, x * 0.27f, 0, 0, .01f, 0, light);
                v(b, s, x * 2.02f, 2.08f, z, .01f, .01f, light); v(b, s, x * 2f, 2.08f, z, 0, .01f, light);
            }
        s.popPose();
    }

    static void v(VertexConsumer b, PoseStack s, float x, float y, float z, float u, float w, int light) {
        b.vertex(s.last().pose(), x, y, z).color(255, 255, 255, 255).uv(u, w)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(s.last().normal(), 0, 1, 0).endVertex();
    }
}
