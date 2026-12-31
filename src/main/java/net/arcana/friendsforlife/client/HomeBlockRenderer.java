package net.arcana.friendsforlife.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.arcana.friendsforlife.Init;
import net.arcana.friendsforlife.client.homeblock.ClientHomeBlock;
import net.arcana.friendsforlife.client.util.KeyHelper;
//? if >= 1.21 {
/*import net.arcana.friendsforlife.components.Components;
*///?}
import net.arcana.friendsforlife.items.CollarItem;
import net.arcana.friendsforlife.items.RosterItem;
import net.arcana.friendsforlife.util.CompatItemStack;
import net.arcana.friendsforlife.util.CompatResourceLocation;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
//? if >=26.1 {
/*import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
*///?} else
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;

public class HomeBlockRenderer {

    public static void render(PoseStack matrices, Camera camera) {

        Minecraft client = Minecraft.getInstance();
        ResourceKey<Level> dimKey = ClientHomeBlock.getDimKey();
        if (client.player != null) {
            BlockPos homeBlock = null;
            ItemStack item = client.player.getMainHandItem();

            // If holding roster, show default home block
            if (item.getItem() instanceof RosterItem) {
                assert client.level != null;
                if (client.level.dimension().equals(dimKey)
                        && KeyHelper.isAltDown()) {
                    homeBlock = ClientHomeBlock.get();
                }
            }

            // If holding collar, show that pet's home block
            else if (item.getItem() instanceof CollarItem && KeyHelper.isAltDown()) {
                assert client.level != null;

                //? if >=1.21 {
                /*var dimString = item.get(Components.HOME_DIM);
                if (dimString == null) {
                    return;
                }
                var dim = new CompatResourceLocation(dimString).unwrap();

                if (!CompatResourceLocation.ofKey(client.level.dimension()).equals(dim))
                    return;

                @SuppressWarnings("DataFlowIssue") long posLong = item.get(Components.HOME_POS);
                homeBlock = BlockPos.of(posLong);
                *///?} else {
                CompoundTag tag = CompatItemStack.getOrCreateTag(item);
                var dim = tag.contains("HomeDim")
                        ? new CompatResourceLocation(tag.getString("HomeDim")).unwrap()
                        : null;

                if (!CompatResourceLocation.ofKey(client.level.dimension()).equals(dim))
                    return;

                homeBlock = (tag.contains("HomePos"))
                        ? BlockPos.of(tag.getLong("HomePos"))
                        : null;
                //?}
            }

            if (homeBlock == null)
                return;

            if (matrices == null) {
                Init.LOGGER.warn("matrixStack() returned null. I don't think this should happen!");
                return;
            }
            matrices.pushPose();

            //? if <1.21.10 {


            RenderSystem.enablePolygonOffset();
            RenderSystem.polygonOffset(1f, -10f);
 
            //?}

            //? if >=26.1 {
            /*var cameraPos = camera.position();
            *///?} else
            var cameraPos = camera.getPosition();
            matrices.translate(
                    homeBlock.getX() - cameraPos.x,
                    homeBlock.getY() - cameraPos.y,
                    homeBlock.getZ() - cameraPos.z);

            VertexConsumer buffer = client.renderBuffers()
                    .bufferSource()
                    //? if >=26.1 {
                    /*.getBuffer(RenderTypes.lines());
                    *///?} else
                    .getBuffer(RenderType.lines());

            // Rainbow color pulse
            float time = (System.currentTimeMillis() % 5000) / 5000f;
            float r = (float) Math.sin(time * Math.PI * 2) * 0.5f + 0.5f;
            float g = (float) Math.sin(time * Math.PI * 2 + 2) * 0.5f + 0.5f;
            float b = (float) Math.sin(time * Math.PI * 2 + 4) * 0.5f + 0.5f;

            VoxelShape shape = Shapes.block();

            //? if >=26.1 {
            /*// Lines carry a width per vertex from 26.1; draw like vanilla's block outline, scaled for the window
            ShapeRenderer.renderShape(matrices, buffer, shape, 0, 0, 0, ARGB.colorFromFloat(1.0f, r, g, b),
                    client.getWindow().getAppropriateLineWidth());
            *///?} else if >=1.21.10 {
            /*PoseStack.Pose pose = matrices.last();
            Matrix4f matrix = pose.pose();

            shape.forAllEdges((x1, y1, z1, x2, y2, z2) -> {
                buffer.addVertex(matrix, (float) x1, (float) y1, (float) z1)
                        .setNormal(0, 0, 0)
                        .setColor(r, g, b, 1.0f);

                buffer.addVertex(matrix, (float) x2, (float) y2, (float) z2)
                        .setNormal(0, 0, 0)
                        .setColor(r, g, b, 1.0f);
            });
            *///?} else {
            LevelRenderer.renderVoxelShape(
                    matrices,
                    buffer,
                    shape,
                    0, 0, 0, // x, y, z offset inside matrix
                    r, g, b, // color
                    1.0f,
                    false
            );
            //?}

            //? if <1.21.10 {
            
            RenderSystem.polygonOffset(0f, 0f);
            RenderSystem.disablePolygonOffset();
             
            //?}

            matrices.popPose();
            client.renderBuffers().bufferSource().endBatch();
        }
    }

}