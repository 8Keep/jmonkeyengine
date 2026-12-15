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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.input;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.math.Quaternion;
import com.jme3.renderer.Camera;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Checks cursor ownership when fly camera input starts, stops, or changes modes. */
class FlyByCameraTest {
    private final Camera camera = new Camera(640, 480);
    private final FlyByCamera flyCam = new FlyByCamera(camera);
    private InputManager input;

    @BeforeEach
    void createInputManager() {
        DummyMouseInput mouse = new DummyMouseInput();
        mouse.initialize();
        DummyKeyInput keys = new DummyKeyInput();
        keys.initialize();
        input = new InputManager(mouse, keys, null, null);
    }

    private void register(boolean dragToRotate) {
        flyCam.setDragToRotate(dragToRotate);
        flyCam.registerWithInput(input);
    }

    @Test
    void changingModesWhileDisabledPreservesCursorVisibility() {
        register(false);
        flyCam.setEnabled(false);
        input.setCursorVisible(false);
        flyCam.setDragToRotate(true);
        assertFalse(input.isCursorVisible());
        flyCam.setEnabled(true);
        assertTrue(input.isCursorVisible());
    }

    @Test
    void unregisterDoesNotGrabTheCursor() {
        register(true);
        assertTrue(input.isCursorVisible());
        flyCam.unregisterInput();
        assertTrue(input.isCursorVisible());
        assertFalse(input.hasMapping(CameraInput.FLYCAM_ROTATEDRAG));
    }

    @Test
    void idleCameraDoesNotShowACursorHiddenByTheApplication() {
        register(true);
        input.setCursorVisible(false);
        flyCam.unregisterInput();
        assertFalse(input.isCursorVisible());
    }

    @Test
    void unregisterReleasesFreeLook() {
        register(false);
        assertFalse(input.isCursorVisible());
        flyCam.unregisterInput();
        assertTrue(input.isCursorVisible());
    }

    @Test
    void unregisterDuringDragReleasesTheCursor() {
        register(true);
        startDrag();
        flyCam.unregisterInput();
        assertTrue(input.isCursorVisible());
        flyCam.registerWithInput(input);
        assertNeedsNewDrag();
    }

    @Test
    void disablingDuringDragCancelsRotation() {
        register(true);
        startDrag();
        flyCam.setEnabled(false);
        assertTrue(input.isCursorVisible());
        flyCam.setEnabled(true);
        assertNeedsNewDrag();
    }

    @Test
    void releaseAfterACancelledDragLeavesTheCursorAlone() {
        register(true);
        startDrag();
        flyCam.setEnabled(false);
        flyCam.setEnabled(true);
        input.setCursorVisible(false);
        flyCam.onAction(CameraInput.FLYCAM_ROTATEDRAG, false, 0.016f);
        assertFalse(input.isCursorVisible());
    }

    @Test
    void switchingModesDuringDragCancelsRotation() {
        register(true);
        startDrag();
        flyCam.setDragToRotate(false);
        flyCam.setDragToRotate(true);
        assertNeedsNewDrag();
    }

    @Test
    void repeatingDragModeDoesNotInterruptAnActiveDrag() {
        register(true);
        startDrag();
        flyCam.setDragToRotate(true);
        assertFalse(input.isCursorVisible());
    }

    @Test
    void disabledCameraDoesNotChangeCursorOnUnregister() {
        register(false);
        flyCam.setEnabled(false);
        input.setCursorVisible(false);
        flyCam.unregisterInput();
        assertFalse(input.isCursorVisible());
    }

    private void startDrag() {
        flyCam.onAction(CameraInput.FLYCAM_ROTATEDRAG, true, 0.016f);
        assertFalse(input.isCursorVisible());
    }

    private void assertNeedsNewDrag() {
        Quaternion before = camera.getRotation().clone();
        flyCam.onAnalog(CameraInput.FLYCAM_LEFT, 0.1f, 0.016f);
        assertEquals(before, camera.getRotation());
        startDrag();
        flyCam.onAnalog(CameraInput.FLYCAM_LEFT, 0.1f, 0.016f);
        assertNotEquals(before, camera.getRotation());
    }
}
