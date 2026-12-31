package com.example.skydive;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;

public class SkydiveModel extends PlayerModel<AbstractClientPlayer> {
    public SkydiveModel(ModelPart root, boolean slim) { super(root, slim); }

    @Override
    public void setupAnim(AbstractClientPlayer p, float swing, float amount, float age, float yaw, float pitch) {
        super.setupAnim(p, swing, amount, age, yaw, pitch);
        int state = Skydive.CLIENT_OPEN.getOrDefault(p.getUUID(), 0);
        if (state == 0) return;
        float wind = (float) Math.sin(age * 0.9f) * 0.08f;
        if (state == Skydive.FALL) {                 // arched box position
            head.xRot -= 1.1f;
            pose(rightArm, -2.6f + wind, 0.7f);  pose(leftArm, -2.6f - wind, -0.7f);
            pose(rightLeg, 0.4f - wind, 0.35f);  pose(leftLeg, 0.4f + wind, -0.35f);
        } else {                                     // hands on the toggles
            pose(rightArm, -2.9f, 0.35f);        pose(leftArm, -2.9f, -0.35f);
            pose(rightLeg, -0.25f + wind, 0.08f); pose(leftLeg, -0.25f - wind, -0.08f);
        }
        hat.copyFrom(head);
        rightSleeve.copyFrom(rightArm); leftSleeve.copyFrom(leftArm);
        rightPants.copyFrom(rightLeg);  leftPants.copyFrom(leftLeg);
    }

    private static void pose(ModelPart part, float x, float z) {
        part.xRot = x; part.yRot = 0; part.zRot = z;
    }
}
