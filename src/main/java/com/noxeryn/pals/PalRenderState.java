package com.noxeryn.pals;

import net.minecraft.client.renderer.entity.state.EntityRenderState;

public class PalRenderState extends EntityRenderState {
    float yaw;
    float walkPos;
    float walkSpeed;
    boolean dancing;
    PalEntity entity;
    float partialTick;
}
