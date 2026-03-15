package dev.sebastianb.starship.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public class ShipWorldRenderer {

    public static void renderRemoteShips(MatrixStack matrices, Matrix4f projectionMatrix,
                                          float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) return;

        ClientShipManager manager = ClientShipManager.INSTANCE;
        manager.detectLocalShip(client);

        ClientShipManager.ClientShipState localShip = manager.getLocalShip();
        if (localShip == null) return;

        Collection<ClientShipManager.ClientShipState> remoteShips = manager.getRemoteShips();
        if (remoteShips.isEmpty()) return;

        // Rebuild dirty meshes, hull VBOs, and fake entity instances.
        for (ClientShipManager.ClientShipState ship : remoteShips) {
            if (ship.blocksDirty && !ship.blocks.isEmpty()) {
                if (ship.mesh != null) ship.mesh.close();
                ship.mesh = ShipBlockMeshBuilder.buildMesh(ship.blocks);
                ship.blocksDirty = false;
                ship.hullDirty   = true;
            }
            if (ship.hullDirty && ship.mesh != null && ship.blockBounds != null) {
                if (ship.mesh.hullBuffer != null) {
                    ship.mesh.hullBuffer.close();
                    ship.mesh.hullBuffer = null;
                }
                ship.mesh.hullBuffer = ShipBlockMeshBuilder.buildHullMesh(ship.blockBounds, ship.anchor);
                ship.hullDirty = false;
            }
            // Create fake entities for any newly arrived snapshots.
            for (ClientShipManager.EntitySnapshot snap : ship.entities) {
                if (snap.fakeEntity == null) {
                    snap.fakeEntity = createFakeEntity(snap, client);
                }
            }
        }

        Camera camera      = client.gameRenderer.getCamera();
        Vec3d cameraPos    = camera.getPos();
        Vec3d localRenderPos = lerp(localShip.prevRenderPos, localShip.renderPos, tickDelta);

        for (ClientShipManager.ClientShipState remoteShip : remoteShips) {
            if (remoteShip.mesh == null || remoteShip.mesh.vertexBuffer == null) continue;

            Vec3d remoteRenderPos = lerp(remoteShip.prevRenderPos, remoteShip.renderPos, tickDelta);
            Vec3d offset = remoteRenderPos.subtract(localRenderPos).multiply(16.0);

            float remoteYaw   = lerpAngle(remoteShip.prevRenderYaw,   remoteShip.renderYaw,   tickDelta);
            float remotePitch = lerpAngle(remoteShip.prevRenderPitch,  remoteShip.renderPitch, tickDelta);
            float localYaw    = lerpAngle(localShip.prevRenderYaw,     localShip.renderYaw,    tickDelta);
            float localPitch  = lerpAngle(localShip.prevRenderPitch,   localShip.renderPitch,  tickDelta);
            float relativeYaw = remoteYaw - localYaw;

            // Rotate the space offset by R_local⁻¹ = Rx(localPitch)·Ry(localYaw) to get the
            // remote ship's world position in the local ship's dimension frame.
            // Ship rotation matrix R = Ry(-yaw)·Rx(-pitch)  →  R⁻¹ = Rx(pitch)·Ry(yaw).
            double cosY = Math.cos(Math.toRadians(localYaw));
            double sinY = Math.sin(Math.toRadians(localYaw));
            double cosP = Math.cos(Math.toRadians(localPitch));
            double sinP = Math.sin(Math.toRadians(localPitch));

            // Step 1: Ry(localYaw)
            double ox1 =  offset.x * cosY + offset.z * sinY;
            double oy1 =  offset.y;
            double oz1 = -offset.x * sinY + offset.z * cosY;

            // Step 2: Rx(localPitch)
            double ox2 = ox1;
            double oy2 = oy1 * cosP - oz1 * sinP;
            double oz2 = oy1 * sinP + oz1 * cosP;

            double rx = ox2 - cameraPos.x + localShip.anchor.getX();
            double ry = oy2 - cameraPos.y + localShip.anchor.getY();
            double rz = oz2 - cameraPos.z + localShip.anchor.getZ();

            // Distance fade-out.
            double dist = Math.sqrt(rx*rx + ry*ry + rz*rz);
            float alpha = 1.0f;
            if (dist > 300.0) alpha = (float) Math.max(0.0, 1.0 - (dist - 300.0) / 200.0);
            if (alpha <= 0.01f) continue;

            renderShip(matrices, projectionMatrix, remoteShip,
                       rx, ry, rz, relativeYaw, remotePitch, localPitch, alpha, tickDelta);
        }
    }

    // -------------------------------------------------------------------------
    // Per-ship render
    // -------------------------------------------------------------------------

    private static void renderShip(MatrixStack matrices, Matrix4f proj,
                                    ClientShipManager.ClientShipState ship,
                                    double rx, double ry, double rz,
                                    float relativeYaw, float remotePitch, float localPitch,
                                    float alpha, float tickDelta) {
        matrices.push();
        matrices.translate(rx, ry, rz);
        // Full 3-D relative rotation: R_rel = Rx(localPitch) · Ry(-relativeYaw) · Rx(-remotePitch)
        // = R_local⁻¹ · R_remote  (transforms remote-local block coords into local-ship view space)
        // MatrixStack multiplications are post-multiplied, so the last call is applied to
        // the vertex first — giving the correct composition order:
        //   1st: undo remote ship's pitch (Rx(-remotePitch))
        //   2nd: apply yaw difference     (Ry(-relativeYaw))
        //   3rd: apply local ship's pitch (Rx(localPitch))
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(localPitch));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-relativeYaw));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-remotePitch));

        Matrix4f mv = matrices.peek().getPositionMatrix();

        if (StencilHelper.stencilAvailable && ship.mesh.hullBuffer != null) {
            renderStencilClipped(matrices, mv, proj, ship, alpha, tickDelta);
        } else {
            renderDepthOnly(mv, proj, ship, alpha);
            renderFakeEntities(matrices, ship.entities, tickDelta);
        }

        RenderSystem.enableCull();
        matrices.pop();
    }

    // -------------------------------------------------------------------------
    // Stencil path  (3 passes)
    // -------------------------------------------------------------------------

    private static void renderStencilClipped(MatrixStack matrices, Matrix4f mv, Matrix4f proj,
                                              ClientShipManager.ClientShipState ship,
                                              float alpha, float tickDelta) {
        // ── Pass 1 ── Stamp stencil = 1 where the hull AABB is visible (depth test on).
        GL11.glEnable(GL11.GL_STENCIL_TEST);
        GL11.glStencilMask(0xFF);
        GL11.glStencilFunc(GL11.GL_ALWAYS, 1, 0xFF);
        GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_REPLACE);
        GL11.glColorMask(false, false, false, false);
        GL11.glDepthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();

        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        ship.mesh.hullBuffer.bind();
        ship.mesh.hullBuffer.draw(mv, proj, RenderSystem.getShader());
        VertexBuffer.unbind();

        // ── Pass 2 ── Render block mesh only inside stencil = 1.
        GL11.glStencilFunc(GL11.GL_EQUAL, 1, 0xFF);
        GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
        GL11.glStencilMask(0x00);
        GL11.glColorMask(true, true, true, true);
        GL11.glDepthMask(true);

        RenderSystem.setShaderTexture(0, net.minecraft.client.texture.SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        RenderSystem.setShader(GameRenderer::getPositionColorTexLightmapProgram);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();

        if (alpha < 1.0f) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
        }
        RenderSystem.setShaderColor(1f, 1f, 1f, alpha);

        ship.mesh.vertexBuffer.bind();
        ship.mesh.vertexBuffer.draw(mv, proj, RenderSystem.getShader());
        VertexBuffer.unbind();

        if (alpha < 1.0f) RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

        // ── Pass 2.5 ── Fake entities inside stencil = 1.
        // Stencil is still GL_EQUAL 1 / mask 0x00 from pass 2; entity rendering is
        // automatically clipped to the hull footprint.
        renderFakeEntities(matrices, ship.entities, tickDelta);
        // Restore stencil state that entity rendering may have perturbed.
        GL11.glEnable(GL11.GL_STENCIL_TEST);
        GL11.glStencilFunc(GL11.GL_EQUAL, 1, 0xFF);
        GL11.glStencilMask(0x00);

        // ── Pass 3 ── Clear the stencil back to 0 using the hull geometry.
        GL11.glStencilMask(0xFF);
        GL11.glStencilFunc(GL11.GL_ALWAYS, 0, 0xFF);
        GL11.glStencilOp(GL11.GL_ZERO, GL11.GL_ZERO, GL11.GL_ZERO);
        GL11.glColorMask(false, false, false, false);
        GL11.glDepthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();

        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        ship.mesh.hullBuffer.bind();
        ship.mesh.hullBuffer.draw(mv, proj, RenderSystem.getShader());
        VertexBuffer.unbind();

        // Restore all GL state.
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        GL11.glStencilMask(0xFF);
        GL11.glColorMask(true, true, true, true);
        GL11.glDepthMask(true);
        RenderSystem.enableDepthTest();
    }

    // -------------------------------------------------------------------------
    // Depth-only fallback (no stencil buffer available)
    // -------------------------------------------------------------------------

    private static void renderDepthOnly(Matrix4f mv, Matrix4f proj,
                                         ClientShipManager.ClientShipState ship,
                                         float alpha) {
        RenderSystem.setShaderTexture(0, net.minecraft.client.texture.SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        RenderSystem.setShader(GameRenderer::getPositionColorTexLightmapProgram);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.setShaderColor(1f, 1f, 1f, alpha);

        if (alpha < 1.0f) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
        }

        ship.mesh.vertexBuffer.bind();
        ship.mesh.vertexBuffer.draw(mv, proj, RenderSystem.getShader());
        VertexBuffer.unbind();

        if (alpha < 1.0f) RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.disableCull();
    }

    // -------------------------------------------------------------------------
    // Fake entity rendering
    // -------------------------------------------------------------------------

    /**
     * Renders all fake entity instances using the vanilla EntityRenderDispatcher.
     * The MatrixStack is already translated + rotated to ship-local space, so entity
     * relPos offsets place each entity correctly within the ship.
     * Uses full-bright lighting since the remote ship's dimension light data is unavailable.
     */
    private static void renderFakeEntities(MatrixStack matrices,
                                            List<ClientShipManager.EntitySnapshot> entities,
                                            float tickDelta) {
        if (entities.isEmpty()) return;

        boolean hasAny = false;
        for (ClientShipManager.EntitySnapshot snap : entities) {
            if (snap.fakeEntity != null) { hasAny = true; break; }
        }
        if (!hasAny) return;

        MinecraftClient client = MinecraftClient.getInstance();
        EntityRenderDispatcher dispatcher = client.getEntityRenderDispatcher();
        VertexConsumerProvider.Immediate immediate = client.getBufferBuilders().getEntityVertexConsumers();
        int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        for (ClientShipManager.EntitySnapshot snap : entities) {
            if (snap.fakeEntity == null) continue;

            // Interpolate position and yaw between the previous and current tick values.
            double lx = snap.prevRelPos.x + (snap.relPos.x - snap.prevRelPos.x) * tickDelta;
            double ly = snap.prevRelPos.y + (snap.relPos.y - snap.prevRelPos.y) * tickDelta;
            double lz = snap.prevRelPos.z + (snap.relPos.z - snap.prevRelPos.z) * tickDelta;
            float lerpedYaw = lerpAngle(snap.prevYaw, snap.yaw, tickDelta);

            // Sync orientation on the fake entity — also snap the MC-internal prev* fields
            // so the entity renderer's own tickDelta lerp has zero delta (no spazzing).
            snap.fakeEntity.setYaw(lerpedYaw);
            snap.fakeEntity.prevYaw = lerpedYaw;
            snap.fakeEntity.setHeadYaw(lerpedYaw);
            snap.fakeEntity.setPitch(snap.pitch);
            snap.fakeEntity.prevPitch = snap.pitch;
            if (snap.fakeEntity instanceof LivingEntity living) {
                living.prevHeadYaw = lerpedYaw;
                living.bodyYaw     = lerpedYaw;
                living.prevBodyYaw = lerpedYaw;
            }
            try {
                dispatcher.render(snap.fakeEntity,
                        lx, ly, lz,
                        lerpedYaw, tickDelta, matrices, immediate, light);
            } catch (Exception ignored) {}
        }

        immediate.draw();

        // Restore RenderSystem state that entity rendering may have left in a non-standard condition.
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
    }

    // -------------------------------------------------------------------------
    // Fake entity factory
    // -------------------------------------------------------------------------

    /**
     * Constructs a client-side fake entity from a snapshot's NBT for use in rendering only.
     * The entity is never added to any world.
     */
    @Nullable
    private static Entity createFakeEntity(ClientShipManager.EntitySnapshot snap,
                                            MinecraftClient client) {
        if (client.world == null || snap.typeId == null) return null;

        if (snap.isPlayer) {
            GameProfile profile = resolvePlayerProfile(snap, client);
            if (profile == null) return null;
            OtherClientPlayerEntity fakePlayer = new OtherClientPlayerEntity(client.world, profile);
            if (snap.nbt != null) {
                try { fakePlayer.readNbt(snap.nbt); } catch (Exception ignored) {}
            }
            return fakePlayer;
        } else {
            EntityType<?> type = Registries.ENTITY_TYPE
                    .getOrEmpty(new Identifier(snap.typeId)).orElse(null);
            if (type == null) return null;
            Entity fake = type.create(client.world);
            if (fake != null && snap.nbt != null) {
                try { fake.readNbt(snap.nbt); } catch (Exception ignored) {}
            }
            return fake;
        }
    }

    /** Resolves a full GameProfile (with skin properties) for a remote player snapshot. */
    @Nullable
    private static GameProfile resolvePlayerProfile(ClientShipManager.EntitySnapshot snap,
                                                     MinecraftClient client) {
        if (client.getNetworkHandler() == null) return null;

        // Try by UUID from NBT first (gives us the skin properties).
        if (snap.nbt != null && snap.nbt.containsUuid("UUID")) {
            UUID uuid = snap.nbt.getUuid("UUID");
            var entry = client.getNetworkHandler().getPlayerListEntry(uuid);
            if (entry != null) return entry.getProfile();
        }

        // Fall back to lookup by name.
        if (snap.playerName != null) {
            var entry = client.getNetworkHandler().getPlayerListEntry(snap.playerName);
            if (entry != null) return entry.getProfile();
            // Minimal profile — correct name but default skin (Steve/Alex by UUID hash).
            return new GameProfile(UUID.randomUUID(), snap.playerName);
        }

        return null;
    }

    // -------------------------------------------------------------------------
    // Interpolation helpers
    // -------------------------------------------------------------------------

    private static Vec3d lerp(Vec3d prev, Vec3d cur, float t) {
        return new Vec3d(
            prev.x + (cur.x - prev.x) * t,
            prev.y + (cur.y - prev.y) * t,
            prev.z + (cur.z - prev.z) * t
        );
    }

    private static float lerpAngle(float prev, float cur, float t) {
        float diff = cur - prev;
        while (diff >  180f) diff -= 360f;
        while (diff < -180f) diff += 360f;
        return prev + diff * t;
    }
}
