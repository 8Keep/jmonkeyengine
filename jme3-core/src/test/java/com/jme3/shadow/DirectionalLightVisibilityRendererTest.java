/*
 * Copyright (c) 2009-2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED
 * TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.shadow;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.material.MaterialDef;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.shader.VarType;
import com.jme3.system.NullRenderer;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DirectionalLightVisibilityRendererTest {

    @Test
    void validatesDepthBias() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();

        assertEquals(0.0005f, renderer.getDepthBias());
        renderer.setDepthBias(0.002f);
        assertEquals(0.002f, renderer.getDepthBias());
        assertThrows(IllegalArgumentException.class, () -> renderer.setDepthBias(-0.1f));
        assertThrows(IllegalArgumentException.class, () -> renderer.setDepthBias(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> renderer.setDepthBias(Float.POSITIVE_INFINITY));
    }

    @Test
    void worldDepthBiasIsOptionalAdditiveAndChecksReceiverSupportTransactionally() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        assertEquals(0f, renderer.getWorldDepthBias());
        assertEquals(0.0005f, renderer.getDepthBias());
        Material oldReceiver = receiverMaterial(false);
        renderer.addReceiver(oldReceiver);
        assertThrows(IllegalArgumentException.class, () -> renderer.setWorldDepthBias(0.5f));
        assertEquals(0f, renderer.getWorldDepthBias());
        renderer.setWorldDepthBias(0f);
        renderer.removeReceiver(oldReceiver);

        renderer.setWorldDepthBias(0.5f);
        assertEquals(0.5f, renderer.getWorldDepthBias());
        assertEquals(0.0005f, renderer.getDepthBias(), "world bias does not replace normalized bias");
        assertThrows(IllegalArgumentException.class, () -> renderer.addReceiver(oldReceiver));
        Material wrongType = receiverMaterial(false);
        wrongType.getMaterialDef().addMaterialParam(VarType.Float, "DirectionalShadowCascadeBias", 0f);
        assertThrows(IllegalArgumentException.class, () -> renderer.addReceiver(wrongType));
        Material receiver = receiverMaterial();
        renderer.addReceiver(receiver);
        assertTrue(renderer.removeReceiver(receiver));
        assertThrows(IllegalArgumentException.class, () -> renderer.setWorldDepthBias(-1f));
        assertThrows(IllegalArgumentException.class, () -> renderer.setWorldDepthBias(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> renderer.setWorldDepthBias(Float.POSITIVE_INFINITY));
    }

    @Test
    void zeroWorldBiasRejectsMistypedOptionalParameterAtRegistration() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        Material material = receiverMaterial(false);
        material.getMaterialDef().addMaterialParam(VarType.Float, "DirectionalShadowCascadeBias", 0f);
        assertEquals(0f, renderer.getWorldDepthBias());
        assertThrows(IllegalArgumentException.class, () -> renderer.addReceiver(material));
        assertFalse(renderer.removeReceiver(material), "invalid definitions must not claim the receiver");
        Material older = receiverMaterial(false);
        renderer.addReceiver(older);
        assertTrue(renderer.removeReceiver(older), "absence remains supported when world bias is zero");
    }

    @Test
    void mutatedOptionalTypeAtZeroBiasFailsBeforeAnyReceiverParameterPublication() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        renderer.setLight(new DirectionalLight(new Vector3f(-1f, -2f, -3f).normalizeLocal()));
        Material first = receiverMaterial(), second = receiverMaterial();
        renderer.addReceiver(first); renderer.addReceiver(second);
        ViewPort viewPort = casterViewPort(first);
        renderer.initialize(renderManager(EnumSet.of(Caps.GLSL150)), viewPort);
        second.getMaterialDef().addMaterialParam(VarType.Float, "DirectionalShadowCascadeBias", 0f);
        assertEquals(0f, renderer.getWorldDepthBias());
        assertThrows(IllegalArgumentException.class, () -> renderer.postQueue(viewPort.getQueue()));
        for (Material material : new Material[]{first, second}) {
            assertFalse((Boolean) material.getParamValue("UseDirectionalVisibility"));
            assertEquals(0f, (Float) material.getParamValue("DirectionalShadowBias"),
                    "even scalar receiver parameters must remain unpublished on type failure");
            assertTrue(material.getParam("DirectionalShadowCascadeBias") == null);
            assertTrue(material.getParam("DirectionalLightViewProjectionMatrix0") == null);
        }
        renderer.cleanup();
    }

    @Test
    void worldBiasRepresentsTheSameLightAxisDistanceAcrossFittedDepthRanges() {
        // Rotated depth axis with norm 2/100, followed by a 500-unit depth range.
        Matrix4f first = new Matrix4f();
        first.m20 = 0.012f; first.m21 = 0.016f; first.m22 = 0f;
        first.m23 = -0.7f;
        Matrix4f second = new Matrix4f();
        second.m20 = 0f; second.m21 = 0f; second.m22 = -0.004f;
        second.m23 = 0.2f;
        float firstBias = DirectionalLightVisibilityRenderer.worldDepthBiasToNormalized(first, 2f);
        float secondBias = DirectionalLightVisibilityRenderer.worldDepthBiasToNormalized(second, 2f);
        assertEquals(0.02f, firstBias, 1e-8f);
        assertEquals(0.004f, secondBias, 1e-8f);
        assertEquals(2f, firstBias * 100f, 1e-6f);
        assertEquals(2f, secondBias * 500f, 1e-6f);
        assertEquals(0f, DirectionalLightVisibilityRenderer.worldDepthBiasToNormalized(first, 0f));
    }

    @Test
    void rejectsNonfinitePerspectiveDegenerateAndUnrepresentableWorldBiasMappings() {
        assertThrows(IllegalArgumentException.class,
                () -> DirectionalLightVisibilityRenderer.worldDepthBiasToNormalized(null, 1f));
        Matrix4f matrix = new Matrix4f();
        matrix.m03 = Float.NaN;
        assertThrows(IllegalStateException.class,
                () -> DirectionalLightVisibilityRenderer.worldDepthBiasToNormalized(matrix, 1f));
        matrix.loadIdentity(); matrix.m23 = Float.POSITIVE_INFINITY;
        assertThrows(IllegalStateException.class,
                () -> DirectionalLightVisibilityRenderer.worldDepthBiasToNormalized(matrix, 1f));
        matrix.loadIdentity(); matrix.m32 = -1f;
        assertThrows(IllegalStateException.class,
                () -> DirectionalLightVisibilityRenderer.worldDepthBiasToNormalized(matrix, 1f));
        matrix.loadIdentity(); matrix.m22 = 0f;
        assertThrows(IllegalStateException.class,
                () -> DirectionalLightVisibilityRenderer.worldDepthBiasToNormalized(matrix, 1f));
        matrix.m22 = Float.MAX_VALUE;
        assertThrows(IllegalStateException.class,
                () -> DirectionalLightVisibilityRenderer.worldDepthBiasToNormalized(matrix, Float.MAX_VALUE));
        matrix.m22 = Float.MIN_VALUE;
        assertThrows(IllegalStateException.class,
                () -> DirectionalLightVisibilityRenderer.worldDepthBiasToNormalized(matrix, Float.MIN_VALUE));
    }

    @Test
    void validatesOptionalFilterAndCascadeBlendSettings() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();

        assertEquals(DirectionalLightVisibilityRenderer.ShadowFilterMode.LEGACY,
                renderer.getShadowFilterMode());
        assertEquals(0f, renderer.getCascadeBlendFraction());
        renderer.setShadowFilterMode(DirectionalLightVisibilityRenderer.ShadowFilterMode.PCF_5X5);
        renderer.setCascadeBlendFraction(0.2f);
        assertEquals(DirectionalLightVisibilityRenderer.ShadowFilterMode.PCF_5X5,
                renderer.getShadowFilterMode());
        assertEquals(0.2f, renderer.getCascadeBlendFraction());

        assertThrows(IllegalArgumentException.class, () -> renderer.setShadowFilterMode(null));
        assertThrows(IllegalArgumentException.class, () -> renderer.setCascadeBlendFraction(-0.01f));
        assertThrows(IllegalArgumentException.class, () -> renderer.setCascadeBlendFraction(0.2001f));
        assertThrows(IllegalArgumentException.class, () -> renderer.setCascadeBlendFraction(Float.NaN));
        assertThrows(IllegalArgumentException.class,
                () -> renderer.setCascadeBlendFraction(Float.POSITIVE_INFINITY));
    }

    @Test
    void rejectsNonfiniteCascadeSettingsBeforeNativeUse() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        assertThrows(IllegalArgumentException.class, () -> renderer.setLambda(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> renderer.setLambda(1.1f));
        assertThrows(IllegalArgumentException.class, () -> renderer.setShadowZExtend(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> renderer.setShadowZFadeLength(-1));
        renderer.setLight(new DirectionalLight(new Vector3f(0, -1, 0)));
        renderer.setShadowIntensity(Float.NaN);
        assertThrows(IllegalStateException.class, () -> renderer.postQueue(null));
    }

    @Test
    void restoresOwnedMaterialValuesWhenReceiverIsRemoved() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        Material material = receiverMaterial();
        material.setBoolean("UseDirectionalVisibility", false);
        material.setFloat("DirectionalShadowBias", 0.125f);
        Vector4f originalBias = new Vector4f(0.01f, 0.02f, 0.03f, 0.04f);
        material.setVector4("DirectionalShadowCascadeBias", originalBias);
        ColorRGBA originalSplits = new ColorRGBA(2f, 4f, 8f, 16f);
        material.setColor("DirectionalShadowSplits", originalSplits);
        material.setInt("DirectionalShadowFilterMode", 1);
        material.setFloat("DirectionalCascadeBlendFraction", 0.125f);
        material.setVector4("DirectionalCascadeBlendStarts", new Vector4f(1f, 2f, 3f, 4f));

        renderer.addReceiver(material);
        renderer.addReceiver(material);
        material.setBoolean("UseDirectionalVisibility", true);
        material.setFloat("DirectionalShadowBias", 0.5f);
        material.setVector4("DirectionalShadowCascadeBias", new Vector4f(1f, 1f, 1f, 1f));

        assertTrue(renderer.removeReceiver(material));
        assertFalse(renderer.removeReceiver(material));
        assertFalse((Boolean) material.getParamValue("UseDirectionalVisibility"));
        assertEquals(0.125f, (Float) material.getParamValue("DirectionalShadowBias"));
        assertEquals(originalSplits, material.getParamValue("DirectionalShadowSplits"));
        assertEquals(originalBias, material.getParamValue("DirectionalShadowCascadeBias"));
        assertEquals(1, (Integer) material.getParamValue("DirectionalShadowFilterMode"));
        assertEquals(0.125f, (Float) material.getParamValue("DirectionalCascadeBlendFraction"));
        assertEquals(new Vector4f(1f, 2f, 3f, 4f),
                material.getParamValue("DirectionalCascadeBlendStarts"));
        assertTrue(material.getParamValue("DirectionalShadowMap0") == null);
        assertTrue(material.getParamValue("DirectionalLightViewProjectionMatrix0") == null);
    }

    @Test
    void rejectsAlreadyEnabledMaterialAndDefinitionsWithoutFeatureParameters() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        Material enabled = receiverMaterial();
        enabled.setBoolean("UseDirectionalVisibility", true);
        assertThrows(IllegalArgumentException.class, () -> renderer.addReceiver(enabled));

        Material ordinary = new Material(new MaterialDef(assetManager(), "ordinary"));
        assertThrows(IllegalArgumentException.class, () -> renderer.addReceiver(ordinary));
    }

    @Test
    void acceptsOlderReceiverDefinitionsWithoutOptionalFilterAndBlendParameters() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        Material oldReceiver = receiverMaterial(false);

        renderer.addReceiver(oldReceiver);
        renderer.setShadowFilterMode(DirectionalLightVisibilityRenderer.ShadowFilterMode.PCF_5X5);
        renderer.setCascadeBlendFraction(0.1f);
        assertTrue(renderer.removeReceiver(oldReceiver));
        assertTrue(oldReceiver.getParam("DirectionalShadowCascadeBias") == null);
        assertTrue(oldReceiver.getParam("DirectionalShadowFilterMode") == null);
        assertTrue(oldReceiver.getParam("DirectionalCascadeBlendFraction") == null);
        assertTrue(oldReceiver.getParam("DirectionalCascadeBlendStarts") == null);
    }

    @Test
    void preventsMaterialSharingAcrossRendererInstances() {
        DirectionalLightVisibilityRenderer first = newRenderer();
        DirectionalLightVisibilityRenderer second = newRenderer();
        Material material = receiverMaterial();
        first.addReceiver(material);

        assertThrows(IllegalArgumentException.class, () -> second.addReceiver(material));
        assertTrue(first.removeReceiver(material));
        second.addReceiver(material);
        assertTrue(second.removeReceiver(material));
    }

    @Test
    void rejectsInvalidMutableSunDirectionBeforeRendering() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        DirectionalLight light = new DirectionalLight();
        light.getDirection().set(Float.NaN, 0f, 0f);
        renderer.setLight(light);

        assertThrows(IllegalStateException.class, () -> renderer.postQueue(null));
    }

    @Test
    void rejectsUnsupportedShaderCapsBeforeBindingViewport() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();

        assertThrows(UnsupportedOperationException.class,
                () -> renderer.initialize(renderManager(EnumSet.noneOf(Caps.class)), viewPort()));
        assertFalse(renderer.isInitialized());
    }

    @Test
    void rejectsFilteringModesTheReceiverShaderCannotRepresent() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        renderer.setEdgeFilteringMode(EdgeFilteringMode.Nearest);

        assertThrows(UnsupportedOperationException.class,
                () -> renderer.initialize(renderManager(EnumSet.of(Caps.GLSL150)), viewPort()));
        assertFalse(renderer.isInitialized());
    }

    @Test
    void orthographicSplitsRemainInViewDistanceUnitsForCasterSelection() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        renderer.setLight(new DirectionalLight(new Vector3f(-1f, -2f, -3f).normalizeLocal()));
        Camera camera = new Camera(800, 600);
        camera.setParallelProjection(true);
        camera.setFrustum(1f, 100f, -10f, 10f, 10f, -10f);
        camera.update();

        renderer.updateShadowCams(camera);

        assertTrue(renderer.splitsArray[1] > 1f);
        assertEquals(100f, renderer.splitsArray[2]);
    }

    @Test
    void cascadeNearHookUsesTheSameBoundedBlendBandAsReceiverSplits() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        renderer.setLight(new DirectionalLight(new Vector3f(-1f, -2f, -3f).normalizeLocal()));
        Camera camera = new Camera(800, 600);
        camera.setFrustumPerspective(45f, 4f / 3f, 1f, 100f);
        camera.update();
        renderer.updateShadowCams(camera);

        float split = renderer.splitsArray[1];
        float previous = renderer.splitsArray[0];
        assertEquals(split, renderer.getCascadeNearDepth(1, split));
        renderer.setCascadeBlendFraction(0.1f);
        assertEquals(split - (split - previous) * 0.1f,
                renderer.getCascadeNearDepth(1, split), 1e-6f);
        assertTrue(renderer.getCascadeNearDepth(1, split) < split);
        assertEquals(split, DirectionalLightVisibilityRenderer.calculateCascadeBlendStart(previous, split, 0f));
    }

    @Test
    void tentPcfHardwareGroupingAndRawTexelPathMatchDirectOracleAcrossUvPhasesAndEdges() {
        float[][] comparisons = new float[8][8];
        for (int y = 0; y < comparisons.length; y++) {
            for (int x = 0; x < comparisons[y].length; x++) {
                comparisons[y][x] = (x * 17 + y * 11 + x * y * 3) % 5 == 0 ? 0f : 1f;
            }
        }
        float[] uvPhases = {0f, 0.03125f, 0.09375f, 0.15625f, 0.5f, 0.84375f, 0.90625f, 0.96875f, 1f};

        for (float u : uvPhases) {
            for (float v : uvPhases) {
                float expected = directTentOracle(comparisons, u, v);
                assertEquals(expected, groupedHardwareTent(comparisons, u, v), 2e-6f,
                        "hardware pair grouping at UV " + u + ", " + v);
                assertEquals(expected, rawTexelTent(comparisons, u, v), 2e-6f,
                        "raw-depth texel path at UV " + u + ", " + v);
            }
        }
    }

    @Test
    void rejectsInvalidNearAndFarBeforeUpdatingShadowCameras() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        renderer.setLight(new DirectionalLight(new Vector3f(-1f, -2f, -3f).normalizeLocal()));
        Camera camera = new Camera(800, 600);
        camera.setFrustum(10f, 5f, -10f, 10f, 10f, -10f);

        assertThrows(IllegalStateException.class, () -> renderer.updateShadowCams(camera));
    }

    @Test
    void usesDepth24AndCleanupRestoresMaterialsAndReleasesOwnedResources() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        Material material = receiverMaterial();
        renderer.addReceiver(material);
        material.setBoolean("UseDirectionalVisibility", true);
        TrackingRenderer trackingRenderer = new TrackingRenderer();
        renderer.initialize(new RenderManager(trackingRenderer), viewPort());

        assertEquals(Image.Format.Depth24, renderer.shadowMaps[0].getImage().getFormat());
        assertEquals(Image.Format.Depth24, renderer.shadowMaps[1].getImage().getFormat());
        renderer.cleanup();

        assertFalse(renderer.isInitialized());
        assertFalse((Boolean) material.getParamValue("UseDirectionalVisibility"));
        assertEquals(2, trackingRenderer.deletedFrameBuffers);
        assertEquals(3, trackingRenderer.deletedImages);
        assertTrue(material.getParam("DirectionalShadowCascadeBias") == null,
                "cleanup clears an originally absent optional contribution");
        renderer.cleanup();
        assertEquals(2, trackingRenderer.deletedFrameBuffers);
        assertEquals(3, trackingRenderer.deletedImages);
        DirectionalLightVisibilityRenderer second = newRenderer();
        second.addReceiver(material);
        assertTrue(second.removeReceiver(material));
    }

    @Test
    void fittedCascadeIncludesCasterOutsideTheInitialLightFrustum() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        renderer.setLight(new DirectionalLight(new Vector3f(-1f, -2f, -3f).normalizeLocal()));
        ViewPort view = casterViewPort(receiverMaterial());
        renderer.initialize(renderManager(EnumSet.of(Caps.GLSL150)), view);
        renderer.updateShadowCams(view.getCamera());

        renderer.getOccludersToRender(0, renderer.shadowMapOccluders);
        assertEquals(1, renderer.shadowMapOccluders.size());
        Geometry caster = renderer.shadowMapOccluders.get(0);
        Camera cascade = renderer.getShadowCam(0);
        assertTrue(cascade.contains(caster.getWorldBound()) != Camera.FrustumIntersect.Outside);

        cascade.setProjectionMatrix(null);
        assertEquals(Camera.FrustumIntersect.Outside, cascade.contains(caster.getWorldBound()));
        renderer.cleanup();
    }

    @Test
    void restoresSceneFramebufferSizeAfterRenderingShadowMaps() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        renderer.setLight(new DirectionalLight(new Vector3f(-1f, -2f, -3f).normalizeLocal()));
        Material material = receiverMaterial();
        renderer.addReceiver(material);
        ViewPort scene = casterViewPort(material);
        scene.setOutputFrameBuffer(new FrameBuffer(480, 360, 1));
        TrackingRenderer target = new TrackingRenderer() {
            @Override
            public EnumSet<Caps> getCaps() {
                return EnumSet.of(Caps.GLSL150);
            }
        };
        renderer.initialize(new RenderManager(target), scene);
        renderer.postQueue(scene.getQueue());

        assertEquals(480, target.width);
        assertEquals(360, target.height);
        assertEquals(640, scene.getCamera().getWidth());
        assertEquals(480, scene.getCamera().getHeight());
        renderer.postFrame(null);
        renderer.cleanup();
    }

    @Test
    void enablesReceiversWhenCastersExistBeforeTheShadowQueueConsumesThem() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        renderer.setLight(new DirectionalLight(new Vector3f(-1f, -2f, -3f).normalizeLocal()));
        Material material = receiverMaterial();
        renderer.addReceiver(material);

        ViewPort viewPort = casterViewPort(material);
        renderer.initialize(renderManager(EnumSet.of(Caps.GLSL150)), viewPort);

        renderer.postQueue(viewPort.getQueue());

        assertTrue((Boolean) material.getParamValue("UseDirectionalVisibility"),
                "caster presence must be captured before renderShadowQueue clears the GeometryList");
        renderer.postFrame(null);
        assertFalse((Boolean) material.getParamValue("UseDirectionalVisibility"));
        renderer.cleanup();
    }

    @Test
    void publishesWorldBiasForEveryCascadeThenResetsItWhenDisabled() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();
        renderer.setLight(new DirectionalLight(new Vector3f(-1f, -2f, -3f).normalizeLocal()));
        renderer.setWorldDepthBias(0.37f);
        Material material = receiverMaterial();
        renderer.addReceiver(material);
        ViewPort viewPort = casterViewPort(material);
        renderer.initialize(renderManager(EnumSet.of(Caps.GLSL150)), viewPort);
        renderer.postQueue(viewPort.getQueue());
        Vector4f bias = (Vector4f) material.getParamValue("DirectionalShadowCascadeBias");
        assertTrue((Boolean) material.getParamValue("UseDirectionalVisibility"));
        for (int i = 0; i < 4; i++) {
            assertEquals(DirectionalLightVisibilityRenderer.worldDepthBiasToNormalized(
                    renderer.lightViewProjectionsMatrices[Math.min(i, 1)], 0.37f), bias.get(i));
        }
        assertEquals(renderer.getDepthBias(), (Float) material.getParamValue("DirectionalShadowBias"));
        renderer.postFrame(null);
        renderer.setWorldDepthBias(0f);
        renderer.postQueue(viewPort.getQueue());
        assertEquals(new Vector4f(), material.getParamValue("DirectionalShadowCascadeBias"));
        renderer.cleanup();
    }

    @Test
    void invalidWorldMappingLeavesAllReceiversDisabled() {
        DirectionalLightVisibilityRenderer renderer = new DirectionalLightVisibilityRenderer(assetManager(), 128, 2) {
            @Override
            protected void renderShadowMap(int index) {
                super.renderShadowMap(index);
                if (index == 1) lightViewProjectionsMatrices[index].m22 = Float.NaN;
            }
        };
        renderer.setLight(new DirectionalLight(new Vector3f(-1f, -2f, -3f).normalizeLocal()));
        renderer.setWorldDepthBias(0.37f);
        Material first = receiverMaterial(), second = receiverMaterial();
        renderer.addReceiver(first); renderer.addReceiver(second);
        ViewPort viewPort = casterViewPort(first);
        renderer.initialize(renderManager(EnumSet.of(Caps.GLSL150)), viewPort);
        assertThrows(IllegalStateException.class, () -> renderer.postQueue(viewPort.getQueue()));
        assertFalse((Boolean) first.getParamValue("UseDirectionalVisibility"));
        assertFalse((Boolean) second.getParamValue("UseDirectionalVisibility"));
        renderer.cleanup();
    }

    @Test
    void rejectsCloneAndSerializationEntryPoints() {
        DirectionalLightVisibilityRenderer renderer = newRenderer();

        assertThrows(UnsupportedOperationException.class, renderer::jmeClone);
        assertThrows(UnsupportedOperationException.class, () -> renderer.cloneFields(new Cloner(), renderer));
        assertThrows(IOException.class, () -> renderer.write(null));
        assertThrows(IOException.class, () -> renderer.read(null));
    }

    private static ViewPort casterViewPort(Material material) {
        Camera camera = new Camera(640, 480);
        camera.setFrustumPerspective(45f, 640f / 480f, 1f, 100f);
        camera.lookAt(new Vector3f(0f, 0f, -1f), Vector3f.UNIT_Y);
        camera.update();
        ViewPort viewPort = new ViewPort("caster-test", camera);
        Node scene = new Node("scene");
        Geometry casterAndReceiver = new Geometry("box", new Box(1f, 1f, 1f));
        casterAndReceiver.setLocalTranslation(0f, 0f, -10f);
        casterAndReceiver.setMaterial(material);
        casterAndReceiver.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
        scene.attachChild(casterAndReceiver);
        scene.updateGeometricState();
        viewPort.attachScene(scene);
        return viewPort;
    }

    private static DirectionalLightVisibilityRenderer newRenderer() {
        return new DirectionalLightVisibilityRenderer(assetManager(), 128, 2);
    }

    private static AssetManager assetManager() {
        return new DesktopAssetManager(true);
    }

    /** Direct five-by-five tent of bilinear comparison samples; outside is lit. */
    private static float directTentOracle(float[][] field, float u, float v) {
        int size = field.length;
        float px = u * size - 0.5f;
        float py = v * size - 0.5f;
        float sum = 0f;
        for (int y = -2; y <= 2; y++) {
            float wy = 3f - Math.abs(y);
            for (int x = -2; x <= 2; x++) {
                float wx = 3f - Math.abs(x);
                sum += bilinearComparison(field, px + x, py + y) * wx * wy;
            }
        }
        return sum / 81f;
    }

    private static float directSixTapWeight(int offset, float phase) {
        switch (offset) {
            case -2:
                return 1f - phase;
            case -1:
                return 2f - phase;
            case 0:
                return 3f - phase;
            case 1:
                return 2f + phase;
            case 2:
                return 1f + phase;
            case 3:
                return phase;
            default:
                throw new IllegalArgumentException("offset outside the tent footprint");
        }
    }

    /** Emulates the three bilinear pair centroids used by the hardware filter. */
    private static float groupedHardwareTent(float[][] field, float u, float v) {
        int size = field.length;
        float px = u * size - 0.5f;
        float py = v * size - 0.5f;
        float baseX = (float) Math.floor(px);
        float baseY = (float) Math.floor(py);
        float phaseX = px - baseX;
        float phaseY = py - baseY;
        float[] weightX = {3f - 2f * phaseX, 5f, 1f + 2f * phaseX};
        float[] weightY = {3f - 2f * phaseY, 5f, 1f + 2f * phaseY};
        float[] offsetX = {-2f + (2f - phaseX) / weightX[0],
            (2f + phaseX) / 5f, 2f + phaseX / weightX[2]};
        float[] offsetY = {-2f + (2f - phaseY) / weightY[0],
            (2f + phaseY) / 5f, 2f + phaseY / weightY[2]};
        float sum = 0f;
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 3; x++) {
                sum += bilinearComparison(field, baseX + offsetX[x], baseY + offsetY[y])
                        * weightX[x] * weightY[y];
            }
        }
        return sum / 81f;
    }

    /** Emulates the six-by-six texelFetch fallback. */
    private static float rawTexelTent(float[][] field, float u, float v) {
        int size = field.length;
        float px = u * size - 0.5f;
        float py = v * size - 0.5f;
        int baseX = (int) Math.floor(px);
        int baseY = (int) Math.floor(py);
        float phaseX = px - baseX;
        float phaseY = py - baseY;
        float sum = 0f;
        for (int y = -2; y <= 3; y++) {
            for (int x = -2; x <= 3; x++) {
                sum += comparisonAt(field, baseX + x, baseY + y)
                        * directSixTapWeight(x, phaseX) * directSixTapWeight(y, phaseY);
            }
        }
        return sum / 81f;
    }

    private static float bilinearComparison(float[][] field, float x, float y) {
        int baseX = (int) Math.floor(x);
        int baseY = (int) Math.floor(y);
        float phaseX = x - baseX;
        float phaseY = y - baseY;
        float lower = comparisonAt(field, baseX, baseY) * (1f - phaseX)
                + comparisonAt(field, baseX + 1, baseY) * phaseX;
        float upper = comparisonAt(field, baseX, baseY + 1) * (1f - phaseX)
                + comparisonAt(field, baseX + 1, baseY + 1) * phaseX;
        return lower * (1f - phaseY) + upper * phaseY;
    }

    private static float comparisonAt(float[][] field, int x, int y) {
        if (x < 0 || y < 0 || y >= field.length || x >= field[y].length) {
            return 1f;
        }
        return field[y][x];
    }

    private static Material receiverMaterial() {
        return receiverMaterial(true);
    }

    private static Material receiverMaterial(boolean includeOptionalParameters) {
        MaterialDef def = new MaterialDef(assetManager(), "directional-visibility-test");
        def.addMaterialParam(VarType.Boolean, "UseDirectionalVisibility", false);
        def.addMaterialParam(VarType.Boolean, "DirectionalHardwareShadows", false);
        def.addMaterialParam(VarType.Int, "DirectionalCascadeCount", 1);
        def.addMaterialParam(VarType.Float, "DirectionalShadowMapSize", 128f);
        def.addMaterialParam(VarType.Float, "DirectionalShadowBias", 0f);
        def.addMaterialParam(VarType.Float, "DirectionalShadowStrength", 0.7f);
        def.addMaterialParam(VarType.Vector4, "DirectionalShadowSplits", null);
        def.addMaterialParam(VarType.Vector2, "DirectionalShadowFade", null);
        if (includeOptionalParameters) {
            def.addMaterialParam(VarType.Vector4, "DirectionalShadowCascadeBias", null);
            def.addMaterialParam(VarType.Int, "DirectionalShadowFilterMode", 0);
            def.addMaterialParam(VarType.Float, "DirectionalCascadeBlendFraction", 0f);
            def.addMaterialParam(VarType.Vector4, "DirectionalCascadeBlendStarts", null);
        }
        for (int i = 0; i < 4; i++) {
            def.addMaterialParamTexture(VarType.Texture2D, "DirectionalShadowMap" + i, ColorSpace.Linear, null);
            def.addMaterialParam(VarType.Matrix4, "DirectionalLightViewProjectionMatrix" + i, null);
        }
        return new Material(def);
    }

    private static RenderManager renderManager(EnumSet<Caps> caps) {
        return new RenderManager(new TrackingRenderer() {
            @Override
            public EnumSet<Caps> getCaps() {
                return caps;
            }
        });
    }

    private static ViewPort viewPort() {
        return new ViewPort("test", new Camera(1, 1));
    }

    private static class TrackingRenderer extends NullRenderer {
        int deletedFrameBuffers;
        int deletedImages;
        int width, height;

        @Override
        public void setViewPort(int x, int y, int width, int height) {
            this.width = width;
            this.height = height;
        }

        @Override
        public void deleteFrameBuffer(FrameBuffer frameBuffer) {
            deletedFrameBuffers++;
            super.deleteFrameBuffer(frameBuffer);
        }

        @Override
        public void deleteImage(Image image) {
            deletedImages++;
            super.deleteImage(image);
        }
    }
}
