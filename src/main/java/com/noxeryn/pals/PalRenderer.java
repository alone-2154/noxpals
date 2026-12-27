package com.noxeryn.pals;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Draws a smooth triangle mesh baked from the original 3D model. */
public class PalRenderer extends EntityRenderer<PalEntity, PalRenderState> {
    private final Identifier texture;
    private final float[] mesh; // x y z nx ny nz u v, three vertices per triangle

    public PalRenderer(EntityRendererProvider.Context context, String name) {
        super(context);
        texture = Pals.id("textures/entity/" + name + ".png");
        mesh = load(name);
    }

    private static float[] load(String name) {
        try (InputStream raw = PalRenderer.class.getResourceAsStream("/assets/noxpals/meshes/" + name + ".bin");
             DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(raw))) {
            float[] data = new float[in.readInt() * 8];
            for (int i = 0; i < data.length; i++) data[i] = in.readFloat();
            return data;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load mesh " + name, e);
        }
    }

    @Override
    public PalRenderState createRenderState() {
        return new PalRenderState();
    }

    @Override
    public void extractRenderState(PalEntity entity, PalRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.yaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        state.walkPos = entity.walkAnimation.position(partialTick);
        state.walkSpeed = entity.walkAnimation.speed(partialTick);
        state.dancing = entity.danceTicks > 0;
        state.entity = entity;
        state.partialTick = partialTick;
    }

    @Override
    public void submit(PalRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        super.submit(state, poseStack, collector, camera);

        float yaw = state.yaw;
        float hop = Math.abs(Mth.sin(state.walkPos)) * 0.15f * Math.min(1f, state.walkSpeed);
        float stretch = 1f;
        if (state.dancing) {
            float t = state.ageInTicks * 0.35f;
            hop = Math.abs(Mth.sin(t)) * 0.5f;
            stretch = 1f + Mth.sin(t * 2f) * 0.08f;
            float phase = state.ageInTicks % 100f;
            yaw += phase < 20f ? phase * 18f : Mth.sin(t * 0.5f) * 40f;
        }

        float rad = -yaw * Mth.DEG_TO_RAD;
        float cos = Mth.cos(rad), sin = Mth.sin(rad);
        float lift = hop, scaleY = stretch;
        int light = state.lightCoords;
        poseStack.pushPose();
        squishIfPatted(state, poseStack);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(texture),
                (pose, buffer) -> draw(pose, buffer, cos, sin, lift, scaleY, light));
        poseStack.popPose();
    }

    // PatPat only squishes vanilla-style renderers, and it is also where a finished pat gets removed.
    // Without this call the hand never goes away. Looked up by name so the mod still works without PatPat.
    private static final java.lang.reflect.Method PATPAT = findPatPat();

    private static java.lang.reflect.Method findPatPat() {
        try {
            return Class.forName("net.lopymine.patpat.client.render.PatPatClientRenderer").getMethod(
                    "scaleEntityIfPatted", net.minecraft.world.entity.LivingEntity.class, PoseStack.class, float.class);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static void squishIfPatted(PalRenderState state, PoseStack poseStack) {
        if (PATPAT == null) return;
        try {
            PATPAT.invoke(null, state.entity, poseStack, state.partialTick);
        } catch (ReflectiveOperationException e) {
            System.err.println("[NoxPals] PatPat call failed: " + e);
        }
    }

    private void draw(PoseStack.Pose pose, VertexConsumer buffer, float cos, float sin, float lift, float scaleY, int light) {
        // the render type draws quads, so the third corner of each triangle is repeated
        for (int triangle = 0; triangle < mesh.length; triangle += 24) {
            for (int corner = 0; corner < 4; corner++) {
                int i = triangle + Math.min(corner, 2) * 8;
                float x = mesh[i], z = mesh[i + 2], nx = mesh[i + 3], nz = mesh[i + 5];
                buffer.addVertex(pose, x * cos + z * sin, mesh[i + 1] * scaleY + lift, z * cos - x * sin)
                        .setColor(-1)
                        .setUv(mesh[i + 6], mesh[i + 7])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light)
                        .setNormal(pose, nx * cos + nz * sin, mesh[i + 4], nz * cos - nx * sin);
            }
        }
    }
}
