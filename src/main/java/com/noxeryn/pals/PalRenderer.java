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
import net.minecraft.world.entity.LivingEntity;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;

/** Draws a smooth triangle mesh baked from the original 3D model. */
public class PalRenderer extends EntityRenderer<PalEntity, PalRenderState> {
    private final Identifier texture;
    private final String name;
    private final float[] mesh; // x y z nx ny nz u v, three vertices per triangle

    public PalRenderer(EntityRendererProvider.Context context, String name) {
        super(context);
        this.name = name;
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
        state.pal = entity;
        state.partialTick = partialTick;
    }

    @Override
    public void submit(PalRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        super.submit(state, poseStack, collector, camera);

        float yaw = state.yaw;
        float hop = Math.abs(Mth.sin(state.walkPos)) * 0.15f * Math.min(1f, state.walkSpeed);
        float stretch = 1f;
        float roll = 0f; // lean left and right
        float flip = 0f; // somersault
        if (state.dancing) {
            float age = state.ageInTicks;
            switch (name) {
                case "mango" -> {
                    // squash and spin
                    float t = age * 0.4f;
                    hop = Math.abs(Mth.sin(t)) * 0.25f;
                    stretch = 1f + Mth.sin(t * 2f) * 0.2f;
                    yaw += age * 12f;
                }
                case "kitten" -> {
                    // side to side shuffle
                    float t = age * 0.3f;
                    hop = Math.abs(Mth.sin(t * 2f)) * 0.12f;
                    roll = Mth.sin(t) * 25f;
                    yaw += Mth.sin(t * 0.5f) * 30f;
                }
                default -> {
                    // big jumps with a somersault every second jump
                    float phase = age % 40f;
                    float part = (phase % 20f) / 20f;
                    hop = Mth.sin(part * Mth.PI) * 0.9f;
                    if (phase >= 20f) flip = part * 360f;
                    stretch = 1f + Mth.sin(part * Mth.PI) * 0.08f;
                }
            }
        }

        float rad = -yaw * Mth.DEG_TO_RAD;
        float cos = Mth.cos(rad), sin = Mth.sin(rad);
        float lift = hop, scaleY = stretch;
        int light = state.lightCoords;
        float rollRad = roll * Mth.DEG_TO_RAD, flipRad = flip * Mth.DEG_TO_RAD;
        float[] turn = {Mth.cos(rollRad), Mth.sin(rollRad), Mth.cos(flipRad), Mth.sin(flipRad)};
        poseStack.pushPose();
        patPat(state, poseStack);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(texture),
                (pose, buffer) -> draw(pose, buffer, cos, sin, lift, scaleY, turn, light));
        poseStack.popPose();
    }

    // PatPat only removes its hand for vanilla-style renderers, so ask it to here.
    // Reflection keeps this mod working when PatPat is not installed.
    private static final Method PAT_PAT = findPatPat();

    private static Method findPatPat() {
        try {
            return Class.forName("net.lopymine.patpat.client.render.PatPatClientRenderer")
                    .getMethod("scaleEntityIfPatted", LivingEntity.class, PoseStack.class, float.class);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static void patPat(PalRenderState state, PoseStack poseStack) {
        if (PAT_PAT == null || state.pal == null) return;
        try {
            PAT_PAT.invoke(null, state.pal, poseStack, state.partialTick);
        } catch (ReflectiveOperationException e) {
            System.err.println("[NoxPals] PatPat call failed: " + e.getMessage());
        }
    }

    private void draw(PoseStack.Pose pose, VertexConsumer buffer, float cos, float sin, float lift, float scaleY, float[] turn, int light) {
        float rc = turn[0], rs = turn[1], fc = turn[2], fs = turn[3];
        float centre = 0.7f;
        // the render type draws quads, so the third corner of each triangle is repeated
        for (int triangle = 0; triangle < mesh.length; triangle += 24) {
            for (int corner = 0; corner < 4; corner++) {
                int i = triangle + Math.min(corner, 2) * 8;
                // lean around the feet
                float height = mesh[i + 1] * scaleY;
                float x = mesh[i] * rc - height * rs;
                float y = mesh[i] * rs + height * rc;
                float nx = mesh[i + 3] * rc - mesh[i + 4] * rs;
                float ny = mesh[i + 3] * rs + mesh[i + 4] * rc;
                // somersault around the middle of the body
                float z = (y - centre) * fs + mesh[i + 2] * fc;
                y = (y - centre) * fc - mesh[i + 2] * fs + centre;
                float nz = ny * fs + mesh[i + 5] * fc;
                ny = ny * fc - mesh[i + 5] * fs;

                buffer.addVertex(pose, x * cos + z * sin, y + lift, z * cos - x * sin)
                        .setColor(-1)
                        .setUv(mesh[i + 6], mesh[i + 7])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light)
                        .setNormal(pose, nx * cos + nz * sin, ny, nz * cos - nx * sin);
            }
        }
    }
}
