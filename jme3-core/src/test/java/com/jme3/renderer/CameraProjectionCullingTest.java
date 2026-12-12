/*
 * Copyright (c) 2026 jMonkeyEngine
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
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A
 * PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER
 * OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingSphere;
import com.jme3.material.Material;
import com.jme3.math.Matrix4f;
import com.jme3.math.Plane;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.system.NullRenderer;
import org.junit.jupiter.api.Test;

class CameraProjectionCullingTest {

    @Test
    void widerProjectionCanMakeAChildVisible() {
        Camera camera = perspectiveCamera(20);
        Matrix4f wide = perspectiveCamera(100).getProjectionMatrix();
        RenderManager renderer = new RenderManager(new NullRenderer());
        ViewPort view = renderer.createMainView("test", camera);
        Geometry child = new Geometry("child", new Box(0.1f, 0.1f, 0.1f));
        child.setMaterial(new Material());
        child.setLocalTranslation(5, 0, 10);
        Node parent = new Node("parent");
        parent.attachChild(child);
        parent.updateGeometricState();

        camera.setProjectionMatrix(wide);
        Vector3f screen = camera.getScreenCoordinates(child.getWorldTranslation());
        assertTrue(screen.x > 0 && screen.x < camera.getWidth());
        assertTrue(screen.y > 0 && screen.y < camera.getHeight());
        renderer.renderScene(parent, view);
        assertTrue(view.getQueue().isQueueEmpty(Bucket.Opaque));

        camera.setProjectionMatrixForRenderingAndCulling(wide);
        renderer.renderScene(parent, view);
        assertFalse(view.getQueue().isQueueEmpty(Bucket.Opaque));
        view.getQueue().clear();

        camera.setLocation(new Vector3f(30, 0, 0));
        renderer.renderScene(parent, view);
        assertTrue(view.getQueue().isQueueEmpty(Bucket.Opaque));

        camera.setLocation(Vector3f.ZERO);
        camera.setProjectionMatrix(wide);
        renderer.renderScene(parent, view);
        assertTrue(view.getQueue().isQueueEmpty(Bucket.Opaque));

        camera.setProjectionMatrixForRenderingAndCulling(wide);
        camera.setProjectionMatrix(null);
        renderer.renderScene(parent, view);
        assertTrue(view.getQueue().isQueueEmpty(Bucket.Opaque));
        assertEquals(perspectiveCamera(20).getProjectionMatrix(), camera.getProjectionMatrix());
    }

    @Test
    void copiedCamerasTrackAllSixPlanesOfAnOffCenterProjection() {
        Camera reference = new Camera(800, 800);
        reference.setFrustum(1, 30, -3, 5, 4, -2);
        Camera camera = perspectiveCamera(20);
        camera.setProjectionMatrixForRenderingAndCulling(reference.getProjectionMatrix());
        Camera copy = perspectiveCamera(45);
        copy.copyFrom(camera);

        Vector3f location = new Vector3f(3, -7, 5);
        Vector3f direction = new Vector3f(1, 2, -3).normalizeLocal();
        reference.setLocation(location);
        reference.lookAtDirection(direction, Vector3f.UNIT_Y);
        for (Camera actual : new Camera[]{camera, camera.clone(), copy}) {
            actual.setLocation(location);
            actual.lookAtDirection(direction, Vector3f.UNIT_Y);
            for (int i = 0; i < 6; ++i) {
                Plane expected = reference.getWorldPlane(i);
                Plane plane = actual.getWorldPlane(i);
                assertEquals(0f, expected.getNormal().distance(plane.getNormal()), 1e-5f);
                assertEquals(expected.getConstant(), plane.getConstant(), 1e-4f);
            }
        }
    }

    @Test
    void sphereCanStraddleAnObliqueNearPlane() {
        Camera camera = perspectiveCamera(45);
        Matrix4f projection = new Matrix4f();
        projection.m20 = 1; // Clip-space z = eye-space x + z.
        camera.setProjectionMatrixForRenderingAndCulling(projection);

        // Both centers are 0.5 / sqrt(2) world units outside the tilted plane.
        Vector3f center = new Vector3f(0.75f, 0, 0.75f);
        assertEquals(Camera.FrustumIntersect.Intersects, camera.contains(new BoundingSphere(0.4f, center)));
        camera.setPlaneState(0);
        assertEquals(Camera.FrustumIntersect.Outside, camera.contains(new BoundingSphere(0.1f, center)));
    }

    @Test
    void infiniteFarProjectionKeepsDistantBounds() {
        Camera camera = perspectiveCamera(45);
        Matrix4f infinite = camera.getProjectionMatrix().clone();
        infinite.m22 = -1;
        infinite.m23 = -2 * camera.getFrustumNear();
        camera.setProjectionMatrixForRenderingAndCulling(infinite);

        BoundingSphere distant = new BoundingSphere(1, new Vector3f(0, 0, 10000));
        assertEquals(Camera.FrustumIntersect.Inside, camera.contains(distant));
        camera.setProjectionMatrixForRenderingAndCulling(null);
        assertEquals(Camera.FrustumIntersect.Outside, camera.contains(distant));
    }

    private static Camera perspectiveCamera(float fieldOfView) {
        Camera camera = new Camera(800, 800);
        camera.setFrustumPerspective(fieldOfView, 1, 1, 100);
        return camera;
    }
}
